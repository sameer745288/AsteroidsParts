package dev.sam.asteroidsparts.features.glyph.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class CallContact(val key: String, val name: String)

internal object CallContacts {
    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun list(context: Context): List<CallContact> = withContext(Dispatchers.IO) {
        if (!allowed(context)) return@withContext emptyList()
        val columns = arrayOf(Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY)
        val result = mutableListOf<CallContact>()
        context.contentResolver.query(Contacts.CONTENT_URI, columns,
            "${Contacts.HAS_PHONE_NUMBER} > 0", null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val key = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                result += CallContact(key, cursor.getString(1)?.takeIf { it.isNotBlank() } ?: "Unnamed contact")
            }
        }
        result.distinctBy { it.key }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** Resolve via the Android provider, never suffix-match or store a caller's number. */
    suspend fun lookup(context: Context, number: String): String? = withContext(Dispatchers.IO) {
        if (!allowed(context) || number.isBlank()) return@withContext null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val keys = mutableSetOf<String>()
        context.contentResolver.query(uri, arrayOf(PhoneLookup.LOOKUP_KEY), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.takeIf { it.isNotBlank() }?.let(keys::add)
        }
        // Multiple distinct contacts with the same number are ambiguous: use global settings.
        keys.singleOrNull()
    }
}
