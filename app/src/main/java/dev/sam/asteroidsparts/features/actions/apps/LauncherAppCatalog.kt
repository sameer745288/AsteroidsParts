package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus

internal data class LauncherApp(
    val component: LauncherComponent,
    val appLabel: String,
    val launcherLabel: String? = null,
) {
    val key = "${component.packageName}/${component.className}"
}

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

    private val duplicateDetails = buildMap<LauncherComponent, String> {
        val apps = this@LauncherAppSnapshot.entries
        val counts = apps.groupingBy { it.appLabel to it.launcherLabel }.eachCount()
        for (app in apps) {
            if (counts.getValue(app.appLabel to app.launcherLabel) > 1) {
                put(app.component, app.launcherLabel?.let { "$it · ${app.key}" } ?: app.key)
            }
        }
    }

    fun detail(app: LauncherApp): String? = duplicateDetails[app.component] ?: app.launcherLabel

    fun find(component: LauncherComponent): LauncherApp? = byComponent[component]

    fun search(query: String): List<LauncherApp> {
        val term = query.trim()
        if (term.isEmpty()) return entries
        return entries.filter {
            it.appLabel.contains(term, ignoreCase = true) ||
                it.launcherLabel?.contains(term, ignoreCase = true) == true
        }
    }
}

internal sealed interface LauncherAppCatalogState {
    data object Loading : LauncherAppCatalogState
    data class Ready(val snapshot: LauncherAppSnapshot) : LauncherAppCatalogState
    data object Unavailable : LauncherAppCatalogState
    data object Error : LauncherAppCatalogState
}

internal interface LauncherAppSource<Icon : Any> {
    /** A cold stream that signals once after registration and again when its snapshot may be stale. */
    fun changes(): Flow<Unit>
    fun list(): List<LauncherApp>
    fun loadIcon(component: LauncherComponent): Icon?
    fun releaseIcons() {}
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
    private val icons = LauncherIconCache<Icon>(iconCapacity, scope + worker)

    private val reloads = MutableStateFlow(0L)

    val state: StateFlow<LauncherAppCatalogState> = reloads.flatMapLatest {
        source.changes()
            .conflate()
            .mapLatest<Unit, LauncherAppCatalogState> {
                val revision = icons.invalidate()
                source.releaseIcons()
                try {
                    LauncherAppCatalogState.Ready(LauncherAppSnapshot(source.list(), locale(), revision))
                } catch (_: SecurityException) {
                    LauncherAppCatalogState.Unavailable
                } catch (error: RuntimeException) {
                    if (error is CancellationException) throw error
                    LauncherAppCatalogState.Error
                }
            }
            .catch { error ->
                when (error) {
                    is SecurityException -> emit(LauncherAppCatalogState.Unavailable)
                    is CancellationException -> throw error
                    is RuntimeException -> emit(LauncherAppCatalogState.Error)
                    else -> throw error
                }
            }
            .onCompletion {
                icons.invalidate()
                // Release after any synchronous discovery already in progress has returned.
                source.releaseIcons()
            }
    }.flowOn(worker)
        .stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), LauncherAppCatalogState.Loading)

    fun retry() { reloads.update { it + 1 } }

    /** Synchronous LRU lookup only. A warm row needs no placeholder or background task. */
    fun cachedIcon(snapshot: LauncherAppSnapshot, component: LauncherComponent): Icon? =
        if ((state.value as? LauncherAppCatalogState.Ready)?.snapshot === snapshot) {
            icons.cached(snapshot.iconRevision, component)
        } else null

    /** Returns null for stale snapshots, removed components, or icons that are no longer available. */
    suspend fun loadIcon(snapshot: LauncherAppSnapshot, component: LauncherComponent): Icon? {
        if ((state.value as? LauncherAppCatalogState.Ready)?.snapshot !== snapshot ||
            snapshot.find(component) == null
        ) return null

        val icon = icons.get(snapshot.iconRevision, component) {
            try {
                source.loadIcon(component)
            } catch (error: RuntimeException) {
                if (error is CancellationException) throw error
                null
            }
        }
        return icon.takeIf { (state.value as? LauncherAppCatalogState.Ready)?.snapshot === snapshot }
    }
}
