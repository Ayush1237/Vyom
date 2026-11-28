package app.voiceagent

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.voiceagent.action.CommandExecutor
import app.voiceagent.brain.ModelState
import app.voiceagent.brain.ModelStore
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.WakeMatcher
import app.voiceagent.memory.MemoryStore
import app.voiceagent.output.Feedback
import app.voiceagent.safety.PaymentGuard
import app.voiceagent.service.AssistantService
import app.voiceagent.service.NotificationReader
import app.voiceagent.service.PhoneControlService
import app.voiceagent.settings.OwnerLock
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.settings.TrustedContact
import app.voiceagent.status.VoiceStatus
import app.voiceagent.ui.AppChoice
import app.voiceagent.ui.AppRoot
import app.voiceagent.ui.SetupItem
import app.voiceagent.ui.TAB_BRAIN
import app.voiceagent.ui.TAB_SAFETY
import app.voiceagent.ui.UiActions
import app.voiceagent.ui.UiState
import app.voiceagent.ui.VoiceChoice
import app.voiceagent.ui.VyomTheme
import app.voiceagent.wake.WakeModelState
import app.voiceagent.wake.WakeModelStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), UiActions {
    private lateinit var settings: SettingsRepository
    private lateinit var feedback: Feedback
    private lateinit var executor: CommandExecutor
    private lateinit var models: ModelStore
    private lateinit var wakeModels: WakeModelStore
    private lateinit var owner: OwnerLock
    private lateinit var memory: MemoryStore

    /** Bumped on resume so the setup checklist re-checks permissions. */
    private var resumeTick by mutableIntStateOf(0)
    private var passkeySet by mutableStateOf(false)
    private var unlocked by mutableStateOf(false)
    private var paymentApps by mutableStateOf(emptyList<AppChoice>())
    private var otherApps by mutableStateOf(emptyList<AppChoice>())

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.RECORD_AUDIO] == true) {
                startAssistant()
            } else if (result.containsKey(Manifest.permission.RECORD_AUDIO)) {
                lifecycleScope.launch { settings.set(FeatureFlag.MASTER, false) }
                feedback.say("I need the microphone permission to listen.")
            }
            resumeTick++
        }

    private val contactPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            result.data?.data?.let { addTrustedContact(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(applicationContext)
        feedback = Feedback.get(applicationContext)
        executor = CommandExecutor(applicationContext, feedback, settings)
        models = ModelStore(applicationContext)
        wakeModels = WakeModelStore(applicationContext)
        owner = OwnerLock(applicationContext)
        memory = MemoryStore.get(applicationContext)
        passkeySet = owner.isSet()
        lifecycleScope.launch {
            settings.voiceName.combine(settings.hindiVoiceName) { en, hi -> en to hi }
                .collect { (en, hi) -> feedback.useVoices(en, hi) }
        }
        // The payment apps list follows the owner's changes.
        lifecycleScope.launch {
            settings.paymentAdded.combine(settings.paymentRemoved) { _, _ -> Unit }.collect { refreshPaymentApps() }
        }
        // If the switch was left on, make sure the service is running.
        lifecycleScope.launch {
            if (settings.isOn(FeatureFlag.MASTER) && hasPermission(Manifest.permission.RECORD_AUDIO)) startAssistant()
        }

        setContent {
            VyomTheme {
                val flags by settings.flags.collectAsStateWithLifecycle(initialValue = emptyMap())
                val englishVoice by settings.voiceName.collectAsStateWithLifecycle(initialValue = null)
                val hindiVoice by settings.hindiVoiceName.collectAsStateWithLifecycle(initialValue = null)
                val wakePhrases by settings.wakePhrases.collectAsStateWithLifecycle(initialValue = WakeMatcher.DEFAULT_WAKE)
                val sosPhrases by settings.sosPhrases.collectAsStateWithLifecycle(initialValue = WakeMatcher.DEFAULT_SOS)
                val sosContacts by settings.sosContacts.collectAsStateWithLifecycle(initialValue = emptyList())
                val memories by memory.facts.collectAsStateWithLifecycle()
                val state by VoiceStatus.state.collectAsStateWithLifecycle()
                val heard by VoiceStatus.heard.collectAsStateWithLifecycle()
                val reply by VoiceStatus.reply.collectAsStateWithLifecycle()
                val step by VoiceStatus.step.collectAsStateWithLifecycle()
                var voices by remember { mutableStateOf(emptyList<VoiceChoice>()) }
                var brain by remember { mutableStateOf<ModelState>(ModelState.Missing) }
                var wake by remember { mutableStateOf<WakeModelState>(WakeModelState.Missing) }

                // Text-to-speech starts up in the background; wait for its voice list.
                LaunchedEffect(Unit) {
                    repeat(20) {
                        val found = feedback.offlineVoices()
                        if (found.isNotEmpty()) {
                            voices = found.mapIndexed { i, v ->
                                val hindi = v.locale.language == "hi"
                                VoiceChoice(v.name, "${if (hindi) "Hindi" else "English"} voice ${i + 1} · ${v.locale.displayCountry}", hindi)
                            }
                            return@LaunchedEffect
                        }
                        delay(500)
                    }
                }
                // Download progress of the brain and the wake word listener.
                LaunchedEffect(Unit) {
                    while (true) {
                        brain = models.state()
                        val before = wake
                        wake = wakeModels.state()
                        if (wake == WakeModelState.Ready && before != WakeModelState.Ready) AssistantService.instance?.refreshWake()
                        val busy = brain is ModelState.Downloading || wake is WakeModelState.Downloading
                        val settled = brain == ModelState.Ready && wake == WakeModelState.Ready
                        delay(if (busy) 1000 else if (settled) 10_000 else 3000)
                    }
                }

                val tick = resumeTick
                val usageAccess = remember(tick) { PaymentGuard.hasUsageAccess(this@MainActivity) }
                val autoResume = remember(tick) { PaymentGuard.canAutoResume(this@MainActivity) }
                val hasReport = remember(tick) { CrashLog.read(this@MainActivity).isNotBlank() }
                val brainReady = brain == ModelState.Ready
                val wakeReady = wake == WakeModelState.Ready
                val setup = remember(tick, flags, brainReady, wakeReady, voices.size, sosContacts.size, passkeySet) {
                    setupItems(flags, brainReady, wakeReady, sosContacts.isNotEmpty())
                }
                AppRoot(
                    ui = UiState(
                        flags = flags,
                        state = state,
                        heard = heard,
                        reply = reply,
                        step = step,
                        setup = setup,
                        brain = brain,
                        brainName = ModelStore.MODEL.name,
                        brainSizeGb = ModelStore.MODEL.sizeGb,
                        voices = voices,
                        englishVoice = englishVoice,
                        hindiVoice = hindiVoice,
                        wakeModel = wake,
                        wakePhrases = wakePhrases,
                        sosPhrases = sosPhrases,
                        sosContacts = sosContacts,
                        memories = memories,
                        passkeySet = passkeySet,
                        unlocked = unlocked,
                        paymentApps = paymentApps,
                        otherApps = otherApps,
                        usageAccess = usageAccess,
                        autoResumeGranted = autoResume,
                        hasProblemReport = hasReport,
                    ),
                    actions = this,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        // Opening Vyom means the payment app was left: bring phone control back.
        if (PaymentGuard.paused.value != null && PhoneControlService.instance == null) PaymentGuard.resume(this)
        lifecycleScope.launch { refreshPaymentApps() }
    }

    private suspend fun refreshPaymentApps() {
        val apps = PaymentGuard.sensitiveApps(applicationContext)
        paymentApps = PaymentGuard.installed(applicationContext, apps).map { (pkg, label) -> AppChoice(pkg, label) }
    }

    override fun onStop() {
        // Owner changes need the passkey again after leaving the app.
        unlocked = false
        super.onStop()
    }

    private fun setupItems(
        flags: Map<FeatureFlag, Boolean>,
        brainReady: Boolean,
        wakeReady: Boolean,
        hasTrustedPeople: Boolean,
    ): List<SetupItem> = buildList {
        add(
            SetupItem(
                "Microphone, contacts and camera",
                "To hear you, find people to call or message, and read text with the camera",
                BASIC_PERMISSIONS.all { hasPermission(it) },
            ) { askPermissions() },
        )
        add(
            SetupItem(
                "Phone control",
                "Settings › Accessibility › Vyom. If it is greyed out: App info › ⋮ › Allow restricted settings",
                PhoneControlService.instance != null,
            ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )
        add(
            SetupItem(
                "Keep Vyom running",
                "Lets her hear you with the screen off. On iQOO also allow Vyom in Battery › Background power consumption",
                getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            ) { askBatteryExemption() },
        )
        if (flags[FeatureFlag.WAKE_WORD] != false) {
            add(SetupItem("Wake word \"Hey Vyom\"", "Download the small offline listener (42 MB)", wakeReady, tab = TAB_BRAIN))
        }
        add(SetupItem("Offline brain", "Answers questions and describes photos (about ${ModelStore.MODEL.sizeGb} GB)", brainReady, tab = TAB_BRAIN))
        add(
            SetupItem(
                "Hindi voice",
                "So she can speak Hindi. Install \"Hindi (India)\" in text-to-speech settings",
                feedback.hasHindiVoice(),
            ) { open(Intent("com.android.settings.TTS_SETTINGS")) },
        )
        add(SetupItem("Notification access", "To read your notifications aloud", NotificationReader.isEnabled(this@MainActivity)) {
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        add(
            SetupItem(
                "All files access",
                "To find and send files like xyz.pdf",
                Environment.isExternalStorageManager(),
            ) { open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) },
        )
        add(SetupItem("Owner passkey", "Protects your wake words and SOS settings", passkeySet, tab = TAB_SAFETY))
        if (flags[FeatureFlag.SOS] != false) {
            add(
                SetupItem("SOS permissions", "To text your location in an emergency", SOS_PERMISSIONS.all { hasPermission(it) }) {
                    permissionLauncher.launch(SOS_PERMISSIONS.toTypedArray())
                },
            )
            add(SetupItem("Trusted people for SOS", "Who should get your emergency message", hasTrustedPeople, tab = TAB_SAFETY))
        }
    }

    // ---------------------------------------------------------------- UiActions

    override fun toggle(flag: FeatureFlag, on: Boolean) {
        if (flag.comingSoon) return
        lifecycleScope.launch {
            settings.set(flag, on)
            if (flag == FeatureFlag.MASTER) {
                if (on) askPermissions() else stopService(Intent(this@MainActivity, AssistantService::class.java))
            }
        }
    }

    override fun talk() {
        val service = AssistantService.instance
        if (service != null) service.listenNow() else feedback.say("Turn Vyom on first.")
    }

    override fun run(command: String) {
        if (command.isBlank()) return
        VoiceStatus.heard.value = command
        lifecycleScope.launch { executor.handle(command) }
    }

    override fun downloadBrain(mobileDataOk: Boolean) = models.download(mobileDataOk)

    override fun cancelBrain() = models.cancel()

    override fun deleteBrain() = models.delete()

    override fun previewVoice(name: String) = feedback.preview(name)

    override fun useVoice(choice: VoiceChoice) {
        lifecycleScope.launch {
            if (choice.isHindi) settings.setHindiVoiceName(choice.name) else settings.setVoiceName(choice.name)
        }
    }

    override fun downloadWakeModel() = wakeModels.download()

    override fun createPasskey(passkey: String, again: String): String? = when {
        passkey.length < OwnerLock.MIN_LENGTH -> "Use at least ${OwnerLock.MIN_LENGTH} characters."
        passkey != again -> "The two passkeys don't match."
        !owner.create(passkey) -> "A passkey already exists."
        else -> {
            passkeySet = true
            unlocked = true
            null
        }
    }

    override fun unlock(passkey: String): String? =
        if (owner.verify(passkey)) {
            unlocked = true
            null
        } else {
            "Wrong passkey."
        }

    override fun lock() {
        unlocked = false
    }

    override fun addWakePhrase(phrase: String): String? {
        if (!unlocked) return "Unlock with your passkey first."
        val clean = phrase.trim().lowercase()
        if (!WakeMatcher.isUsable(clean)) return "Too short. Use two words, like \"suno Vyom\"."
        lifecycleScope.launch {
            val current = settings.wakePhrases.first()
            if (current.size < MAX_PHRASES && current.none { same(it, clean) }) settings.setWakePhrases(current + clean)
        }
        return null
    }

    override fun removeWakePhrase(phrase: String) {
        if (!unlocked) return
        lifecycleScope.launch { settings.setWakePhrases(settings.wakePhrases.first() - phrase) }
    }

    override fun addSosPhrase(phrase: String): String? {
        if (!unlocked) return "Unlock with your passkey first."
        val clean = phrase.trim().lowercase()
        if (!WakeMatcher.isUsable(clean)) return "Too short. Use two or three words."
        lifecycleScope.launch {
            if (settings.wakePhrases.first().any { same(it, clean) }) return@launch
            val current = settings.sosPhrases.first()
            if (current.size < MAX_PHRASES && current.none { same(it, clean) }) settings.setSosPhrases(current + clean)
        }
        return null
    }

    override fun removeSosPhrase(phrase: String) {
        if (!unlocked) return
        lifecycleScope.launch { settings.setSosPhrases(settings.sosPhrases.first() - phrase) }
    }

    override fun pickSosContact() {
        if (!unlocked) return
        try {
            contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        } catch (e: Exception) {
            feedback.say("I couldn't open your contacts.")
        }
    }

    override fun removeSosContact(contact: TrustedContact) {
        if (!unlocked) return
        lifecycleScope.launch { settings.setSosContacts(settings.sosContacts.first() - contact) }
    }

    override fun forgetMemory(fact: String) = memory.remove(fact)

    override fun forgetAllMemories() = memory.clear()

    override fun addPaymentApp(pkg: String) {
        lifecycleScope.launch { settings.addPaymentApp(pkg) }
    }

    override fun removePaymentApp(pkg: String) {
        lifecycleScope.launch { settings.removePaymentApp(pkg) }
    }

    override fun loadOtherApps() {
        lifecycleScope.launch {
            val listed = paymentApps.map { it.pkg }.toSet()
            otherApps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .map { AppChoice(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
                    .filter { it.pkg != packageName && it.pkg !in listed }
                    .distinctBy { it.pkg }
                    .sortedBy { it.label.lowercase() }
            }
        }
    }

    override fun openUsageAccess() = open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    override fun copyAdbCommand() {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("adb command", PaymentGuard.ADB_COMMAND))
        Toast.makeText(this, "Command copied", Toast.LENGTH_SHORT).show()
    }

    override fun openVyomShortcut() {
        if (!PaymentGuard.openControlSettings(this)) open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    override fun shareProblemReport() {
        try {
            startActivity(CrashLog.shareIntent(this))
        } catch (e: Exception) {
            Toast.makeText(this, "No app to share with", Toast.LENGTH_SHORT).show()
        }
    }

    override fun clearProblemReport() {
        CrashLog.clear(this)
        resumeTick++
    }

    // ---------------------------------------------------------------- helpers

    @SuppressLint("Range")
    private fun addTrustedContact(uri: Uri) {
        val picked = try {
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) TrustedContact(c.getString(0).orEmpty(), c.getString(1).orEmpty().filter { it.isDigit() || it == '+' }) else null
            }
        } catch (e: Exception) {
            null
        } ?: return
        if (picked.number.isBlank()) return
        lifecycleScope.launch {
            val current = settings.sosContacts.first()
            if (current.size < MAX_CONTACTS && current.none { it.number == picked.number }) settings.setSosContacts(current + picked)
        }
    }

    private fun same(a: String, b: String) = CommandRouter.normalize(a) == CommandRouter.normalize(b)

    private fun askPermissions() {
        val missing = BASIC_PERMISSIONS.filterNot { hasPermission(it) }
        if (missing.isEmpty()) startAssistant() else permissionLauncher.launch(missing.toTypedArray())
    }

    @SuppressLint("BatteryLife")
    private fun askBatteryExemption() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun startAssistant() {
        lifecycleScope.launch {
            if (settings.isOn(FeatureFlag.MASTER)) {
                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, AssistantService::class.java))
            }
        }
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_PHRASES = 8
        const val MAX_CONTACTS = 5

        val BASIC_PERMISSIONS = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val SOS_PERMISSIONS = listOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}
