package dev.sam.asteroidsparts.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyPress
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition
import dev.sam.asteroidsparts.features.assist.runtime.AndroidAssistKeyRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Debug-only simulated input for saved Assist settings. Never receives the physical key. */
class AssistDiagnosticsActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var runtime: AndroidAssistKeyRuntime
    private lateinit var history: TextView
    private var simulation: Job? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (24 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding * 2, padding, padding)
        }
        fun label(value: String) = TextView(this).apply {
            text = value
            textSize = 18f
            layout.addView(this)
        }
        fun button(value: String) = Button(this).apply {
            text = value
            layout.addView(this)
        }

        label("Assist Key diagnostics")
        label("Simulated presses run the actions saved in Assist Key settings. The physical key is not connected.")
        val status = label("Loading settings…")
        button("Press or hold here").setOnTouchListener { view, event ->
            val press = AssistKeyPress(SIMULATED_DEVICE, event.downTime)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    runtime.onTransition(AssistKeyTransition.Down(press))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    runtime.onTransition(AssistKeyTransition.Up(press, event.eventTime,
                        canceled = event.actionMasked == MotionEvent.ACTION_CANCEL))
                }
            }
            true
        }
        label("Delayed presses: lock the phone or turn the screen off within 5 seconds.")
        button("Single press in 5 seconds").setOnClickListener { simulate(80) }
        button("Double press in 5 seconds").setOnClickListener { simulate(80, 80) }
        button("Long press in 5 seconds").setOnClickListener { simulate(1_500) }
        label("Results, newest first")
        history = label("")
        setContentView(ScrollView(this).apply { addView(layout) })

        runtime = AndroidAssistKeyRuntime(this, scope, foregroundActivity = { this }) { match, outcome ->
            report("${match.gesture}: ${match.action} → $outcome")
        }
        scope.launch {
            AssistSettingsRepository.get(this@AssistDiagnosticsActivity).state.collect { state ->
                status.text = when (state) {
                    AssistSettingsState.Loading -> "Loading settings…"
                    AssistSettingsState.Unavailable -> "Settings unavailable"
                    is AssistSettingsState.Ready -> with(state.settings) {
                        "Enabled: $enabled\nSingle: $single\nDouble: $double\nLong: $long\n" +
                            "Pocket detection: $pocketDetection\nAllow when screen is off: $screenOffAllowed\n" +
                            "Haptic feedback: $hapticFeedback"
                    }
                }
            }
        }
    }

    private fun simulate(vararg holds: Long) {
        simulation?.cancel()
        simulation = scope.launch {
            // Timers stop in CPU suspend. Bound the lock to this one simulated gesture.
            val wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:AssistDiagnostics")
            wakeLock.acquire(WAKE_LOCK_LIMIT_MS)
            try {
                report("Waiting 5 seconds")
                delay(5_000)
                report("Sending press")
                for (hold in holds) {
                    val press = AssistKeyPress(SIMULATED_DEVICE, SystemClock.uptimeMillis())
                    runtime.onTransition(AssistKeyTransition.Down(press))
                    delay(hold)
                    runtime.onTransition(AssistKeyTransition.Up(press, SystemClock.uptimeMillis()))
                    delay(80)
                }
                // Cover the double-press window, sensor read and flashlight state callback.
                delay(2_000)
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
            }
        }
    }

    private fun report(message: String) {
        Log.d("AssistRuntime", message)
        history.text = (listOf(message) + history.text.lines()).take(12).joinToString("\n")
    }

    override fun onDestroy() {
        runtime.close()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val SIMULATED_DEVICE = -1
        const val WAKE_LOCK_LIMIT_MS = 12_000L
    }
}
