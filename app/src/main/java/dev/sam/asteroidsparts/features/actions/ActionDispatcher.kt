package dev.sam.asteroidsparts.features.actions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

internal enum class MediaAction { PLAY_PAUSE, NEXT, PREVIOUS }
internal enum class RingerAction { NORMAL, VIBRATE, SILENT }

internal sealed interface ActionCommand {
    data class Launch(val component: LauncherComponent) : ActionCommand
    data object OpenCamera : ActionCommand
    data object RearFlashlight : ActionCommand
    data object GlyphTorch : ActionCommand
    data class Media(val action: MediaAction) : ActionCommand
    data class Ringer(val action: RingerAction) : ActionCommand
}

internal enum class ActionRefusal {
    STALE_REQUEST, BUSY, USER_UNAVAILABLE, DISPLAY_ASLEEP, KEYGUARD, FOREGROUND_REQUIRED,
    APP_UNAVAILABLE, PERMISSION_DENIED, SERVICE_UNAVAILABLE, FLASH_UNAVAILABLE,
    GLYPH_POLICY_BLOCKED, GLYPH_PREVIEW_ONLY, RINGER_SETTINGS_UNAVAILABLE, FLIP_MANAGES_RINGER,
    FIXED_VOLUME, NO_VIBRATOR, PLATFORM_REJECTED, NOT_IMPLEMENTED, REQUIRES_ROM,
}

internal sealed interface ActionResult {
    data object NoAction : ActionResult
    /** The platform accepted the request. This conveys no delivery acknowledgement. */
    data object Requested : ActionResult
    data object AlreadySet : ActionResult
    data class Refused(val reason: ActionRefusal) : ActionResult
    data object Failed : ActionResult
}

internal data class ActionEnvironment(
    val userAvailable: Boolean,
    val displayInteractive: Boolean,
    val keyguardShowing: Boolean,
    val foregroundLaunchAllowed: Boolean,
) {
    fun refusal(command: ActionCommand): ActionRefusal? = when {
        !userAvailable -> ActionRefusal.USER_UNAVAILABLE
        command.requiresUnlockedDisplay && !displayInteractive -> ActionRefusal.DISPLAY_ASLEEP
        command.requiresUnlockedDisplay && keyguardShowing -> ActionRefusal.KEYGUARD
        (command is ActionCommand.Launch || command == ActionCommand.OpenCamera) &&
            !foregroundLaunchAllowed -> ActionRefusal.FOREGROUND_REQUIRED
        else -> null
    }
}

/** Torch and media controls remain available while the device is locked or its display is off. */
private val ActionCommand.requiresUnlockedDisplay: Boolean
    get() = when (this) {
        is ActionCommand.Launch, ActionCommand.OpenCamera, is ActionCommand.Ringer -> true
        ActionCommand.RearFlashlight, ActionCommand.GlyphTorch, is ActionCommand.Media -> false
    }

internal fun BuiltInFunction.command(): ActionCommand? = when (this) {
    BuiltInFunction.OPEN_CAMERA -> ActionCommand.OpenCamera
    BuiltInFunction.REAR_FLASHLIGHT -> ActionCommand.RearFlashlight
    BuiltInFunction.GLYPH_TORCH -> ActionCommand.GlyphTorch
    BuiltInFunction.MEDIA_PLAY_PAUSE -> ActionCommand.Media(MediaAction.PLAY_PAUSE)
    BuiltInFunction.MEDIA_NEXT -> ActionCommand.Media(MediaAction.NEXT)
    BuiltInFunction.MEDIA_PREVIOUS -> ActionCommand.Media(MediaAction.PREVIOUS)
    BuiltInFunction.RINGER_NORMAL -> ActionCommand.Ringer(RingerAction.NORMAL)
    BuiltInFunction.RINGER_VIBRATE -> ActionCommand.Ringer(RingerAction.VIBRATE)
    BuiltInFunction.RINGER_SILENT -> ActionCommand.Ringer(RingerAction.SILENT)
    BuiltInFunction.OPEN_WALLET, BuiltInFunction.SCREENSHOT, BuiltInFunction.DIGITAL_ASSISTANT,
    BuiltInFunction.HOME, BuiltInFunction.BACK, BuiltInFunction.RECENTS -> null
}

internal sealed interface PreparedAction {
    data class Ready(val request: () -> ActionResult) : PreparedAction
    data class Refused(val reason: ActionRefusal) : PreparedAction
}

internal interface ActionBackend {
    fun environment(): ActionEnvironment

    /** Preparation may suspend. The returned synchronous request is the sole side effect. */
    suspend fun prepare(command: ActionCommand): PreparedAction
}

/** Shared by gesture sources. A caller must supply its live session and settings validity check. */
internal class ActionDispatcher(
    private val backend: ActionBackend,
    private val executionDispatcher: CoroutineDispatcher,
) {
    private val inFlight = Mutex()

    suspend fun dispatch(action: ActionSpec, stillCurrent: () -> Boolean): ActionResult =
        withContext(executionDispatcher) {
            val command = when (action) {
                ActionSpec.None -> return@withContext ActionResult.NoAction
                is ActionSpec.LaunchApp -> ActionCommand.Launch(action.component)
                is ActionSpec.Function -> action.function.command() ?: return@withContext ActionResult.Refused(
                    if (action.function == BuiltInFunction.OPEN_WALLET) ActionRefusal.NOT_IMPLEMENTED
                    else ActionRefusal.REQUIRES_ROM,
                )
            }

            if (!inFlight.tryLock()) return@withContext ActionResult.Refused(ActionRefusal.BUSY)
            try {
                admissionRefusal(command, stillCurrent)?.let { return@withContext ActionResult.Refused(it) }
                val prepared = backend.prepare(command)
                currentCoroutineContext().ensureActive()
                admissionRefusal(command, stillCurrent)?.let { return@withContext ActionResult.Refused(it) }
                when (prepared) {
                    is PreparedAction.Refused -> ActionResult.Refused(prepared.reason)
                    is PreparedAction.Ready -> prepared.request()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                ActionResult.Refused(ActionRefusal.PERMISSION_DENIED)
            } catch (_: RuntimeException) {
                ActionResult.Failed
            } finally {
                inFlight.unlock()
            }
        }

    private fun admissionRefusal(command: ActionCommand, stillCurrent: () -> Boolean): ActionRefusal? {
        if (!stillCurrent()) return ActionRefusal.STALE_REQUEST
        val refusal = backend.environment().refusal(command)
        return if (stillCurrent()) refusal else ActionRefusal.STALE_REQUEST
    }
}
