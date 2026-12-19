package dev.sam.asteroidsparts.features.assist.runtime

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.ViewConfiguration
import dev.sam.asteroidsparts.features.actions.SystemActions
import dev.sam.asteroidsparts.features.actions.android.actionEnvironment
import dev.sam.asteroidsparts.features.actions.android.androidActionDispatcher
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureMatch
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureTiming
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread host. Create at most one per input owner and close it with that owner. */
internal class AndroidAssistKeyRuntime(
    context: Context,
    scope: CoroutineScope,
    foregroundActivity: () -> Activity? = { null },
    systemActions: () -> SystemActions? = { null },
    onOutcome: (AssistGestureMatch, AssistOutcome) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val app = context.applicationContext
    private val dispatcher = androidActionDispatcher(app, foregroundActivity, systemActions)
    private val runtime = AssistKeyRuntime(
        parent = scope,
        settings = AssistSettingsRepository.get(app).state,
        environment = { app.actionEnvironment() },
        pocket = ProximityPocketSensor(app),
        execute = dispatcher::dispatch,
        uptimeMillis = SystemClock::uptimeMillis,
        timing = AssistGestureTiming(longPressMillis = ViewConfiguration.getLongPressTimeout().toLong()),
        vibrate = app::vibrateForAssistKey,
        onOutcome = onOutcome,
    )
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = runtime.refresh()
    }
    private var closed = false

    init {
        app.registerReceiver(changes, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_USER_BACKGROUND)
            addAction(Intent.ACTION_USER_FOREGROUND)
        }, Context.RECEIVER_NOT_EXPORTED)
    }

    fun onTransition(transition: AssistKeyTransition) = runtime.onTransition(transition)

    override fun close() {
        if (closed) return
        closed = true
        app.unregisterReceiver(changes)
        runtime.close()
    }
}

/** Hardware feedback follows the system's vibration strength and also works with the screen off. */
private fun Context.vibrateForAssistKey() {
    // Android applies this switch to touch feedback only, so honor it here.
    if (Settings.System.getInt(contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
    val vibrator = getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
    if (!vibrator.hasVibrator()) return
    vibrator.vibrate(
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK),
        VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK),
    )
}

private class ProximityPocketSensor(context: Context) : PocketSensor {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val proximity = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    override suspend fun read(): PocketReading {
        val manager = sensors ?: return PocketReading.NO_SENSOR
        val sensor = proximity ?: return PocketReading.NO_SENSOR
        return withTimeoutOrNull(READ_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        manager.unregisterListener(this)
                        if (continuation.isActive) {
                            val covered = event.values[0] < sensor.maximumRange
                            continuation.resume(if (covered) PocketReading.COVERED else PocketReading.CLEAR)
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
                }
                continuation.invokeOnCancellation { manager.unregisterListener(listener) }
                // A failed registration produces no event and ends as a timeout.
                manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_FASTEST)
            }
        } ?: PocketReading.TIMED_OUT
    }

    private companion object {
        const val READ_TIMEOUT_MS = 500L
    }
}
