package app.voiceagent.memory

import android.content.Context
import androidx.core.content.edit
import app.voiceagent.core.Phonetic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Things the owner asked Vyom to remember ("yaad rakho ki mera birthday 5 June ko hai").
 * Kept only on the phone, used by her brain, and erasable any time.
 */
class MemoryStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("memories", Context.MODE_PRIVATE)
    private val _facts = MutableStateFlow(load())
    val facts: StateFlow<List<String>> = _facts.asStateFlow()

    fun add(fact: String) {
        val clean = fact.trim().trimEnd('.', '।')
        if (clean.isEmpty() || _facts.value.any { it.equals(clean, ignoreCase = true) }) return
        save(_facts.value + clean)
    }

    /** Forgets the fact that best matches [hint]. Returns false if nothing matched. */
    fun forget(hint: String): Boolean {
        val words = hint.lowercase().split(' ').filter { it.length > 2 }
        val match = _facts.value.firstOrNull { fact -> words.any { fact.lowercase().contains(it) } }
            ?: Phonetic.best(hint, _facts.value, minScore = 0.6) { it }
            ?: return false
        save(_facts.value - match)
        return true
    }

    fun remove(fact: String) = save(_facts.value - fact)

    fun clear() = save(emptyList())

    private fun load(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<String>) {
        prefs.edit { putString(KEY, JSONArray(list).toString()) }
        _facts.value = list
    }

    companion object {
        private const val KEY = "facts"

        @Volatile
        private var instance: MemoryStore? = null

        fun get(context: Context): MemoryStore =
            instance ?: synchronized(this) {
                instance ?: MemoryStore(context.applicationContext).also { instance = it }
            }
    }
}
