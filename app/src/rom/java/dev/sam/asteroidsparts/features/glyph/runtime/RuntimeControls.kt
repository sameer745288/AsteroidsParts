package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest.permission.*
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState

@Composable
internal fun RuntimeControls() {
    val ready by GlyphRuntimeService.ready.collectAsStateWithLifecycle()
    if (!ready) {
        Text("Glyph hardware unavailable · Visual previews only")
        return
    }
    val context = LocalContext.current
    val state by GlyphSettingsRepository.get(context).state.collectAsStateWithLifecycle()
    val settings = (state as? GlyphSettingsState.Ready)?.settings ?: return
    val music by LiveMusicService.state.collectAsStateWithLifecycle()
    val service = Intent(context, RomMusicService::class.java).setAction(LiveMusicService.ACTION_START)
    val capture = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        if (it[RECORD_AUDIO] == true) context.startForegroundService(service)
    }
    val phone = rememberLauncherForActivityResult(RequestMultiplePermissions()) {}
    Column {
        if (settings.callEnabled) {
            TextButton(onClick = { phone.launch(arrayOf(READ_PHONE_STATE)) }) { Text("Allow call detection") }
            if (settings.contactCalls.isNotEmpty()) {
                TextButton(onClick = { phone.launch(arrayOf(READ_CALL_LOG)) }) { Text("Allow caller identification") }
            }
        }
        TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
            Text("Manage notification access")
        }
        if (settings.flipToGlyphEnabled) {
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }) {
                Text("Manage Do Not Disturb access")
            }
        }
        if (music.active || settings.musicVisualizerEnabled && settings.enabled) {
            TextButton(onClick = {
                if (music.active) context.stopService(service)
                else capture.launch(arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS))
            }) { Text(if (music.active) "Stop music visualization" else "Start music visualization") }
            Text(music.message)
        }
    }
}
