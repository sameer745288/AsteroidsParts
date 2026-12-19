package dev.sam.asteroidsparts.features.glyph.animations

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import android.util.Log
import android.app.Application
import android.media.RingtoneManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Only messages written for the user reach the screen; the cause goes to the log. */
internal fun generatorErrorMessage(error: Exception): String = when (error) {
    is AudioImportException -> error.message.orEmpty()
    is GeneratedLibraryFullException -> "You can keep up to 64 saved animations. Remove one and try again."
    is SecurityException -> "This file can’t be opened anymore. Choose it again."
    is IllegalArgumentException, is IllegalStateException -> "This audio can’t be used. Try another file."
    else -> "Something went wrong. Check that the file is available and that there is free space, then try again."
}

internal class GeneratorModel(private val app: Application) : AndroidViewModel(app) {
    private val repository = GlyphSettingsRepository.get(app)
    private var job: Job? = null
    var source by mutableIntStateOf(0)
    var uri by mutableStateOf<Uri?>(null)
    var name by mutableStateOf("")
    var mode by mutableIntStateOf(1)
    var style by mutableStateOf(MusicAnimationStyle.BRIGHTNESS_PULSE)
    var clip by mutableStateOf<GeneratedClip?>(null)
    var saved by mutableStateOf<String?>(null)
    var library by mutableStateOf(emptyList<String>())
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    val progress = MutableStateFlow(-1f)
    private var exportClip: GlyphAnimation? = null

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        library = withContext(Dispatchers.IO) { app.generatedLibrary().list() }
    }

    private fun discardClip() {
        val old = clip
        clip = null
        old?.previewAudio?.delete()
    }

    fun reset() {
        discardClip()
        saved = null
        status = ""
    }

    private fun runTask(label: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = label
        progress.value = -1f
        job = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                status = "Cancelled"
                throw e
            } catch (e: Exception) {
                Log.w("GlyphGenerator", "$label failed", e)
                status = generatorErrorMessage(e)
            } finally {
                busy = false
            }
        }
    }

    fun select(document: Uri) = runTask("Loading…") {
        reset()
        source = 2
        uri = document
        name = "Selected audio"
        name = withContext(Dispatchers.IO) {
            app.contentResolver.query(document, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: "Selected audio"
        }
    }

    fun generate() = runTask("Loading audio…") {
        saved = null
        discardClip()
        val selected = uri
        val input = source
        val choice = GeneratorMode.entries[mode]
        val projection = style
        // Allocate the path before the cancellable dispatcher handoff, so even a
        // result discarded by withContext's prompt cancellation can be cleaned up.
        val audio = File(app.cacheDir, "glyph-preview-${UUID.randomUUID()}.wav")
        var retained = false
        try {
            clip = withContext(Dispatchers.IO) {
                previewCacheCleanup.prepare(app.cacheDir)
                val document = if (input == 2) selected else RingtoneManager.getActualDefaultRingtoneUri(
                    app, if (input == 0) RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION)
                importAudio(app, document ?: throw AudioImportException("No sound is set. Choose another audio source."), choice, projection, audio) {
                    progress.value = it
                }
            }
            retained = true
            status = ""
            Log.d("GlyphGenerator", "Generated ${clip?.metadata}")
        } finally {
            if (!retained) audio.delete()
        }
    }

    fun cancel() = job?.cancel()

    override fun onCleared() {
        job?.cancel()
        discardClip()
        super.onCleared()
    }

    fun save(call: Boolean? = null) = runTask("Saving…") {
        val result = checkNotNull(clip)
        val choice = GeneratorMode.entries[mode]
        val projection = style
        val id = saved ?: withContext(Dispatchers.IO) {
            val task = currentCoroutineContext()
            app.generatedLibrary().save(result.animation, choice.name, projection.name) { task.ensureActive() }
        }
        saved = id
        reload()
        if (call != null) repository.submit { it.assignClip(id, call) }
        val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
        status = when (call) {
            null -> "Saved to custom patterns"
            true -> "Set for calls" + if (settings?.callEnabled == false) ". Turn on Glyph for calls to use it." else ""
            false -> "Set for notifications" +
                if (settings?.notificationEnabled == false) ". Turn on Glyph for notifications to use it." else ""
        }
    }

    fun remove(id: String) = runTask("Removing…") {
        check(withContext(Dispatchers.IO) { app.generatedLibrary().remove(id) })
        repository.submit { it.withoutClip(id) }
        if (saved == id) saved = null
        reload()
        status = "Removed"
    }

    fun prepareExport() { exportClip = clip?.animation }

    fun export(destination: Uri?) {
        val animation = exportClip
        exportClip = null
        if (destination == null || animation == null) return
        runTask("Exporting…") {
            withContext(Dispatchers.IO) {
                val task = currentCoroutineContext()
                val resolver = app.contentResolver
                try {
                    checkNotNull(resolver.openOutputStream(destination, "wt")).bufferedWriter().use { writer ->
                        animation.writeCsv(writer) { task.ensureActive() }
                    }
                } catch (e: Exception) {
                    runCatching { DocumentsContract.deleteDocument(resolver, destination) }
                    throw e
                }
            }
            status = "Animation exported"
        }
    }
}
