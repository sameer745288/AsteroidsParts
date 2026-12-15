package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.engine.loadPattern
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

/** Per-subscription cellular events, with optional caller identity broadcasts. Main-thread lifecycle. */
internal class GlyphCallMonitor(
    context: Context,
    private val identityAllowed: () -> Boolean = { true },
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit,
) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val calls = MutableStateFlow(SimCallState())
    private val subscriptions = app.getSystemService(SubscriptionManager::class.java)
    private val managers = linkedMapOf<Int, Pair<TelephonyManager, TelephonyCallback>>()
    private var singleSimConfirmed = false
    private var started = false
    private var subscriptionListenerRegistered = false
    private var identityReceiverRegistered = false
    private fun canIdentify(): Boolean = identityAllowed() && CallContacts.allowed(app) &&
        app.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED &&
        app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private val identityReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            if (!started || !canIdentify()) return
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED && intent.action != SUBSCRIPTION_PHONE_STATE) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            val tagged = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID).takeIf { SubscriptionManager.isValidSubscriptionId(it) }
            val sub = resolveBroadcastSubscription(tagged, managers.keys, singleSimConfirmed)
            if (sub == null) {
                Log.d(TAG, "Identity broadcast ignored: subscription unavailable or ambiguous")
                return
            }
            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                    Log.d(TAG, "Identity ringing broadcast: sub=$sub, numberPresent=${!number.isNullOrBlank()}")
                    calls.value = calls.value.event(sub, true, number)
                }
                TelephonyManager.EXTRA_STATE_IDLE, TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    calls.value = calls.value.event(sub, false)
                }
            }
        }
    }

    private val subscriptionListener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
        override fun onSubscriptionsChanged() { if (started) refreshSubscriptions() }
    }

    private fun refreshSubscriptions() {
        val base = app.getSystemService(TelephonyManager::class.java) ?: return
        val active = runCatching { subscriptions?.activeSubscriptionInfoList?.map { it.subscriptionId }?.toSet() }.getOrNull()
        val ids = active ?: setOf(SubscriptionManager.getDefaultVoiceSubscriptionId()).filter {
            SubscriptionManager.isValidSubscriptionId(it)
        }.toSet()
        singleSimConfirmed = active?.size == 1
        for (id in (managers.keys - ids).toList()) {
            val (manager, callback) = managers.remove(id) ?: continue
            runCatching { manager.unregisterTelephonyCallback(callback) }
        }
        calls.value = calls.value.retain(ids)
        for (id in ids - managers.keys) {
            val manager = base.createForSubscriptionId(id)
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    if (!started || managers[id]?.second !== this) return
                    Log.d(TAG, "Call state=$state, sub=$id")
                    calls.value = calls.value.event(id, state == TelephonyManager.CALL_STATE_RINGING)
                }
            }
            managers[id] = manager to callback
            try { manager.registerTelephonyCallback(app.mainExecutor, callback) }
            catch (error: Exception) {
                managers.remove(id)
                calls.value = calls.value.event(id, false)
                Log.w(TAG, "Call registration failed: sub=$id", error)
            }
        }
        Log.i(TAG, "Call subscriptions: active=${active?.size}, registered=${managers.size}")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(): Boolean {
        if (started) return true
        if (app.getSystemService(TelephonyManager::class.java) == null) return false
        started = true
        refreshSubscriptions()
        try {
            subscriptions?.addOnSubscriptionsChangedListener(app.mainExecutor, subscriptionListener)
            subscriptionListenerRegistered = subscriptions != null
        } catch (error: Exception) { Log.w(TAG, "Subscription listener unavailable", error) }
        if (managers.isEmpty() && !subscriptionListenerRegistered) { started = false; return false }
        if (canIdentify()) {
            try {
                val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED).apply { addAction(SUBSCRIPTION_PHONE_STATE) }
                app.registerReceiver(identityReceiver, filter, Context.RECEIVER_EXPORTED)
                identityReceiverRegistered = true
            } catch (error: Exception) { Log.w(TAG, "Caller identity receiver unavailable: ${error.javaClass.simpleName}") }
        }
        scope.launch {
            calls.map { it.selected() != null }.distinctUntilChanged().collect { ringing ->
                controller.setCellularRinging(ringing)
            }
        }
        scope.launch {
            // Briefly wait for the optional identity broadcast before starting a fallback pattern.
            val resolved = calls.map { it.selected() }.distinctUntilChanged()
                .transformLatest<Pair<Int, IncomingCallerState>?, Pair<Boolean, String?>> { selected ->
                if (selected == null) { emit(false to null); return@transformLatest }
                val (sub, event) = selected
                // Stop an old selection immediately; never let a previous caller's pattern survive a handoff.
                emit(false to null)
                if (identityReceiverRegistered && event.number == null) delay(500)
                val key = if (identityReceiverRegistered && canIdentify() && event.number != null) {
                    try { CallContacts.lookup(app, event.number) }
                    catch (e: CancellationException) { throw e }
                    catch (error: Exception) {
                        Log.w(TAG, "Contact lookup failed: ${error.javaClass.simpleName}")
                        null
                    }
                } else null
                Log.d(TAG, "Identity resolution: receiver=$identityReceiverRegistered, " +
                    "sub=$sub, numberPresent=${!event.number.isNullOrBlank()}, contactResolved=${key != null}")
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
                if (config != null) controller.withCallPriority { play(config) }
            }
        }
        Log.i(TAG, "Call monitor registered (per subscription); contact identification=$identityReceiverRegistered")
        return true
    }

    private suspend fun play(config: CallPlaybackConfig) {
        try {
            // Public APIs do not identify the actual audio stream or per-SIM ringtone reliably.
            // Until native Telecom integration, use embedded data only for confirmed single-SIM calls.
            val embedded = if (config.sync && singleSimConfirmed) CallRingtoneSource.load(app, config.contactKey) else null
            val animation = embedded ?: withContext(Dispatchers.IO) {
                val path = GlyphPreviewSource.resolve("call", config.pattern).path
                app.loadPattern(path)
            }
            if (embedded != null) Log.d(TAG, "Playing embedded ringtone animation: frames=${animation.frameCount}, reverse=${config.reverse}")
            else Log.d(TAG, "Playing configured call animation: ${config.pattern}, reverse=${config.reverse}")
            // Bound each session; re-open between cycles so the adapter can release its wake lock.
            require(animation.frameCount <= GlyphAnimation.MAX_FRAMES)
            while (currentCoroutineContext().isActive) {
                val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:CallPulse")
                val result = try {
                    wake.acquire(65_000L)
                    // Preempt ordinary playback, then wait for its cleanup.
                    withTimeoutOrNull(62_000L) {
                        controller.playCall { level ->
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
        started = false
        controller.setCellularRinging(false)
        if (identityReceiverRegistered) {
            runCatching { app.unregisterReceiver(identityReceiver) }
            identityReceiverRegistered = false
        }
        if (subscriptionListenerRegistered) {
            runCatching { subscriptions?.removeOnSubscriptionsChangedListener(subscriptionListener) }
            subscriptionListenerRegistered = false
        }
        calls.value = SimCallState()
        managers.values.forEach { (manager, callback) ->
            runCatching { manager.unregisterTelephonyCallback(callback) }
        }
        managers.clear()
        scope.cancel()
    }
    private companion object {
        const val TAG = "GlyphCalls"
        // AOSP uses this separate action for subscription-specific state changes.
        const val SUBSCRIPTION_PHONE_STATE = "android.intent.action.SUBSCRIPTION_PHONE_STATE"
    }
}
