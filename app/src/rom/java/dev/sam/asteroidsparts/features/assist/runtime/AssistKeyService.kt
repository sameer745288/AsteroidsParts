package dev.sam.asteroidsparts.features.assist.runtime

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import dev.sam.asteroidsparts.assist.IAssistKeyActions
import dev.sam.asteroidsparts.assist.IAssistKeyInput
import dev.sam.asteroidsparts.features.actions.SystemActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

/**
 * Bound by the ROM's key handler in system_server for the foreground user. It is not exported,
 * so Android refuses other apps. Each report also checks the caller's UID.
 */
class AssistKeyService : Service() {
    private var session: Session? = null

    override fun onBind(intent: Intent): IBinder {
        session?.close()
        return Session().also { session = it }.binder
    }

    // Invalidate queued input now. A new bind can reach this instance before onDestroy.
    override fun onUnbind(intent: Intent): Boolean {
        closeSession()
        return false
    }

    override fun onDestroy() {
        closeSession()
        super.onDestroy()
    }

    private fun closeSession() {
        session?.close()
        session = null
    }

    private inner class Session : AutoCloseable {
        private val main = Handler(Looper.getMainLooper())
        private val scope: CoroutineScope = MainScope()
        // Main-thread confined. Stays null with a system image that has no action support.
        private var systemActions: SystemActions? = null
        private val runtime = AndroidAssistKeyRuntime(
            this@AssistKeyService, scope, systemActions = { systemActions },
        )
        private val ingress = AssistKeyIngress(Binder::getCallingUid, { main.post(it) }, runtime::onTransition)

        val binder = object : IAssistKeyInput.Stub() {
            override fun onKey(
                deviceId: Int, down: Boolean, downTime: Long, eventTime: Long, canceled: Boolean,
            ) = ingress.onKey(deviceId, down, downTime, eventTime, canceled)

            override fun attach(actions: IAssistKeyActions) =
                ingress.onAttach { systemActions = RomSystemActions(actions) }
        }

        override fun close() {
            ingress.close()
            runtime.close()
            scope.cancel()
        }
    }
}
