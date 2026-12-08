package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read-only, best-effort ringtone selection. Does not start or replace Telecom audio. */
internal object CallRingtoneSource {
    suspend fun load(context: Context, contactKey: String?): GlyphAnimation? = withContext(Dispatchers.IO) {
        try {
            val custom = if (contactKey != null && CallContacts.allowed(context)) {
                context.contentResolver.query(Contacts.CONTENT_URI, arrayOf(Contacts.CUSTOM_RINGTONE),
                    "${Contacts.LOOKUP_KEY} = ?", arrayOf(contactKey), null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            } else null
            if (custom != null && custom.isBlank()) return@withContext null // silent contact
            val default = custom == null || RingtoneManager.isDefault(Uri.parse(custom))
            val uri = if (default) RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                else Uri.parse(custom)
            if (uri == null) return@withContext null
            // Try the system's cached default URI if direct media access is unavailable.
            val animation = try {
                context.contentResolver.openInputStream(uri)?.use(EmbeddedGlyphRingtone::read)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: java.io.FileNotFoundException) {
                if (!default) throw error
                readDefault(context)
            } catch (error: SecurityException) {
                if (!default) throw error
                readDefault(context)
            }
            animation
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            Log.d("GlyphCalls", "Embedded ringtone unavailable: ${error.javaClass.simpleName}")
            null
        }
    }

    private fun readDefault(context: Context): GlyphAnimation? =
        context.contentResolver.openInputStream(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            ?.use(EmbeddedGlyphRingtone::read)
}
