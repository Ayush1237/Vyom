package app.voiceagent.skills

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import app.voiceagent.core.Phonetic

data class Contact(val name: String, val number: String) {
    /** Digits only, with India's country code added to 10-digit numbers, as WhatsApp expects. */
    val internationalDigits: String
        get() {
            val digits = number.filter { it.isDigit() }.removePrefix("00")
            return when {
                digits.length == 10 -> "91$digits"
                digits.length == 11 && digits.startsWith("0") -> "91${digits.drop(1)}"
                else -> digits
            }
        }
}

/** Finds people in the phone's contacts by name, including sound-alike and Hindi spellings. */
class Contacts(context: Context) {
    private val appContext = context.applicationContext

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun find(name: String): Contact? {
        if (!hasPermission()) return null
        val all = mutableListOf<Contact>()
        appContext.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null,
            null,
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val display = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                all += Contact(display, number)
            }
        }
        return Phonetic.best(name, all) { it.name }
    }
}
