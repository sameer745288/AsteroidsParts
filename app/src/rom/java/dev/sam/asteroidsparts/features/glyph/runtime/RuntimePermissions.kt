package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import dev.sam.asteroidsparts.ui.components.SettingsListDialog
import dev.sam.asteroidsparts.ui.components.dialogRowShape
import dev.sam.asteroidsparts.ui.theme.settingsSheetPreferenceBackground
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.ui.theme.settingsNavigationBackground
import dev.sam.asteroidsparts.ui.theme.settingsNavigationContent

/** [manifest] is null for special access, which Android grants only from its own settings page. */
private enum class RuntimePermission(val title: String, val use: String,
    @DrawableRes val icon: Int, val manifest: String?) {
    NOTIFICATIONS("Notification access",
        "Lights up for notifications, app calls and media progress", R.drawable.ic_glyph_notifications, null),
    DO_NOT_DISTURB("Do Not Disturb access",
        "Lets Flip to Glyph silence the phone when it is face down", R.drawable.ic_assist_notifications_off, null),
    PHONE("Phone", "Detects incoming calls so the lights can play", R.drawable.ic_glyph_calls,
        Manifest.permission.READ_PHONE_STATE),
    CALL_LOG("Call log", "Recognizes who is calling for contact patterns", R.drawable.ic_permission_call_log,
        Manifest.permission.READ_CALL_LOG),
    CONTACTS("Contacts", "Matches the caller to your contact patterns", R.drawable.ic_permission_contacts,
        Manifest.permission.READ_CONTACTS),
    MICROPHONE("Microphone", "Lets the Music Visualizer follow the sound that is playing", R.drawable.ic_assist_keyboard_voice,
        Manifest.permission.RECORD_AUDIO),
    POST("Show notifications", "Shows a notification while the Music Visualizer is running", R.drawable.ic_assist_notifications,
        Manifest.permission.POST_NOTIFICATIONS);

    /** Ask only for what the features the user turned on need. */
    fun needed(settings: GlyphSettings): Boolean = when (this) {
        NOTIFICATIONS -> true
        DO_NOT_DISTURB -> settings.flipToGlyphEnabled
        PHONE -> settings.callEnabled
        CALL_LOG, CONTACTS -> settings.callEnabled && settings.contactCalls.isNotEmpty()
        MICROPHONE, POST -> settings.musicVisualizerEnabled
    }

    fun granted(context: Context): Boolean {
        if (manifest != null) {
            return context.checkSelfPermission(manifest) == PackageManager.PERMISSION_GRANTED
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        return if (this == NOTIFICATIONS) {
            manager.isNotificationListenerAccessGranted(listenerComponent(context))
        } else manager.isNotificationPolicyAccessGranted
    }
}

/** Top-bar icon for missing permissions. It is absent once everything needed is allowed. */
@Composable
internal fun RuntimePermissionsAction() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state by GlyphSettingsRepository.get(context).state.collectAsStateWithLifecycle()
    val settings = (state as? GlyphSettingsState.Ready)?.settings ?: return

    // Permission dialogs and system settings both pause this window, so resume covers every grant.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val missing = remember(settings, refresh) {
        RuntimePermission.entries.filter { it.needed(settings) && !it.granted(context) }
    }
    var open by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(missing.isEmpty()) { if (missing.isEmpty()) open = false }

    // Android stops showing its dialog after repeated refusals; those rows lead to app settings.
    var refused by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var requested by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
        val permission = requested
        if (!allowed && permission != null &&
            activity?.shouldShowRequestPermissionRationale(permission) == false) {
            refused = (refused + permission).distinct()
        }
        requested = null
        refresh++
    }
    if (missing.isEmpty()) return

    fun allow(permission: RuntimePermission) {
        when {
            permission == RuntimePermission.NOTIFICATIONS -> context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    listenerComponent(context).flattenToString()))
            permission == RuntimePermission.DO_NOT_DISTURB ->
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            permission.manifest in refused -> context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            else -> {
                requested = permission.manifest
                launcher.launch(permission.manifest!!)
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    FilledTonalIconButton(
        onClick = { open = true },
        modifier = Modifier.padding(end = 8.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = colors.settingsNavigationBackground,
            contentColor = colors.settingsNavigationContent
        )
    ) {
        Icon(painterResource(R.drawable.ic_glyph_permissions),
            contentDescription = "Permissions needed", modifier = Modifier.size(24.dp))
    }
    if (open) {
        SettingsListDialog(
            title = "Permissions", dismissLabel = "Close", onDismiss = { open = false },
            icon = R.drawable.ic_glyph_permissions,
            wide = true,
            supportingText = "Some Glyph features need your permission to work."
        ) {
            missing.forEachIndexed { index, permission ->
                val label = if (permission.manifest in refused) "Settings" else "Allow"
                Surface(Modifier.fillMaxWidth(), shape = dialogRowShape(index, missing.size),
                    color = colors.settingsSheetPreferenceBackground, contentColor = colors.onSurface) {
                    Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(permission.icon), contentDescription = null,
                            modifier = Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(permission.title, style = MaterialTheme.typography.titleMedium)
                            Text(permission.use, style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { allow(permission) },
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.semantics {
                                contentDescription = "$label ${permission.title}"
                            }) { Text(label) }
                    }
                }
            }
        }
    }
}
