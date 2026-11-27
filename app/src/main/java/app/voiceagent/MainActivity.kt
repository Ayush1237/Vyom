package app.voiceagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.voiceagent.action.CommandExecutor
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.FeatureFlag
import app.voiceagent.output.Feedback
import app.voiceagent.service.AssistantService
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceStatus
import app.voiceagent.ui.HomeScreen
import app.voiceagent.ui.VoiceChoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var settings: SettingsRepository
    private lateinit var feedback: Feedback
    private lateinit var executor: CommandExecutor
    private val router = CommandRouter()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.RECORD_AUDIO] == true) {
                startAssistant()
            } else {
                lifecycleScope.launch { settings.set(FeatureFlag.MASTER, false) }
                feedback.say("I need the microphone permission to listen.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(applicationContext)
        feedback = Feedback.get(applicationContext)
        executor = CommandExecutor(applicationContext, feedback, settings)
        lifecycleScope.launch { settings.voiceName.collect { feedback.useVoice(it) } }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val flags by settings.flags.collectAsStateWithLifecycle(initialValue = emptyMap())
                val selectedVoice by settings.voiceName.collectAsStateWithLifecycle(initialValue = null)
                val state by VoiceStatus.state.collectAsStateWithLifecycle()
                val heard by VoiceStatus.heard.collectAsStateWithLifecycle()
                val reply by VoiceStatus.reply.collectAsStateWithLifecycle()
                var voices by remember { mutableStateOf(emptyList<VoiceChoice>()) }

                // Text-to-speech starts up in the background; wait for its voice list.
                LaunchedEffect(Unit) {
                    repeat(20) {
                        val found = feedback.offlineVoices()
                        if (found.isNotEmpty()) {
                            voices = found.mapIndexed { i, v -> VoiceChoice(v.name, "Voice ${i + 1} · ${v.locale.displayName}") }
                            return@LaunchedEffect
                        }
                        delay(500)
                    }
                }

                HomeScreen(
                    flags = flags,
                    state = state,
                    heard = heard,
                    lastReply = reply,
                    voices = voices,
                    selectedVoice = selectedVoice,
                    onToggle = { flag, on -> onToggle(flag, on) },
                    onTalk = { talk() },
                    onRunCommand = { text -> lifecycleScope.launch { executor.execute(router.route(text)) } },
                    onPreviewVoice = { name -> feedback.preview(name) },
                    onUseVoice = { name ->
                        lifecycleScope.launch { settings.setVoiceName(name) }
                        feedback.useVoice(name)
                    },
                    onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                )
            }
        }
    }

    private fun talk() {
        val service = AssistantService.instance
        if (service != null) service.listenNow() else feedback.say("Turn the Assistant switch on first.")
    }

    private fun onToggle(flag: FeatureFlag, on: Boolean) {
        lifecycleScope.launch { settings.set(flag, on) }
        if (flag == FeatureFlag.MASTER) {
            if (on) ensurePermissionsThenStart() else stopService(Intent(this, AssistantService::class.java))
        }
    }

    private fun ensurePermissionsThenStart() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startAssistant() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startAssistant() {
        ContextCompat.startForegroundService(this, Intent(this, AssistantService::class.java))
    }
}
