package dev.sam.asteroidsparts.features.actions.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import dev.sam.asteroidsparts.features.actions.ActionRefusal
import dev.sam.asteroidsparts.features.actions.ActionResult
import dev.sam.asteroidsparts.features.actions.RingerControl
import dev.sam.asteroidsparts.features.actions.RingerMode

/** The public API, for builds without the ROM's route. Silent also involves Do Not Disturb here. */
internal class PublicRingerControl(private val context: Context) : RingerControl {
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)

    override fun mode(): RingerMode? = audio?.let { ringerMode(it.ringerMode) }

    override fun set(mode: RingerMode): ActionResult {
        val audio = audio ?: return ActionResult.Refused(ActionRefusal.SERVICE_UNAVAILABLE)
        if (audio.isVolumeFixed) return ActionResult.Refused(ActionRefusal.FIXED_VOLUME)
        if (context.checkSelfPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            return ActionResult.Refused(ActionRefusal.PERMISSION_DENIED)
        }
        // Android enforces Notification Policy Access when this would change DND.
        audio.ringerMode = mode.audioValue
        return if (audio.ringerMode == mode.audioValue) ActionResult.Requested
        else ActionResult.Refused(ActionRefusal.PLATFORM_REJECTED)
    }
}

internal val RingerMode.audioValue: Int
    get() = when (this) {
        RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
        RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
        RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
    }

internal fun ringerMode(audioValue: Int): RingerMode? =
    RingerMode.entries.firstOrNull { it.audioValue == audioValue }
