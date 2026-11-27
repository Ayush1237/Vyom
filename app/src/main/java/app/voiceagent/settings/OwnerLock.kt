package app.voiceagent.settings

import android.content.Context
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The owner passkey. Changing wake words, SOS words or SOS contacts needs it, so nobody else can
 * change how Vyom wakes up or who gets your emergency messages. Only a salted hash is stored.
 */
class OwnerLock(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("owner_lock", Context.MODE_PRIVATE)

    fun isSet(): Boolean = prefs.contains(KEY_HASH)

    /** Sets the passkey the first time. Returns false if one exists or the passkey is too short. */
    fun create(passkey: String): Boolean {
        if (isSet() || passkey.length < MIN_LENGTH) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit {
            putString(KEY_SALT, salt.toHex())
            putString(KEY_HASH, hash(passkey, salt))
        }
        return true
    }

    fun verify(passkey: String): Boolean {
        val salt = prefs.getString(KEY_SALT, null)?.fromHex() ?: return false
        val stored = prefs.getString(KEY_HASH, null) ?: return false
        return MessageDigest.isEqual(stored.toByteArray(), hash(passkey, salt).toByteArray())
    }

    /** Changes the passkey; needs the old one. */
    fun change(old: String, new: String): Boolean {
        if (!verify(old) || new.length < MIN_LENGTH) return false
        prefs.edit { clear() }
        return create(new)
    }

    private fun hash(passkey: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var bytes = salt + passkey.toByteArray()
        repeat(ROUNDS) { bytes = digest.digest(bytes + salt) }
        return bytes.toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        const val MIN_LENGTH = 4
        private const val ROUNDS = 20_000
        private const val KEY_HASH = "hash"
        private const val KEY_SALT = "salt"
    }
}
