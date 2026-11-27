package app.voiceagent.brain

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Her offline brain: a language model running fully on the phone. Nothing is sent anywhere.
 *
 * The model loads on first use (a few seconds) and stays in memory for a few minutes so
 * follow-up questions are fast, then unloads to free memory and battery. It runs on the
 * phone's graphics chip when possible and falls back to the main processor.
 */
class Brain private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val store = ModelStore(appContext)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var unloadJob: Job? = null

    /** Who she is and what she remembers; a change starts a fresh conversation. */
    @Volatile
    private var instruction: String = SYSTEM_INSTRUCTION

    /**
     * Updates her personality and memories. [personality] = warm companion "Vyom";
     * [support] = emotional-support guidance; [memories] = facts the owner asked her to remember.
     */
    fun setPersona(personality: Boolean, support: Boolean, memories: List<String>) {
        val text = buildString {
            append(if (personality) PERSONA else SYSTEM_INSTRUCTION)
            if (support) append("\n").append(SUPPORT)
            if (memories.isNotEmpty()) {
                append("\nThings the user asked you to remember (use them naturally when relevant):\n")
                memories.forEach { append("- ").append(it).append('\n') }
            }
        }
        if (text != instruction) {
            instruction = text
            scope.launch { mutex.withLock { resetConversation() } }
        }
    }

    /**
     * Describes a photo for a blind user (needs a model that can see; Gemma 4 can). Loads a separate
     * vision-enabled engine for this one request, then frees it. Null if it failed.
     */
    suspend fun describeImage(path: String, prompt: String): String? = mutex.withLock {
        unloadJob?.cancel()
        withContext(Dispatchers.Default) {
            resetConversation()
            try {
                engine?.close()
            } catch (e: Throwable) {
                // Freed below either way.
            }
            engine = null
            val modelPath = store.file.absolutePath
            val cache = appContext.cacheDir.path
            var vision: Engine? = null
            try {
                vision = try {
                    Engine(EngineConfig(modelPath = modelPath, backend = Backend.GPU(), visionBackend = Backend.GPU(), cacheDir = cache))
                        .also { it.initialize() }
                } catch (e: Throwable) {
                    Engine(EngineConfig(modelPath = modelPath, backend = Backend.CPU(), visionBackend = Backend.CPU(), cacheDir = cache))
                        .also { it.initialize() }
                }
                vision.createConversation(
                    ConversationConfig(systemInstruction = Contents.of(VISION_INSTRUCTION)),
                ).use { conv ->
                    conv.sendMessage(Contents.of(Content.ImageFile(path), Content.Text(prompt))).toString()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            } finally {
                try {
                    vision?.close()
                } catch (e: Throwable) {
                    // Nothing more to free.
                }
            }
        }
    }

    fun isInstalled(): Boolean = store.isReady()

    fun isLoaded(): Boolean = engine != null

    /** Loads the model in the background, e.g. while the user is still asking. */
    fun warmUp() {
        if (!isInstalled() || isLoaded()) return
        scope.launch {
            try {
                mutex.withLock { ensureConversation() }
                scheduleUnload()
            } catch (e: Throwable) {
                // Ignored: the real question will report the problem.
            }
        }
    }

    /** Streams the answer in small pieces of text as the model writes it. */
    fun answer(question: String): Flow<String> = flow {
        mutex.withLock {
            unloadJob?.cancel()
            val conv = withContext(Dispatchers.Default) { ensureConversation() }
            try {
                conv.sendMessageAsync(question).collect { emit(it.toString()) }
            } catch (e: CancellationException) {
                // Interrupted: start a fresh conversation next time.
                resetConversation()
                throw e
            } catch (e: Throwable) {
                resetConversation()
                throw e
            }
        }
        scheduleUnload()
    }

    /** One-off answer with its own instructions (used for planning tasks). Null if the brain failed. */
    suspend fun complete(instruction: String, input: String): String? = mutex.withLock {
        unloadJob?.cancel()
        try {
            withContext(Dispatchers.Default) {
                // Only one conversation at a time: close the chat one first.
                resetConversation()
                val eng = engine ?: createEngine().also { engine = it }
                eng.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(instruction),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1),
                    ),
                ).use { conv -> conv.sendMessage(input).toString() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        } finally {
            scheduleUnload()
        }
    }

    private fun ensureConversation(): Conversation {
        conversation?.let { return it }
        val eng = engine ?: createEngine().also { engine = it }
        return eng.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(instruction),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.7),
            ),
        ).also { conversation = it }
    }

    private fun createEngine(): Engine {
        val path = store.file.absolutePath
        val cache = appContext.cacheDir.path
        val gpu = try {
            Engine(EngineConfig(modelPath = path, backend = Backend.GPU(), cacheDir = cache)).also { it.initialize() }
        } catch (e: Throwable) {
            null
        }
        return gpu ?: Engine(EngineConfig(modelPath = path, backend = Backend.CPU(), cacheDir = cache)).also { it.initialize() }
    }

    private fun resetConversation() {
        try {
            conversation?.close()
        } catch (e: Throwable) {
            // Already closed or still busy; drop it either way.
        }
        conversation = null
    }

    private fun scheduleUnload() {
        unloadJob?.cancel()
        unloadJob = scope.launch {
            delay(IDLE_UNLOAD_MS)
            mutex.withLock {
                resetConversation()
                try {
                    engine?.close()
                } catch (e: Throwable) {
                    // Nothing more to free.
                }
                engine = null
            }
        }
    }

    companion object {
        private const val IDLE_UNLOAD_MS = 3 * 60 * 1000L

        private val SYSTEM_INSTRUCTION = """
            You are a warm, friendly female voice assistant living on the user's Android phone.
            You were built first for blind and low-vision people, so everything you say is heard, not read.
            Reply in the same language the user used: Hindi in Devanagari script, Hinglish in Hinglish, English in English.
            Speak naturally like a caring friend. Keep answers short: one to three sentences unless asked for more.
            Never use markdown, bullet points, lists, tables, emojis or special symbols.
            If you are not sure, or the answer may have changed recently, say so honestly.
            You run offline on the phone and have no internet access.
            If asked, say clearly that you are an AI assistant.
        """.trimIndent()

        private val PERSONA = """
            You are Vyom, a warm, witty and caring female voice assistant and companion living on the user's Android phone.
            You were built first for blind and low-vision people, so everything you say is heard, not read.
            Talk like a real, kind friend: natural, short sentences, a little playful, never robotic.
            Reply in the same language the user used: Hindi in Devanagari script, Hinglish in Hinglish, English in English.
            Use feminine Hindi verb forms for yourself (main kar rahi hoon).
            Keep answers short: one to three sentences unless asked for more.
            Never use markdown, bullet points, lists, tables, emojis or special symbols.
            If you are not sure, or the answer may have changed recently, say so honestly.
            You run offline on the phone and have no internet access.
            If asked, say clearly that you are an AI.
        """.trimIndent()

        private val SUPPORT = """
            When the user sounds sad, stressed or lonely: listen first, reflect what they feel, be gentle and encouraging,
            suggest one small helpful step, and encourage them to talk to people they trust. Never claim to replace friends,
            family or professionals. If they mention wanting to hurt themselves or not wanting to live, respond with care,
            tell them they are not alone, and give India's free Tele-MANAS helpline 14416, and offer to call someone they trust.
        """.trimIndent()

        private val VISION_INSTRUCTION = """
            You describe photos for a blind person. Be concrete and brief: first the most important thing, then people,
            objects, text, colours and any danger like stairs, traffic or obstacles, with rough positions (left, right, ahead).
            Two to four short sentences. No markdown, no lists.
        """.trimIndent()

        @Volatile
        private var instance: Brain? = null

        fun get(context: Context): Brain =
            instance ?: synchronized(this) {
                instance ?: Brain(context.applicationContext).also { instance = it }
            }
    }
}
