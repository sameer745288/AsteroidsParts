package dev.sam.asteroidsparts.features.glyph.notifications

import android.content.Context
import android.os.PowerManager
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** One-shot background alerts, shared output arbitration; no stale event queue. Main thread callbacks. */
internal class GlyphNotificationMonitor(context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dedup = NotificationDeduplicator()
    private var connected = false
    private var playback: Job? = null
    private var playingKey: String? = null

    fun connect(existingKeys: List<String>) {
        disconnect()
        dedup.seed(existingKeys)
        connected = true
        Log.i(TAG, "Notification listener connected; existing alerts skipped")
    }

    fun post(key: String, signal: NotificationSignal) {
        if (!connected || signal.packageName == app.packageName || !dedup.firstPost(key)) return
        val config = resolve(signal) ?: return
        if (playback?.isActive == true || controller.cellularRinging.value) return
        playingKey = key
        playback = scope.launch { play(signal, config) }
    }

    fun remove(key: String) {
        dedup.remove(key)
        if (playingKey == key) { playback?.cancel(); playingKey = null }
    }

    fun disconnect() {
        connected = false
        playback?.cancel()
        playingKey = null
        dedup.clear()
    }

    fun close() { disconnect(); scope.cancel() }

    private fun resolve(signal: NotificationSignal): NotificationPlaybackConfig? =
        NotificationPlaybackConfig.resolve(signal,
            (repository.state.value as? GlyphSettingsState.Ready)?.settings, controller.policy.value)

    private suspend fun play(signal: NotificationSignal, config: NotificationPlaybackConfig) {
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:NotificationPulse")
        try {
            wake.acquire(35_000L)
            withTimeoutOrNull(30_000L) {
                coroutineScope {
                    val task = launch {
                        val animation = withContext(Dispatchers.IO) {
                            val path = GlyphPreviewSource.resolve("notification", config.pattern).path
                            app.assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
                        }
                        if (resolve(signal) != config || controller.cellularRinging.value) return@launch
                        val result = controller.tryPlay { level ->
                            withHardware { hardware, physical ->
                                check(physical) { "Physical Glyph transport unavailable" }
                                GlyphPlaybackEngine(hardware).play(animation, level, reverse = config.reverse)
                            }
                        }
                        Log.d(TAG, "Notification animation: app=${signal.packageName}, pattern=${config.pattern}, reverse=${config.reverse}, result=${result ?: "output busy"}")
                    }
                    val watcher = launch {
                        repository.state.first { state ->
                            NotificationPlaybackConfig.resolve(signal, (state as? GlyphSettingsState.Ready)?.settings,
                                controller.policy.value) != config
                        }
                        task.cancel()
                    }
                    try { task.join() } finally { watcher.cancel() }
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w(TAG, "Notification playback failed: ${e.javaClass.simpleName}") }
        finally { if (wake.isHeld) wake.release() }
    }

    private companion object { const val TAG = "GlyphNotifications" }
}
