package app.voiceagent.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.voiceagent.core.FeatureFlag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Stores every feature switch and the chosen voices on the phone. Nothing here is synced anywhere. */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val flags: Flow<Map<FeatureFlag, Boolean>> = store.data.map { prefs ->
        FeatureFlag.entries.associateWith { prefs[booleanPreferencesKey(it.key)] ?: it.defaultOn }
    }

    /** Text-to-speech voice for English replies, or null for the default. */
    val voiceName: Flow<String?> = store.data.map { it[VOICE_NAME] }

    /** Text-to-speech voice for Hindi replies, or null for the default. */
    val hindiVoiceName: Flow<String?> = store.data.map { it[HINDI_VOICE_NAME] }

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
    }
}
