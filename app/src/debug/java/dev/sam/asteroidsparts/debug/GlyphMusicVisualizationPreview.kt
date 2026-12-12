package dev.sam.asteroidsparts.debug

import android.app.Activity
import android.content.res.Configuration
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeSnapshot
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeStatus
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationEngine
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.components.ScaledGlyphPreview
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

/** Visual sink only: never opens a transport or requests Glyph ownership. All analysis
 * offers reach the pure engine synchronously, before display refreshes are conflated.
 */
internal class GlyphMusicVisualizationPreview(activity: Activity, layout: LinearLayout) : AutoCloseable {
    private val engine = MusicVisualizationEngine()
    private val device = ScaledGlyphPreview(activity)
    private val values = TextView(activity).apply { setTextIsSelectable(true) }
    private val choreographer = Choreographer.getInstance()
    private val colors = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
    private val activeColor = activity.getColor(R.color.preview_glyph_active)
    private val offColor = activity.getColor(R.color.preview_glyph_inactive).let { inactive ->
        val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        if (dark) inactive else ColorUtils.blendARGB(activity.getColor(R.color.preview_color_3a_1), inactive, 0.75f)
    }
    private var resumed = false
    private var capturing = false
    private var closed = false
    private var scheduled = false
    private var lastDrawn: GlyphFrame? = null
    private var lastAnalysis: AudioAnalysisFrame? = null
    private var lastRenderAt = -1L
    private var lastNumericAt = -1L
    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            scheduled = false
            if (!resumed || !capturing || closed) return
            val now = SystemClock.elapsedRealtime()
            if (lastRenderAt < 0 || now - lastRenderAt >= FRAME_INTERVAL_MS) {
                display(engine.render(now), now)
                lastRenderAt = now
            }
            if (engine.needsRendering(now)) schedule()
            else display(engine.render(now), now)
        }
    }

    init {
        layout.addView(TextView(activity).apply {
            text = "Live music visualization · visual only"
            textSize = 20f
        })
        layout.addView(TextView(activity).apply {
            text = "Processed audio drives this preview only. No physical LEDs. Channel values are 0–4095, before global brightness."
        })
        layout.addView(Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item,
                MusicVisualizationMode.entries.map { it.label })
            contentDescription = "Live visualization mode"
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val mode = MusicVisualizationMode.entries.getOrNull(position) ?: return
                    if (mode != engine.mode) {
                        engine.setMode(mode, SystemClock.elapsedRealtime())
                        cancelFrame()
                        display(GlyphFrame.Off, SystemClock.elapsedRealtime(), forceNumbers = true)
                        // Wait for the next real analysis; a mode change must not replay a beat.
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        })
        layout.addView(Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item,
                MusicAnimationStyle.entries.map { it.label })
            contentDescription = "Live visualization animation style"
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val style = MusicAnimationStyle.entries.getOrNull(position) ?: return
                    if (style != engine.style) {
                        engine.setStyle(style, SystemClock.elapsedRealtime())
                        cancelFrame()
                        display(GlyphFrame.Off, SystemClock.elapsedRealtime(), forceNumbers = true)
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        })
        val density = activity.resources.displayMetrics.density
        layout.addView(device, LinearLayout.LayoutParams((280f * 120 / 254 * density).toInt(), (280 * density).toInt()).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        device.contentDescription = "Live 36-channel Glyph visualization preview"
        layout.addView(values)
        display(GlyphFrame.Off, SystemClock.elapsedRealtime(), forceNumbers = true)
    }

    fun setResumed(value: Boolean) {
        resumed = value
        if (!value) clear()
    }

    fun onSnapshot(snapshot: AudioProbeSnapshot) {
        if (closed) return
        capturing = snapshot.status == AudioProbeStatus.CAPTURING
        if (!resumed || !capturing) { clear(); return }
        if (snapshot.analysis === lastAnalysis) return
        lastAnalysis = snapshot.analysis
        engine.offer(snapshot.analysis, SystemClock.elapsedRealtime())
        schedule()
    }

    private fun schedule() {
        if (!scheduled && resumed && capturing && !closed) {
            scheduled = true
            choreographer.postFrameCallback(callback)
        }
    }

    private fun cancelFrame() {
        choreographer.removeFrameCallback(callback)
        scheduled = false
        lastRenderAt = -1
    }

    private fun clear() {
        cancelFrame()
        lastAnalysis = null
        engine.reset(SystemClock.elapsedRealtime())
        display(GlyphFrame.Off, SystemClock.elapsedRealtime(), forceNumbers = true)
    }

    private fun display(frame: GlyphFrame, nowMs: Long, forceNumbers: Boolean = false) {
        val becameOff = frame === GlyphFrame.Off && lastDrawn !== GlyphFrame.Off
        val changed = frame !== lastDrawn
        if (changed || forceNumbers || lastNumericAt < 0 || nowMs - lastNumericAt >= 250) {
            val channels = frame.copyChannels()
            if (changed) {
                for (channel in channels.indices) colors[channel] = ColorUtils.blendARGB(offColor, activeColor,
                    channels[channel].toFloat() / Phone3aGlyphProfile.FRAME_MAX)
                device.setChannelColors(colors)
                lastDrawn = frame
            }
            if (forceNumbers || becameOff || lastNumericAt < 0 || nowMs - lastNumericAt >= 250) {
                lastNumericAt = nowMs
                values.text = buildString {
                    appendLine("${engine.mode.label} · ${engine.style.label} · visualized onset count ${engine.observedBeatEvents}")
                    for (strip in GlyphStrip.entries) {
                        appendLine("${strip.label} (${strip.channels.first}–${strip.channels.last}):")
                        appendLine(strip.channels.joinToString("  ") { "$it:${channels[it]}" })
                    }
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        resumed = false; capturing = false
        clear()
        closed = true
    }

    private companion object {
        // Reuse the established engine cadence while capping this diagnostic sink to 30 Hz.
        const val FRAME_INTERVAL_MS = 1000L / (GlyphAnimation.FPS / 2)
    }
}
