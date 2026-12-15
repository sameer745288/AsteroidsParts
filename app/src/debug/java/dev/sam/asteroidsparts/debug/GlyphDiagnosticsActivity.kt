package dev.sam.asteroidsparts.debug

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.widget.Toast
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.nothing.thirdparty.IGlyphService
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.CheckBox
import android.widget.ScrollView
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.*
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource

/** Debug-only compatibility probe. Does not exercise direct sysfs access. */
class GlyphDiagnosticsActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var playback: Job? = null
    private var persistentTest: Job? = null
    private var steppedTest = false
    private lateinit var steppedButton: Button
    private lateinit var volumeStepsUp: Button
    private lateinit var volumeStepsDown: Button
    private lateinit var audioDiagnostics: GlyphAudioDiagnostics
    private lateinit var playButton: Button
    private lateinit var stopButton: Button
    private lateinit var patternPicker: Spinner
    private lateinit var reverse: CheckBox
    private lateinit var repeat: CheckBox
    private var intensity = 4
    private var patterns = emptyList<String>()
    private var remote: IGlyphService? = null
    private var bound = false
    private var started = false
    private var busy = false
    private var channel = 0
    private lateinit var status: TextView
    private lateinit var channelLabel: TextView
    private lateinit var allButton: Button
    private lateinit var channelButton: Button
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (!started) return
            remote = IGlyphService.Stub.asInterface(binder)
            status.text = "Adapter connected. Ready to test."
            updateButtons()
        }
        override fun onServiceDisconnected(name: ComponentName) = disconnected("Adapter disconnected")
        override fun onBindingDied(name: ComponentName) = disconnected("Binding died. Reopen diagnostics.")
        override fun onNullBinding(name: ComponentName) = disconnected("Adapter returned no binder")
    }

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
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            setOnClickListener { action() }
            layout.addView(this)
        }
        audioDiagnostics = GlyphAudioDiagnostics(this, layout)
        label("Glyph hardware diagnostics")
        label("Short pulses through the existing GlyphAdapter. Raw diagnostic intensity bypasses AsteroidsParts playback policy. Enable ROM Glyph and disable Essential Notifications before testing.")
        status = label("Connecting…")
        allButton = button("Pulse all 36 LEDs") { pulse(null) }
        channelLabel = label("Channel 0 / 35")
        layout.addView(SeekBar(this).apply {
            max = 35
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    channel = progress
                    channelLabel.text = "Channel $progress / 35"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        channelButton = button("Pulse selected channel") { pulse(channel) }
        label("Persistent ownership test (uses saved Glyph policy)")
        button("Hold selected LED for 30 seconds") {
            val selected = channel
            if (persistentTest?.isCompleted == false) return@button
            persistentTest = scope.launch {
                val controller = GlyphController.get(applicationContext)
                try {
                    controller.setPersistentFrame(GlyphPersistentSource.DIAGNOSTIC,
                        GlyphFrame.of(IntArray(36) { if (it == selected) 4095 else 0 }))
                    delay(30_000)
                } finally {
                    controller.setPersistentFrame(GlyphPersistentSource.DIAGNOSTIC, null)
                }
            }
        }
        button("Clear persistent test LED") { persistentTest?.cancel() }
        label("Deterministic per-channel stepped fill")
        label("Audio-independent test: each strip at 0%, 25%, 50%, 75%, 100%, one second each. " +
            "Uses saved global brightness and shared playback policy. Disable competing ROM/Essential effects. " +
            "Compare the physical lit prefix with raw/scaled arrays in GlyphFill logs. Stop playback cancels.")
        steppedButton = button("Run stepped fill test (15 seconds)") {
            var stage: GlyphFillStep? = null
            runTest("Starting stepped fill…", savedPolicy = true, observer = { raw, scaled ->
                val step = stage
                val report = "${step?.strip?.label} ${step?.percent}% · " +
                    "raw=${raw.copyChannels().contentToString()} binder=${scaled.contentToString()}"
                android.util.Log.d("GlyphFill", report)
                runOnUiThread { if (started && steppedTest) status.text = report }
            }) { hardware, level ->
                GlyphSteppedFillDiagnostic.play(hardware, level, onStep = { stage = it })
            }
        }
        label("Native volume spatial alignment (debug only)")
        label("Uses the current native media-volume range without changing system volume. " +
            "Select Indicator style in Progress; each step uses the SAME selected mapping as live volume. At 0–15 this takes " +
            "24 seconds per direction. Saved brightness/policy and incoming-call priority apply. " +
            "Compare rawRight/binderRight in GlyphVolumeStep logs; isolate competing ROM effects. " +
            "Stop playback or leaving diagnostics cancels.")
        volumeStepsUp = button("Run native volume steps ascending") { runVolumeSteps(false) }
        volumeStepsDown = button("Run native volume steps descending") { runVolumeSteps(true) }
        label("Real CSV animation playback")
        patterns = listOf("glyph/flip.csv") + listOf("call", "notification").flatMap { group ->
            assets.list("glyph/$group").orEmpty().filter { it.endsWith(".csv") }
                .sorted().map { "glyph/$group/$it" }
        }
        patternPicker = Spinner(this).apply {
            adapter = ArrayAdapter(this@GlyphDiagnosticsActivity, android.R.layout.simple_spinner_dropdown_item,
                patterns.map { it.removePrefix("glyph/").removeSuffix(".csv") })
        }
        layout.addView(patternPicker)
        val intensityLabel = label("Relative intensity: 4 / 8 (ROM limit still applies)")
        layout.addView(SeekBar(this).apply {
            max = 7
            progress = intensity - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    intensity = progress + 1
                    intensityLabel.text = "Relative intensity: $intensity / 8 (ROM limit still applies)"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        reverse = CheckBox(this).apply { text = "Reverse frame order"; layout.addView(this) }
        repeat = CheckBox(this).apply { text = "Play twice"; layout.addView(this) }
        playButton = button("Play selected CSV") {
            val path = patterns.getOrNull(patternPicker.selectedItemPosition) ?: return@button
            val level = intensity
            val reversed = reverse.isChecked
            val count = if (repeat.isChecked) 2 else 1
            runTest("Playing ${path.substringAfterLast('/')}…") { hardware, _ ->
                val engine = GlyphPlaybackEngine(hardware)
                val animation = withContext(Dispatchers.IO) {
                    assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
                }
                // The existing service has a 60-second wake-lock timeout.
                require(animation.frameCount.toLong() * count <= 30L * GlyphAnimation.FPS) {
                    "Diagnostic playback is limited to 30 seconds"
                }
                engine.play(animation, level, count, reversed)
            }
        }
        stopButton = button("Stop playback") { playback?.cancel() }
        label("Automatic charging test (debug only)")
        label("Enable Battery level in AsteroidsParts and disable Clover's own charging indicator. Start monitoring, then unplug and reconnect. Monitoring stays active when this screen closes.")
        button("Start charging monitor") {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 601)
            } else startChargingMonitor()
        }
        button("Stop charging monitor") {
            stopService(Intent(this, GlyphChargingTestService::class.java))
            Toast.makeText(this, "Charging monitor stopped", Toast.LENGTH_SHORT).show()
        }
        label("Flip to Glyph test (debug only)")
        label("Disable Clover Flip to Glyph. Enable ours, choose animation and ringer mode. Stop the monitor before force-stopping the app.")
        button("Grant notification policy access") {
            startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
        button("Start flip monitor") {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 602)
            } else startFlipMonitor()
        }
        button("Stop flip monitor") {
            stopService(Intent(this, GlyphFlipTestService::class.java))
            Toast.makeText(this, "Flip monitor stopped", Toast.LENGTH_SHORT).show()
        }
        label("Incoming calls test (debug only)")
        label("Disable Clover calls, enable AsteroidsParts calls, then start monitoring the default voice SIM.")
        label("Optional: caller identification requires Contacts and Call logs access. Single active SIM only. Stop and restart the monitor after granting access.")
        button("Grant contact identification access") {
            val needed = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_CALL_LOG).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 604)
            else Toast.makeText(this, "Contact identification permissions granted", Toast.LENGTH_SHORT).show()
        }
        button("Start call monitor") {
            val needed = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS)
                .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 603)
            else startCallMonitor()
        }
        button("Stop call monitor") {
            stopService(Intent(this, GlyphCallTestService::class.java))
            Toast.makeText(this, "Call monitor stopped", Toast.LENGTH_SHORT).show()
        }
        label("Calls and notifications test (debug only)")
        label("Live media volume indicator (debug only)")
        label("Enable Volume indicator in Progress and grant notification access below. " +
            "The shared listener monitors local media volume without music capture. Use volume buttons, " +
            "the system media-volume slider or headphones. Right strip expires 1.5 seconds after a change. " +
            "At mute it releases volume ownership. Revoke notification access to stop monitoring. Logs: GlyphVolume.")
        val volumeStatus = label("Tap Read volume status to inspect registration and current local media volume.")
        button("Read volume status") {
            val reading = runCatching {
                dev.sam.asteroidsparts.features.glyph.volume.AndroidMediaVolumeEventSource(this).read()
            }.getOrNull()
            val counters = GlyphController.get(this).volumeOutputMetrics
            volumeStatus.text = "${dev.sam.asteroidsparts.features.glyph.volume.GlyphVolumeMonitor.status}\n" +
                "Current=$reading fraction=${reading?.fraction}\n" +
                "Volume transport opens=${counters.opened.get()} closes=${counters.closed.get()} " +
                "writes=${counters.writes.get()} failures=${counters.failedWrites.get()}; API completions only"
        }
        label("Enable an app under Calls or Notifications, then grant notification access. Revoke access to stop the listener.")
        button("Manage Glyph notification access") {
            startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        button("Close diagnostics") { finish() }
        setContentView(ScrollView(this).apply { addView(layout) })
        updateButtons()
    }

    private fun startChargingMonitor() {
        try {
            startForegroundService(Intent(this, GlyphChargingTestService::class.java))
            Toast.makeText(this, "Charging monitor requested", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start monitor: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun startFlipMonitor() {
        try {
            startForegroundService(Intent(this, GlyphFlipTestService::class.java))
            Toast.makeText(this, "Flip monitor requested", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start flip monitor: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun startCallMonitor() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Phone permission required", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startForegroundService(Intent(this, GlyphCallTestService::class.java))
            Toast.makeText(this, "Call monitor requested", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start call monitor: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (audioDiagnostics.onPermissionResult(requestCode, grantResults)) return
        if (requestCode == 601 && !isFinishing) startChargingMonitor()
        if (requestCode == 602 && !isFinishing) startFlipMonitor()
        if (requestCode == 603 && !isFinishing) startCallMonitor()
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (bound) {
            updateButtons()
            return
        }
        status.text = "Connecting…"
        try {
            bound = dev.sam.asteroidsparts.BuildConfig.LEGACY_GLYPH_BRIDGE && bindService(Intent("com.nothing.thirdparty.IGlyphService").apply {
                component = ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.GlyphService")
            }, connection, Context.BIND_AUTO_CREATE)
            if (!bound) disconnected("Could not bind to GlyphAdapter")
        } catch (e: SecurityException) {
            disconnected("Access denied: ${e.message}")
        }
    }

    override fun onResume() {
        super.onResume()
        audioDiagnostics.onResume()
    }

    override fun onPause() {
        audioDiagnostics.onPause()
        if (steppedTest) playback?.cancel()
        super.onPause()
    }

    private fun disconnected(message: String) {
        remote = null
        playback?.cancel()
        status.text = message
        updateButtons()
    }

    private fun updateButtons() {
        val ready = started && remote != null && !busy
        allButton.isEnabled = ready
        channelButton.isEnabled = ready
        playButton.isEnabled = ready
        steppedButton.isEnabled = ready
        volumeStepsUp.isEnabled = ready
        volumeStepsDown.isEnabled = ready
        stopButton.isEnabled = started && busy
    }

    private fun runVolumeSteps(descending: Boolean) {
        val steps = try {
            val reading = dev.sam.asteroidsparts.features.glyph.volume.AndroidMediaVolumeEventSource(this).read()
            check(reading.fraction != null) { "Local media volume is unavailable or fixed" }
            val settings = (dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository.get(this).state.value
                as? dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState.Ready)?.settings
                ?: error("Glyph settings are not ready")
            GlyphSteppedVolumeDiagnostic.steps(reading.minimum, reading.maximum, descending, settings.volumeIndicatorStyle)
        } catch (error: RuntimeException) {
            status.text = "Volume diagnostic unavailable: ${error.message}"
            return
        }
        var stage: GlyphVolumeStep? = null
        runTest("Starting native volume steps; system volume unchanged…", savedPolicy = true,
            observer = { raw, binder ->
                val report = stage?.report(raw, binder) ?: "No volume step metadata"
                android.util.Log.d("GlyphVolumeStep", report)
                runOnUiThread { if (started && steppedTest) status.text = report }
            }) { hardware, brightness ->
            GlyphSteppedVolumeDiagnostic.play(hardware, brightness, steps, onStep = { stage = it })
        }
    }

    private fun pulse(selected: Int?) {
        val frame = GlyphFrame.of(IntArray(36) { if (selected == null || it == selected) 1024 else 0 })
        runTest("Sending test pulse…") { hardware, _ ->
            GlyphPlaybackEngine(hardware).play(GlyphAnimation(List(45) { frame }), brightnessLevel = 8)
        }
    }

    private fun runTest(
        message: String, savedPolicy: Boolean = false,
        observer: ((GlyphFrame, IntArray) -> Unit)? = null,
        action: suspend (GlyphAdapterHardware, Int) -> Unit,
    ) {
        val service = remote ?: return
        if (busy || !started) return
        busy = true
        steppedTest = savedPolicy
        updateButtons()
        status.text = message
        // Lazy start ensures the job reference is installed before its finally block can run.
        playback = scope.launch(start = CoroutineStart.LAZY) {
            var result = "Playback complete. Did the physical LEDs react?"
            try {
                val controller = GlyphController.get(applicationContext)
                val hardware = GlyphAdapterHardware(service, packageName, onFrameSent = observer)
                val outcome = if (savedPolicy) controller.play { level -> action(hardware, level) }
                    else controller.playDiagnostic { action(hardware, intensity) }
                if (outcome is GlyphPlaybackResult.Blocked) result = "Blocked: ${outcome.reason}"
                if (outcome == GlyphPlaybackResult.Preempted) result = "Reserved for incoming call"
            } catch (e: CancellationException) {
                result = if (e.suppressed.isEmpty()) "Playback stopped" else "Stopped; LED cleanup failed"
                throw e
            } catch (e: Exception) {
                result = "Test failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                playback = null
                busy = false
                steppedTest = false
                if (started) {
                    status.text = result
                    updateButtons()
                } else releaseBinding()
            }
        }
        playback?.start()
    }

    private fun releaseBinding() {
        remote = null
        if (bound) {
            unbindService(connection)
            bound = false
        }
    }

    override fun onStop() {
        audioDiagnostics.onStop()
        started = false
        playback?.cancel()
        updateButtons()
        // Hold the binding until the playback engine has cleared and closed its session.
        if (!busy) releaseBinding()
        super.onStop()
    }

    override fun onDestroy() {
        audioDiagnostics.close()
        scope.cancel()
        if (!busy) releaseBinding()
        super.onDestroy()
    }
}
