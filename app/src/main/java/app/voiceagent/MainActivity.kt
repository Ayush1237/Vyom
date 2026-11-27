package app.voiceagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.voiceagent.action.CommandExecutor
import app.voiceagent.brain.ModelState
import app.voiceagent.brain.ModelStore
import app.voiceagent.core.FeatureFlag
import app.voiceagent.output.Feedback
import app.voiceagent.service.AssistantService
import app.voiceagent.service.NotificationReader
import app.voiceagent.service.PhoneControlService
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceStatus
import app.voiceagent.ui.AppRoot
import app.voiceagent.ui.SetupItem
import app.voiceagent.ui.UiActions
import app.voiceagent.ui.UiState
import app.voiceagent.ui.VoiceChoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), UiActions {
    private lateinit var settings: SettingsRepository
    private lateinit var feedback: Feedback
    private lateinit var executor: CommandExecutor
    private lateinit var models: ModelStore

    /** Bumped on resume so the setup checklist re-checks permissions. */
    private var resumeTick by mutableIntStateOf(0)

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(applicationContext)
        feedback = Feedback.get(applicationContext)
        executor = CommandExecutor(applicationContext, feedback, settings)
        models = ModelStore(applicationContext)
        lifecycleScope.launch {
            settings.voiceName.combine(settings.hindiVoiceName) { en, hi -> en to hi }
                .collect { (en, hi) -> feedback.useVoices(en, hi) }
        }
        // If the switch was left on, make sure the service is running.
        lifecycleScope.launch {
            if (settings.isOn(FeatureFlag.MASTER) && hasPermission(Manifest.permission.RECORD_AUDIO)) startAssistant()
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF9DB2FF), secondary = Color(0xFFC6A8FF))) {
                val flags by settings.flags.collectAsStateWithLifecycle(initialValue = emptyMap())
                val englishVoice by settings.voiceName.collectAsStateWithLifecycle(initialValue = null)
                val hindiVoice by settings.hindiVoiceName.collectAsStateWithLifecycle(initialValue = null)
                val state by VoiceStatus.state.collectAsStateWithLifecycle()
                val heard by VoiceStatus.heard.collectAsStateWithLifecycle()
                val reply by VoiceStatus.reply.collectAsStateWithLifecycle()
                val step by VoiceStatus.step.collectAsStateWithLifecycle()
                var voices by remember { mutableStateOf(emptyList<VoiceChoice>()) }
                var brain by remember { mutableStateOf<ModelState>(ModelState.Missing) }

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
                // Brain download progress.
                LaunchedEffect(Unit) {
                    while (true) {
                        brain = models.state()
                        delay(if (brain is ModelState.Downloading) 1000 else 3000)
                    }
                }

                val tick = resumeTick
                val brainReady = brain == ModelState.Ready
                val setup = remember(tick, flags, brainReady, voices.size) { setupItems(brainReady) }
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
                    ),
                    actions = this,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    private fun setupItems(brainReady: Boolean): List<SetupItem> = listOf(
        SetupItem(
            "Microphone and contacts",
            "To hear you and find people to call or message",
            hasPermission(Manifest.permission.RECORD_AUDIO) && hasPermission(Manifest.permission.READ_CONTACTS),
        ) { askPermissions() },
        SetupItem(
            "Phone control",
            "Settings › Accessibility › Assistant. If it is greyed out: App info › ⋮ › Allow restricted settings",
            PhoneControlService.instance != null,
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        SetupItem(
            "Notification access",
            "To read your notifications aloud",
            NotificationReader.isEnabled(this),
        ) { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        SetupItem(
            "All files access",
            "To find and send files like xyz.pdf",
            Environment.isExternalStorageManager(),
        ) { open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) },
        SetupItem(
            "Hindi voice",
            "So she can speak Hindi. Install \"Hindi (India)\" in text-to-speech settings",
            feedback.hasHindiVoice(),
        ) { open(Intent("com.android.settings.TTS_SETTINGS")) },
        SetupItem(
            "Offline brain",
            "Download it in the Brain tab (about ${ModelStore.MODEL.sizeGb} GB)",
            brainReady,
            goToBrain = true,
        ),
    )

    // ---------------------------------------------------------------- UiActions

    override fun toggle(flag: FeatureFlag, on: Boolean) {
        lifecycleScope.launch {
            settings.set(flag, on)
            if (flag == FeatureFlag.MASTER) {
                if (on) askPermissions() else stopService(Intent(this@MainActivity, AssistantService::class.java))
            }
        }
    }

    override fun talk() {
        val service = AssistantService.instance
        if (service != null) service.listenNow() else feedback.say("Turn the Assistant switch on first.")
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

    // ---------------------------------------------------------------- helpers

    private fun askPermissions() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filterNot { hasPermission(it) }
        if (missing.isEmpty()) startAssistant() else permissionLauncher.launch(missing.toTypedArray())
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
}
