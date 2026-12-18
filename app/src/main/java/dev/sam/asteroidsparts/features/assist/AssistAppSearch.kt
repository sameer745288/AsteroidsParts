package dev.sam.asteroidsparts.features.assist

import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

internal data class AssistAppSearchResult(val query: String, val apps: List<LauncherApp>)

/** Each emission is a finished result for this snapshot. Pending work emits no empty list. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun LauncherAppSnapshot.searchForPicker(
    queries: Flow<String>,
    worker: CoroutineDispatcher = Dispatchers.Default,
): Flow<AssistAppSearchResult> = queries.distinctUntilChanged().mapLatest { query ->
    val apps = if (query.isEmpty()) entries else withContext(worker) { search(query) }
    AssistAppSearchResult(query, apps)
}
