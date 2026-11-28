package app.voiceagent.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.WakeMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Stores every feature switch, the chosen voices, wake words and SOS settings on the phone. Nothing here is synced anywhere. */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val flags: Flow<Map<FeatureFlag, Boolean>> = store.data.map { prefs ->
        FeatureFlag.entries.associateWith { prefs[booleanPreferencesKey(it.key)] ?: it.defaultOn }
    }

    /** Text-to-speech voice for English replies, or null for the default. */
    val voiceName: Flow<String?> = store.data.map { it[VOICE_NAME] }

    /** Text-to-speech voice for Hindi replies, or null for the default. */
    val hindiVoiceName: Flow<String?> = store.data.map { it[HINDI_VOICE_NAME] }

    /** Phrases that wake her, e.g. "hey vyom", "suno babu". Changed only with the owner passkey. */
    val wakePhrases: Flow<List<String>> = store.data.map { prefs ->
        prefs[WAKE_PHRASES]?.sorted()?.ifEmpty { null } ?: WakeMatcher.DEFAULT_WAKE
    }

    /** Phrases that start SOS straight away, even without the wake word. */
    val sosPhrases: Flow<List<String>> = store.data.map { prefs ->
        prefs[SOS_PHRASES]?.sorted()?.ifEmpty { null } ?: WakeMatcher.DEFAULT_SOS
    }

    /** Trusted people for SOS, as "Name|number". */
    val sosContacts: Flow<List<TrustedContact>> = store.data.map { prefs ->
        prefs[SOS_CONTACTS].orEmpty().mapNotNull { TrustedContact.parse(it) }.sortedBy { it.name }
    }

    /** Apps the owner added to, or removed from, the "step aside for" list (package names). */
    val paymentAdded: Flow<Set<String>> = store.data.map { it[PAYMENT_ADDED].orEmpty() }
    val paymentRemoved: Flow<Set<String>> = store.data.map { it[PAYMENT_REMOVED].orEmpty() }

    suspend fun addPaymentApp(pkg: String) {
        store.edit {
            it[PAYMENT_ADDED] = it[PAYMENT_ADDED].orEmpty() + pkg
            it[PAYMENT_REMOVED] = it[PAYMENT_REMOVED].orEmpty() - pkg
        }
    }

    suspend fun removePaymentApp(pkg: String) {
        store.edit {
            it[PAYMENT_ADDED] = it[PAYMENT_ADDED].orEmpty() - pkg
            it[PAYMENT_REMOVED] = it[PAYMENT_REMOVED].orEmpty() + pkg
        }
    }

    suspend fun setWakePhrases(phrases: List<String>) {
        store.edit { it[WAKE_PHRASES] = phrases.map { p -> p.trim().lowercase() }.filter { p -> p.isNotEmpty() }.toSet() }
    }

    suspend fun setSosPhrases(phrases: List<String>) {
        store.edit { it[SOS_PHRASES] = phrases.map { p -> p.trim().lowercase() }.filter { p -> p.isNotEmpty() }.toSet() }
    }

    suspend fun setSosContacts(contacts: List<TrustedContact>) {
        store.edit { it[SOS_CONTACTS] = contacts.map { c -> c.encode() }.toSet() }
    }

    suspend fun isOn(flag: FeatureFlag): Boolean = flags.first()[flag] ?: flag.defaultOn

    suspend fun set(flag: FeatureFlag, on: Boolean) {
        store.edit { it[booleanPreferencesKey(flag.key)] = on }
    }

    suspend fun setVoiceName(name: String) {
        store.edit { it[VOICE_NAME] = name }
    }

    suspend fun setHindiVoiceName(name: String) {
        store.edit { it[HINDI_VOICE_NAME] = name }
    }

    private companion object {
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val HINDI_VOICE_NAME = stringPreferencesKey("hindi_voice_name")
        val WAKE_PHRASES = stringSetPreferencesKey("wake_phrases")
        val SOS_PHRASES = stringSetPreferencesKey("sos_phrases")
        val SOS_CONTACTS = stringSetPreferencesKey("sos_contacts")
        val PAYMENT_ADDED = stringSetPreferencesKey("payment_added")
        val PAYMENT_REMOVED = stringSetPreferencesKey("payment_removed")
    }
}

/** Someone the owner trusts to receive SOS messages. */
data class TrustedContact(val name: String, val number: String) {
    fun encode(): String = "${name.replace("|", " ")}|$number"

    companion object {
        fun parse(raw: String): TrustedContact? {
            val parts = raw.split('|')
            return if (parts.size == 2 && parts[1].isNotBlank()) TrustedContact(parts[0], parts[1]) else null
        }
    }
}
