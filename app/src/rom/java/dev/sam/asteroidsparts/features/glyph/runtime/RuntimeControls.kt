package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState

/** Shown on the overview only while the ROM runtime has no Glyph hardware. */
@Composable
internal fun RuntimeStatus() {
    val ready by GlyphRuntimeService.ready.collectAsStateWithLifecycle()
    if (!ready) Text("Glyph hardware unavailable · Visual previews only")
}

/** Music capture needs a visible, explicit start; it is never started in the background. */
@Composable
internal fun RuntimeMusicControls() {
    val ready by GlyphRuntimeService.ready.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val state by GlyphSettingsRepository.get(context).state.collectAsStateWithLifecycle()
    val settings = (state as? GlyphSettingsState.Ready)?.settings
    val music by LiveMusicService.state.collectAsStateWithLifecycle()
    val service = Intent(context, RomMusicService::class.java).setAction(LiveMusicService.ACTION_START)
    val capture = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        if (it[RECORD_AUDIO] == true) context.startForegroundService(service)
    }
    if (!ready || settings == null) return
    if (!music.active && !(settings.musicVisualizerEnabled && settings.enabled)) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = {
            if (music.active) context.stopService(service)
            else capture.launch(arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS))
        }) { Text(if (music.active) "Stop music visualization" else "Start music visualization") }
        Text(music.message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp))
    }
}
