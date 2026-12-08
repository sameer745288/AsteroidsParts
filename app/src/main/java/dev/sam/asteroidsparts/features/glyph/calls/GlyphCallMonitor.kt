package dev.sam.asteroidsparts.features.glyph.calls

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Public telephony event source for the current default voice subscription. Main-thread lifecycle. */
internal class GlyphCallMonitor(
    context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit,
) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val caller = MutableStateFlow(IncomingCallerState())
    private var identityReceiverRegistered = false
    private var receivedIdentityEvent = false
    private fun activeSimCount(): Int? = runCatching {
        app.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoCount
    }.getOrNull()

    private fun canIdentify(): Boolean = CallContacts.allowed(app) &&
        app.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED &&
        app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED &&
        activeSimCount() == 1

    private val identityReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED || !canIdentify()) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    receivedIdentityEvent = true
                    val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                    Log.d(TAG, "Identity ringing broadcast: numberPresent=${!number.isNullOrBlank()}")
                    caller.value = caller.value.event(true, number)
                }
                TelephonyManager.EXTRA_STATE_IDLE, TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    receivedIdentityEvent = true
                    caller.value = IncomingCallerState()
                }
            }
        }
    }
    private var telephony: TelephonyManager? = null
    private val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            if (telephony == null) return
            Log.d(TAG, "Call state=$state")
            val isRinging = state == TelephonyManager.CALL_STATE_RINGING
            // In single-SIM identity mode, one source owns call transitions once broadcasts arrive.
            // The callback still supplies initial state and fallback when identification is unavailable.
            if (identityReceiverRegistered && receivedIdentityEvent && canIdentify()) return
            caller.value = IncomingCallerState(isRinging)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(): Boolean {
        if (telephony != null) return true
        val base = app.getSystemService(TelephonyManager::class.java) ?: return false
        val sub = SubscriptionManager.getDefaultVoiceSubscriptionId()
        val manager = if (SubscriptionManager.isValidSubscriptionId(sub)) base.createForSubscriptionId(sub) else base
        telephony = manager
        try {
            manager.registerTelephonyCallback(app.mainExecutor, callback)
        } catch (error: Exception) {
            telephony = null
            Log.w(TAG, "Call registration failed", error)
            return false
        }
        Log.d(TAG, "Identity prerequisites: activeSIMs=${activeSimCount()}, " +
            "contacts=${CallContacts.allowed(app)}, " +
            "callLog=${app.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED}, " +
            "phoneState=${app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED}")
        if (canIdentify()) {
            try {
                app.registerReceiver(identityReceiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                    Context.RECEIVER_EXPORTED)
                identityReceiverRegistered = true
            } catch (error: Exception) { Log.w(TAG, "Caller identity receiver unavailable: ${error.javaClass.simpleName}") }
        }
        scope.launch {
            // Briefly wait for the optional identity broadcast before starting a fallback pattern.
            val resolved = caller.transformLatest<IncomingCallerState, Pair<Boolean, String?>> { event ->
                if (!event.ringing) { emit(false to null); return@transformLatest }
                if (identityReceiverRegistered && event.number == null) delay(350)
                val key = if (identityReceiverRegistered && canIdentify() && event.number != null) {
                    try { CallContacts.lookup(app, event.number) }
                    catch (e: CancellationException) { throw e }
                    catch (error: Exception) {
                        Log.w(TAG, "Contact lookup failed: ${error.javaClass.simpleName}")
                        null
                    }
                } else null
                Log.d(TAG, "Identity resolution: receiver=$identityReceiverRegistered, " +
                    "numberPresent=${!event.number.isNullOrBlank()}, contactResolved=${key != null}")
                emit(true to key)
            }
            combine(resolved, repository.state, controller.policy) { event, state, policy ->
                val settings = (state as? GlyphSettingsState.Ready)?.settings
                if (event.first) {
                    val ruleFound = event.second?.let { settings?.contactCalls?.containsKey(it) } == true
                    Log.d(TAG, "Contact rule: settingsReady=${settings != null}, " +
                        "savedRules=${settings?.contactCalls?.size ?: 0}, overrideFound=$ruleFound")
                }
                CallPlaybackConfig.resolve(event.first, settings, policy, event.second)
            }.distinctUntilChanged().collectLatest { config ->
                if (config != null) play(config)
            }
        }
        Log.i(TAG, "Call monitor registered (default voice subscription); contact identification=$identityReceiverRegistered")
        return true
    }

    private suspend fun play(config: CallPlaybackConfig) {
        try {
            Log.d(TAG, "Playing configured call animation: ${config.pattern}, reverse=${config.reverse}")
            val path = GlyphPreviewSource.resolve("call", config.pattern).path
            val animation = withContext(Dispatchers.IO) {
                app.assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
            }
            // Bound each session; re-open between cycles so the adapter can release its wake lock.
            require(animation.frameCount <= 30 * GlyphAnimation.FPS)
            while (currentCoroutineContext().isActive) {
                val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:CallPulse")
                val result = try {
                    wake.acquire(35_000L)
                    // Wait for the current owner, but cancel the wait as soon as ringing ends.
                    withTimeoutOrNull(32_000L) {
                        controller.play { level ->
                            withHardware { hardware, physical ->
                                check(physical) { "Physical Glyph transport unavailable" }
                                GlyphPlaybackEngine(hardware).play(animation, level, reverse = config.reverse)
                            }
                        }
                    }
                } finally { if (wake.isHeld) wake.release() }
                if (result != GlyphPlaybackResult.Completed) {
                    Log.d(TAG, "Call playback ended: $result")
                    return
                }
                delay(100)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Log.w(TAG, "Call playback failed", error) }
        finally { Log.d(TAG, "Call playback released") }
    }

    fun close() {
        val manager = telephony
        telephony = null
        if (identityReceiverRegistered) {
            runCatching { app.unregisterReceiver(identityReceiver) }
            identityReceiverRegistered = false
            receivedIdentityEvent = false
        }
        caller.value = IncomingCallerState()
        try { manager?.unregisterTelephonyCallback(callback) }
        catch (error: Exception) { Log.w(TAG, "Call unregister failed", error) }
        finally { scope.cancel() }
    }
    private companion object { const val TAG = "GlyphCalls" }
}
