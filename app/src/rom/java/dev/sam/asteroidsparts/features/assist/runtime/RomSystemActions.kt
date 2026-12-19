package dev.sam.asteroidsparts.features.assist.runtime

import android.os.RemoteException
import dev.sam.asteroidsparts.assist.IAssistKeyActions
import dev.sam.asteroidsparts.features.actions.ActionRefusal
import dev.sam.asteroidsparts.features.actions.ActionResult
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.RingerControl
import dev.sam.asteroidsparts.features.actions.RingerMode
import dev.sam.asteroidsparts.features.actions.SystemAction
import dev.sam.asteroidsparts.features.actions.SystemActions
import dev.sam.asteroidsparts.features.actions.android.audioValue
import dev.sam.asteroidsparts.features.actions.android.ringerMode

/** Talks to the key handler's AssistKeyActions in system_server for one connection. */
internal class RomSystemActions(private val actions: IAssistKeyActions) : SystemActions {
    override val ringer = object : RingerControl {
        override fun mode(): RingerMode? = try {
            ringerMode(actions.soundMode)
        } catch (_: RemoteException) {
            null
        }

        override fun set(mode: RingerMode) = request { setSoundMode(mode.audioValue) }
    }

    override fun launch(component: LauncherComponent) =
        request { launchApp(component.packageName, component.className) }

    override fun openCamera() = request { perform(IAssistKeyActions.ACTION_CAMERA) }

    override fun perform(action: SystemAction) = request {
        perform(when (action) {
            SystemAction.WALLET -> IAssistKeyActions.ACTION_WALLET
            SystemAction.ASSISTANT -> IAssistKeyActions.ACTION_ASSISTANT
            SystemAction.SCREENSHOT -> IAssistKeyActions.ACTION_SCREENSHOT
            SystemAction.HOME -> IAssistKeyActions.ACTION_HOME
            SystemAction.BACK -> IAssistKeyActions.ACTION_BACK
            SystemAction.RECENTS -> IAssistKeyActions.ACTION_RECENTS
            SystemAction.NOTIFICATIONS -> IAssistKeyActions.ACTION_NOTIFICATIONS
        })
    }

    private inline fun request(call: IAssistKeyActions.() -> Int): ActionResult {
        val code = try {
            actions.call()
        } catch (_: RemoteException) {
            return ActionResult.Refused(ActionRefusal.SERVICE_UNAVAILABLE)
        }
        return when (code) {
            IAssistKeyActions.RESULT_ACCEPTED -> ActionResult.Requested
            IAssistKeyActions.RESULT_ALREADY_SET -> ActionResult.AlreadySet
            IAssistKeyActions.RESULT_UNAVAILABLE -> ActionResult.Refused(ActionRefusal.APP_UNAVAILABLE)
            IAssistKeyActions.RESULT_STALE -> ActionResult.Refused(ActionRefusal.STALE_REQUEST)
            IAssistKeyActions.RESULT_USER_UNAVAILABLE -> ActionResult.Refused(ActionRefusal.USER_UNAVAILABLE)
            IAssistKeyActions.RESULT_DISPLAY_ASLEEP -> ActionResult.Refused(ActionRefusal.DISPLAY_ASLEEP)
            IAssistKeyActions.RESULT_KEYGUARD -> ActionResult.Refused(ActionRefusal.KEYGUARD)
            IAssistKeyActions.RESULT_DO_NOT_DISTURB -> ActionResult.Refused(ActionRefusal.DO_NOT_DISTURB)
            IAssistKeyActions.RESULT_FIXED_VOLUME -> ActionResult.Refused(ActionRefusal.FIXED_VOLUME)
            IAssistKeyActions.RESULT_DENIED -> ActionResult.Refused(ActionRefusal.PERMISSION_DENIED)
            else -> ActionResult.Failed
        }
    }
}
