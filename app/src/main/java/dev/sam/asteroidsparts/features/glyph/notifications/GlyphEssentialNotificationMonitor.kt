package dev.sam.asteroidsparts.features.glyph.notifications

import android.content.Context
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Listener-scoped matching; hardware ownership is deliberately not acquired in this phase. */
internal class GlyphEssentialNotificationMonitor(context: Context) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val tracker = EssentialNotificationTracker(app.packageName)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val matches = MutableStateFlow<Set<String>>(emptySet())
    val matchingKeys: StateFlow<Set<String>> = matches

    init {
        scope.launch { repository.state.collect { refresh() } }
    }

    fun connect(existing: List<EssentialNotificationSignal>) {
        tracker.connect(existing)
        refresh()
        Log.d(TAG, "Connected; matching active notifications=${matches.value.size}")
    }

    fun post(signal: EssentialNotificationSignal) { tracker.post(signal); refresh() }
    fun remove(key: String) { tracker.remove(key); refresh() }
    fun disconnect() { tracker.disconnect(); refresh() }
    fun close() { disconnect(); scope.cancel() }

    private fun refresh() {
        val rules = (repository.state.value as? GlyphSettingsState.Ready)?.settings?.essentialRules.orEmpty()
        val next = tracker.matchingKeys(rules)
        if (next != matches.value) {
            matches.value = next
            // Never log notification keys, package names, title, body or rule keywords.
            Log.d(TAG, "Matching active notifications=${next.size}")
        }
    }

    private companion object { const val TAG = "GlyphEssential" }
}
