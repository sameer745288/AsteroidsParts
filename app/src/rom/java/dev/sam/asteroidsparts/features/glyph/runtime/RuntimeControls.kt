package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.features.glyph.audio.MusicVisualizerControl
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Shown on the overview only while the ROM runtime has no Glyph hardware. */
@Composable
internal fun RuntimeStatus() {
    val ready by GlyphRuntimeService.ready.collectAsStateWithLifecycle()
    if (!ready) Text("Glyph lights aren’t responding. Previews play on screen only.",
        style = MaterialTheme.typography.bodyMedium)
}

private const val START_TIMEOUT_MS = 3_000L

/**
 * Turning the switch on asks for the permissions and starts capture; nothing else starts it. The
 * switch shows whether the visualizer is running, not only the saved choice. After a restart, or
 * Stop in its notification, it is off until the user turns it on again.
 */
@Composable
internal fun rememberMusicVisualizerControl(
    settings: GlyphSettings, repository: GlyphSettingsRepository,
): MusicVisualizerControl {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val ready by GlyphRuntimeService.ready.collectAsStateWithLifecycle()
    val music by LiveMusicService.state.collectAsStateWithLifecycle()
    val service = remember(context) {
        Intent(context, RomMusicService::class.java).setAction(LiveMusicService.ACTION_START)
    }
    var starting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(RequestMultiplePermissions()) { results ->
        // Declining notifications is fine. Android still lists the running service.
        denied = results[RECORD_AUDIO] != true
        blocked = denied && activity?.shouldShowRequestPermissionRationale(RECORD_AUDIO) == false
        if (!denied) starting = true
    }
    LaunchedEffect(starting) {
        if (!starting) return@LaunchedEffect
        try {
            repository.submit { it.copy(musicVisualizerEnabled = true) }
            failed = withTimeoutOrNull(START_TIMEOUT_MS) {
                // The service stops itself unless it already sees the saved choice.
                repository.state.first { (it as? GlyphSettingsState.Ready)?.settings?.musicVisualizerEnabled == true }
                context.startForegroundService(service)
                LiveMusicService.state.first { it.active }
            } == null
        } catch (error: IllegalStateException) { // The page left the foreground first.
            Log.w("GlyphMusic", "Unable to start the visualizer", error)
            failed = true
        } finally {
            starting = false
        }
    }
    return MusicVisualizerControl(
        checked = if (ready) starting || (settings.musicVisualizerEnabled && music.active) else settings.musicVisualizerEnabled,
        notice = when {
            denied && blocked -> MusicVisualizerControl.Notice(
                "Music Visualizer needs microphone access to follow the sound that is playing. Allow it in app settings.") {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            }
            denied -> MusicVisualizerControl.Notice(
                "Music Visualizer needs microphone access to follow the sound that is playing. Turn it on again to allow it.")
            failed -> MusicVisualizerControl.Notice("Music Visualizer couldn’t start. Try again.")
            else -> null
        },
    ) { value ->
        denied = false
        failed = false
        when {
            !value -> {
                starting = false
                repository.submit { it.copy(musicVisualizerEnabled = false) }
                context.stopService(service)
            }
            ready -> permissions.launch(arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS))
            else -> repository.submit { it.copy(musicVisualizerEnabled = true) }
        }
    }
}
