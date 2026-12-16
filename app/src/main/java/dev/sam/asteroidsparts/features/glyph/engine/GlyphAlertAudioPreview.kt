package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import dev.sam.asteroidsparts.features.glyph.calls.EmbeddedGlyphRingtone
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The global settings cards preview the current default tone, not a real
 * incoming call or a notification channel. The exact same private snapshot is
 * used for metadata and audio, even if the system tone changes mid-preview. */
internal suspend fun playAlertAudioPreview(
    context: Context,
    category: String,
    pattern: String,
    sync: Boolean,
    reverse: Boolean,
    onFrame: (GlyphFrame) -> Unit,
) {
    val app = context.applicationContext
    val type = when (category) {
        "call" -> RingtoneManager.TYPE_RINGTONE
        "notification" -> RingtoneManager.TYPE_NOTIFICATION
        else -> error("Unknown alert preview category")
    }
    val snapshot = File(app.cacheDir, "glyph-alert-${UUID.randomUUID()}.tone")
    try {
        val (animation, hasAudio) = withContext(Dispatchers.IO) {
            AlertToneCache.prepare(app.cacheDir)
            val hasAudio = try {
                snapshotDefaultTone(app, type, snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.d("GlyphAlertPreview", "Tone unavailable: ${failure.javaClass.simpleName}")
                false
            }
            val embedded = if (hasAudio && sync) {
                try {
                    snapshot.inputStream().use(EmbeddedGlyphRingtone::read)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.d("GlyphAlertPreview", "Embedded pattern unavailable: ${failure.javaClass.simpleName}")
                    null
                }
            } else null
            currentCoroutineContext().ensureActive()
            AlertPreviewPlan.animation(sync, embedded, reverse) {
                app.loadPattern(GlyphPreviewSource.resolve(category, pattern).path)
            } to hasAudio
        }
        if (hasAudio) {
            playAudioGlyphPreview(app, animation, snapshot, visualOnly = false, onFrame = onFrame)
        } else {
            withContext(Dispatchers.Main.immediate) {
                Toast.makeText(app, "Tone unavailable or silent · Glyph only", Toast.LENGTH_SHORT).show()
            }
            playGeneratedGlyphPreview(app, animation, onFrame = onFrame)
        }
    } finally {
        snapshot.delete()
    }
}

/** Keep silent defaults silent. Only try the system cached default when an
 * actual non-null URI cannot be opened, not after a size/format/copy failure. */
private suspend fun snapshotDefaultTone(context: Context, type: Int, target: File): Boolean {
    val actual = RingtoneManager.getActualDefaultRingtoneUri(context, type) ?: return false
    fun open(uri: Uri) = try {
        context.contentResolver.openInputStream(uri)
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (_: SecurityException) {
        null
    }
    val input = open(actual) ?: open(RingtoneManager.getDefaultUri(type)) ?: return false
    val job = currentCoroutineContext()
    input.use { source ->
        target.outputStream().use { output ->
            AlertPreviewPlan.copyTone(source, output, { job.ensureActive() })
        }
    }
    return true
}

/** Remove snapshots left by a previous process before this process creates any. */
private object AlertToneCache {
    private var prepared = false
    @Synchronized fun prepare(cache: File) {
        if (prepared) return
        cache.listFiles()?.filter {
            it.isFile && it.name.startsWith("glyph-alert-") && it.name.endsWith(".tone")
        }?.forEach { it.delete() }
        prepared = true
    }
}
