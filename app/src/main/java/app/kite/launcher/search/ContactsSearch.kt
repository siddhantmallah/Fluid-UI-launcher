package app.kite.launcher.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import app.kite.launcher.system.SystemActions

data class ContactHit(val id: Long, val lookupKey: String, val name: String) {
    fun open(context: Context) {
        SystemActions.start(context, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(id, lookupKey)))
    }
}

object ContactsSearch {
    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Blocking — call from a background dispatcher. */
    fun search(context: Context, query: String, limit: Int = 4): List<ContactHit> {
        if (!hasPermission(context) || query.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query.trim()))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
        )
        val results = mutableListOf<ContactHit>()
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext() && results.size < limit) {
                    val name = c.getString(2) ?: continue
                    results += ContactHit(c.getLong(0), c.getString(1) ?: continue, name)
                }
            }
        }
        return results
    }
}
