package dev.sam.asteroidsparts.features.actions.android

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.os.VibratorManager
import android.provider.MediaStore
import android.view.Display
import android.view.KeyEvent
import dev.sam.asteroidsparts.features.actions.ActionBackend
import dev.sam.asteroidsparts.features.actions.ActionCommand
import dev.sam.asteroidsparts.features.actions.ActionDispatcher
import dev.sam.asteroidsparts.features.actions.ActionEnvironment
import dev.sam.asteroidsparts.features.actions.ActionRefusal
import dev.sam.asteroidsparts.features.actions.ActionResult
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.MediaAction
import dev.sam.asteroidsparts.features.actions.PreparedAction
import dev.sam.asteroidsparts.features.actions.RingerAction
import dev.sam.asteroidsparts.features.actions.RingerSwitcher
import dev.sam.asteroidsparts.features.actions.SystemActions
import dev.sam.asteroidsparts.features.actions.apps.launchableActivities
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphTorchState
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The host owns the dispatcher. The Activity provider must only return a live foreground window. */
internal fun androidActionDispatcher(
    context: Context,
    foregroundActivity: () -> Activity? = { null },
    systemActions: () -> SystemActions? = { null },
): ActionDispatcher = ActionDispatcher(
    AndroidActionBackend(context.applicationContext, foregroundActivity, systemActions),
    Dispatchers.Main.immediate,
)

/** Shared by gesture hosts so input policy and action admission read the same device state. */
internal fun Context.actionEnvironment(
    foregroundLaunchAllowed: Boolean = false,
    systemActionsAvailable: Boolean = false,
): ActionEnvironment {
    val users = getSystemService(UserManager::class.java)
    val power = getSystemService(PowerManager::class.java)
    val keyguard = getSystemService(KeyguardManager::class.java)
    val display = getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    return ActionEnvironment(
        userAvailable = users?.isUserUnlocked == true && users.isUserForeground,
        displayInteractive = power?.isInteractive == true && display?.state == Display.STATE_ON,
        keyguardShowing = keyguard == null || keyguard.isKeyguardLocked || keyguard.isDeviceLocked,
        foregroundLaunchAllowed = foregroundLaunchAllowed,
        systemActionsAvailable = systemActionsAvailable,
    )
}

private class AndroidActionBackend(
    private val context: Context,
    private val foregroundActivity: () -> Activity?,
    private val systemActions: () -> SystemActions?,
) : ActionBackend {
    override fun environment() = context.actionEnvironment(
        foregroundLaunchAllowed = launchActivity() != null,
        systemActionsAvailable = systemActions() != null,
    )

    override suspend fun prepare(command: ActionCommand): PreparedAction = when (command) {
        is ActionCommand.Launch -> prepareLaunch(command.component)
        ActionCommand.OpenCamera -> prepareStart(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) {
            it.openCamera()
        }
        ActionCommand.RearFlashlight -> prepareFlashlight()
        ActionCommand.GlyphTorch -> PreparedAction.Ready(::toggleGlyphTorch)
        is ActionCommand.Media -> PreparedAction.Ready { sendMedia(command.action) }
        is ActionCommand.Ringer -> prepareRinger(command.action)
        is ActionCommand.System -> PreparedAction.Ready {
            systemActions()?.perform(command.action) ?: ActionResult.Refused(ActionRefusal.REQUIRES_ROM)
        }
    }

    private fun launchActivity(): Activity? = foregroundActivity()?.takeIf {
        it.applicationContext === context && !it.isFinishing && !it.isDestroyed &&
            it.hasWindowFocus() && it.display?.displayId == Display.DEFAULT_DISPLAY
    }

    private suspend fun prepareLaunch(component: LauncherComponent): PreparedAction {
        val exists = withContext(Dispatchers.IO) {
            launchableActivities(context, component.packageName).any {
                val activity = it.activityInfo
                activity.packageName == component.packageName && activity.name == component.className
            }
        }
        if (!exists) return PreparedAction.Refused(ActionRefusal.APP_UNAVAILABLE)
        val intent = Intent.makeMainActivity(ComponentName(component.packageName, component.className))
        return prepareStart(intent) { it.launch(component) }
    }

    /** The ROM starts activities for a key press. Elsewhere only a foreground window may. */
    private fun prepareStart(intent: Intent, viaSystem: (SystemActions) -> ActionResult) =
        PreparedAction.Ready {
            val system = systemActions()
            val activity = launchActivity()
            if (system != null) {
                viaSystem(system)
            } else if (activity == null) {
                ActionResult.Refused(ActionRefusal.FOREGROUND_REQUIRED)
            } else {
                try {
                    activity.startActivity(intent)
                    ActionResult.Requested
                } catch (_: ActivityNotFoundException) {
                    ActionResult.Refused(ActionRefusal.APP_UNAVAILABLE)
                }
            }
        }

    private suspend fun prepareFlashlight(): PreparedAction {
        val camera = context.getSystemService(CameraManager::class.java)
            ?: return PreparedAction.Refused(ActionRefusal.SERVICE_UNAVAILABLE)
        try {
            val id = withContext(Dispatchers.IO) {
                camera.cameraIdList.firstOrNull {
                    val characteristics = camera.getCameraCharacteristics(it)
                    characteristics[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK &&
                        characteristics[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
                }
            } ?: return PreparedAction.Refused(ActionRefusal.FLASH_UNAVAILABLE)

            val enabled = withTimeoutOrNull(TORCH_STATE_TIMEOUT_MS) {
                callbackFlow<Boolean?> {
                    val callback = object : CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                            if (cameraId == id) trySend(enabled)
                        }

                        override fun onTorchModeUnavailable(cameraId: String) {
                            if (cameraId == id) trySend(null)
                        }
                    }
                    camera.registerTorchCallback(context.mainExecutor, callback)
                    awaitClose { camera.unregisterTorchCallback(callback) }
                }.first()
            } ?: return PreparedAction.Refused(ActionRefusal.FLASH_UNAVAILABLE)

            return PreparedAction.Ready {
                try {
                    camera.setTorchMode(id, !enabled)
                    ActionResult.Requested
                } catch (_: CameraAccessException) {
                    ActionResult.Refused(ActionRefusal.FLASH_UNAVAILABLE)
                } catch (_: IllegalArgumentException) {
                    ActionResult.Refused(ActionRefusal.FLASH_UNAVAILABLE)
                }
            }
        } catch (_: CameraAccessException) {
            return PreparedAction.Refused(ActionRefusal.FLASH_UNAVAILABLE)
        }
    }

    private fun toggleGlyphTorch(): ActionResult {
        val controller = GlyphController.get(context)
        if (controller.torchPreviewOnly) return ActionResult.Refused(ActionRefusal.GLYPH_PREVIEW_ONLY)
        if (controller.currentTorchState() == GlyphTorchState.BLOCKED) {
            return ActionResult.Refused(ActionRefusal.GLYPH_POLICY_BLOCKED)
        }
        controller.toggleTorch()
        return if (controller.currentTorchState() == GlyphTorchState.BLOCKED) {
            ActionResult.Refused(ActionRefusal.GLYPH_POLICY_BLOCKED)
        } else ActionResult.Requested
    }

    private fun sendMedia(action: MediaAction): ActionResult {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: return ActionResult.Refused(ActionRefusal.SERVICE_UNAVAILABLE)
        val code = when (action) {
            MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        return ActionResult.Requested
    }

    private suspend fun prepareRinger(action: RingerAction): PreparedAction {
        // The first press after this process starts can arrive before the settings do.
        val glyph = withTimeoutOrNull(SETTINGS_TIMEOUT_MS) {
            GlyphSettingsRepository.get(context).state.first { it != GlyphSettingsState.Loading }
        } as? GlyphSettingsState.Ready
        return PreparedAction.Ready {
            RingerSwitcher(
                control = systemActions()?.ringer ?: PublicRingerControl(context),
                hasVibrator = {
                    context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.hasVibrator() == true
                },
                flipManagesRinger = glyph?.settings?.let {
                    it.flipToGlyphEnabled && it.flipRingerMode != FlipRingerMode.FOLLOW_SYSTEM
                },
            ).apply(action)
        }
    }

    private companion object {
        const val TORCH_STATE_TIMEOUT_MS = 1_000L
        const val SETTINGS_TIMEOUT_MS = 500L
    }
}
