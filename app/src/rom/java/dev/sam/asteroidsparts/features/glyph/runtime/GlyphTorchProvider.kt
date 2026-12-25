package dev.sam.asteroidsparts.features.glyph.runtime

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphTorchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Lets SystemUI show that the Glyph Torch is on, and turn it off. It can not turn it on.
 * Every change is announced, also the first state of a new process, so nobody has to poll.
 */
class GlyphTorchProvider : ContentProvider() {
    private val scope = MainScope()

    override fun onCreate(): Boolean {
        val context = requireNotNull(context)
        // Not before the application itself is up.
        scope.launch(Dispatchers.Main) {
            GlyphController.get(context).torchState.collect {
                context.contentResolver.notifyChange(STATE, null)
            }
        }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = requireNotNull(context)
        // Android leaves this check to the provider for calls.
        context.enforceCallingPermission(SYSTEM_UI, null)
        val controller = GlyphController.get(context)
        return when (method) {
            "state" -> Bundle().apply {
                val torch = controller.currentTorchState()
                putBoolean("on", torch.requested)
                putBoolean("paused", torch == GlyphTorchState.PAUSED)
            }
            "off" -> {
                scope.launch { controller.turnOffTorch() }
                null
            }
            else -> null
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?,
        selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<String>?) = 0

    private companion object {
        /** Not in the public SDK. */
        const val SYSTEM_UI = "android.permission.STATUS_BAR_SERVICE"
        val STATE: Uri = Uri.parse("content://dev.sam.asteroidsparts.glyphtorch/state")
    }
}
