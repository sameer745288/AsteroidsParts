package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

internal data class LauncherApp(
    val component: LauncherComponent,
    val appLabel: String,
    val launcherLabel: String? = null,
)

internal class LauncherAppSnapshot(
    apps: List<LauncherApp>,
    locale: Locale,
    internal val iconRevision: Long,
) {
    val entries: List<LauncherApp> = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        .let { order ->
            apps.distinctBy { it.component }.sortedWith(
                compareBy<LauncherApp, String>(order) { it.appLabel }
                    .thenBy(order) { it.launcherLabel ?: it.appLabel }
                    .thenBy { it.component.packageName }
                    .thenBy { it.component.className },
            )
        }
    private val byComponent = entries.associateBy { it.component }

    fun find(component: LauncherComponent): LauncherApp? = byComponent[component]

    fun search(query: String): List<LauncherApp> {
        val term = query.trim()
        if (term.isEmpty()) return entries
        return entries.filter { it.appLabel.contains(term, ignoreCase = true) }
    }
}

internal sealed interface LauncherAppCatalogState {
    data object Loading : LauncherAppCatalogState
    data class Ready(val snapshot: LauncherAppSnapshot) : LauncherAppCatalogState
    data object Unavailable : LauncherAppCatalogState
}

internal interface LauncherAppSource<Icon : Any> {
    /** A cold stream that signals once after registration and again when its snapshot may be stale. */
    fun changes(): Flow<Unit>
    fun list(): List<LauncherApp>
    fun loadIcon(component: LauncherComponent): Icon?
}

/** Scoped to its owner. Subscribers share one observation, which stops when the last one leaves. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class LauncherAppCatalog<Icon : Any>(
    private val source: LauncherAppSource<Icon>,
    scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    private val locale: () -> Locale = Locale::getDefault,
    iconCapacity: Int = 48,
) {
    private val icons = LauncherIconCache<Icon>(iconCapacity)

    val state: StateFlow<LauncherAppCatalogState> = source.changes()
        .conflate()
        .mapLatest<Unit, LauncherAppCatalogState> {
            val revision = icons.invalidate()
            try {
                LauncherAppCatalogState.Ready(LauncherAppSnapshot(source.list(), locale(), revision))
            } catch (_: SecurityException) {
                LauncherAppCatalogState.Unavailable
            }
        }
        .catch { error ->
            if (error is SecurityException) emit(LauncherAppCatalogState.Unavailable) else throw error
        }
        .onCompletion { icons.invalidate() }
        .flowOn(worker)
        .stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), LauncherAppCatalogState.Loading)

    /** Returns null for stale snapshots, removed components, or icons that are no longer available. */
    suspend fun loadIcon(snapshot: LauncherAppSnapshot, component: LauncherComponent): Icon? {
        if ((state.value as? LauncherAppCatalogState.Ready)?.snapshot !== snapshot ||
            snapshot.find(component) == null
        ) return null

        return withContext(worker) {
            icons.get(snapshot.iconRevision, component) {
                try {
                    source.loadIcon(component)
                } catch (_: SecurityException) {
                    null
                }
            }
        }
    }
}
