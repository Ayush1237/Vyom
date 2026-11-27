package app.voiceagent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.voiceagent.brain.ModelState
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.FeatureGroup
import app.voiceagent.status.VoiceState

/** One row of the setup checklist. [goToBrain] rows open the Brain tab instead of running [fix]. */
data class SetupItem(
    val title: String,
    val why: String,
    val done: Boolean,
    val goToBrain: Boolean = false,
    val fix: () -> Unit = {},
)

data class VoiceChoice(val name: String, val label: String, val isHindi: Boolean)

/** Everything the screens show. */
data class UiState(
    val flags: Map<FeatureFlag, Boolean>,
    val state: VoiceState,
    val heard: String,
    val reply: String,
    val step: String,
    val setup: List<SetupItem>,
    val brain: ModelState,
    val brainName: String,
    val brainSizeGb: String,
    val voices: List<VoiceChoice>,
    val englishVoice: String?,
    val hindiVoice: String?,
)

/** What the screens can ask for. */
interface UiActions {
    fun toggle(flag: FeatureFlag, on: Boolean)
    fun talk()
    fun run(command: String)
    fun downloadBrain(mobileDataOk: Boolean)
    fun cancelBrain()
    fun deleteBrain()
    fun previewVoice(name: String)
    fun useVoice(choice: VoiceChoice)
}

@Composable
fun AppRoot(ui: UiState, actions: UiActions) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                TABS.forEachIndexed { index, (emoji, label) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Text(emoji, modifier = Modifier.clearAndSetSemantics { }) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            when (tab) {
                0 -> HomeTab(ui, actions, openBrainTab = { tab = 1 })
                1 -> BrainTab(ui, actions)
                else -> SettingsTab(ui, actions)
            }
        }
    }
}

private val TABS = listOf("🏠" to "Home", "🧠" to "Brain & voice", "⚙️" to "Settings")

// ------------------------------------------------------------------ Home

@Composable
private fun HomeTab(ui: UiState, actions: UiActions, openBrainTab: () -> Unit) {
    var command by rememberSaveable { mutableStateOf("") }
    val on = ui.flags[FeatureFlag.MASTER] == true
    val pending = ui.setup.filterNot { it.done }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .heightIn(min = 56.dp)
                    .toggleable(value = on, role = Role.Switch, onValueChange = { actions.toggle(FeatureFlag.MASTER, it) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Assistant", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text(
                        if (on) "On · hold volume-down or tap the orb" else "Off · switch on to start",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = on, onCheckedChange = null)
            }
        }

        item {
            Orb(
                state = ui.state,
                animated = ui.flags[FeatureFlag.ANIMATION] != false,
                onTap = { if (on) actions.talk() else actions.toggle(FeatureFlag.MASTER, true) },
            )
        }

        item {
            Text(
                statusLine(ui.state),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (ui.step.isNotBlank()) {
            item {
                Text(
                    ui.step,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        if (ui.heard.isNotBlank() || ui.reply.isNotBlank()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ui.heard.isNotBlank()) Text("You: ${ui.heard}", style = MaterialTheme.typography.bodyLarge)
                        if (ui.reply.isNotBlank()) {
                            Text(
                                "Her: ${ui.reply}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Type instead of speaking") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        if (command.isNotBlank()) {
                            actions.run(command)
                            command = ""
                        }
                    }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.padding(4.dp))
                Button(
                    onClick = {
                        actions.run(command)
                        command = ""
                    },
                    enabled = command.isNotBlank(),
                    modifier = Modifier.heightIn(min = 56.dp),
                ) { Text("Run") }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EXAMPLES) { example ->
                    AssistChip(onClick = { actions.run(example) }, label = { Text(example) })
                }
            }
        }

        if (pending.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Finish setup (${pending.size} left)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        pending.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyLarge)
                                    Text(item.why, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { if (item.goToBrain) openBrainTab() else item.fix() }) {
                                    Text(if (item.goToBrain) "Open" else "Turn on")
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun statusLine(state: VoiceState): String = when (state) {
    VoiceState.OFF -> "Switch me on to begin"
    VoiceState.IDLE -> "Tap the orb and speak"
    VoiceState.LISTENING -> "Listening…"
    VoiceState.THINKING -> "Thinking…"
    VoiceState.WORKING -> "Working on it…"
    VoiceState.SPEAKING -> "Speaking · tap to interrupt"
}

private val EXAMPLES = listOf(
    "Torch on", "Battery kitni hai", "YouTube kholo", "Bharat ki rajdhani kya hai?", "Numbers dikhao",
    "Notifications padho", "5 minute ka timer lagao",
)

// ------------------------------------------------------------------ Brain & voice

@Composable
private fun BrainTab(ui: UiState, actions: UiActions) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the offline brain?") },
            text = { Text("She won't be able to answer questions until you download it again (about ${ui.brainSizeGb} GB).") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.deleteBrain()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
        )
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle("Offline brain") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${ui.brainName} · about ${ui.brainSizeGb} GB", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Answers questions and plans long tasks, fully on your phone. Nothing you ask leaves the phone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    when (val brain = ui.brain) {
                        ModelState.Ready -> {
                            Text("Ready ✓", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete brain (free ${ui.brainSizeGb} GB)") }
                        }
                        is ModelState.Downloading -> {
                            Text(
                                if (brain.waitingForWifi) "Waiting for Wi-Fi… ${brain.percent}%" else "Downloading… ${brain.percent}%",
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            LinearProgressIndicator(progress = { brain.percent / 100f }, modifier = Modifier.fillMaxWidth())
                            OutlinedButton(onClick = actions::cancelBrain) { Text("Cancel download") }
                        }
                        else -> {
                            if (brain is ModelState.Failed) Text(brain.reason, color = MaterialTheme.colorScheme.error)
                            Button(onClick = { actions.downloadBrain(false) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Download on Wi-Fi")
                            }
                            OutlinedButton(onClick = { actions.downloadBrain(true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Download now (uses mobile data)")
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Her voice") }
        item {
            Text(
                if (ui.voices.isEmpty()) {
                    "Loading voices… If none appear, install offline voices in the phone's text-to-speech settings."
                } else {
                    "Play a few and choose the female voice you like, one for English and one for Hindi."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(ui.voices) { voice ->
            val selected = voice.name == (if (voice.isHindi) ui.hindiVoice else ui.englishVoice)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    voice.label + if (selected) " ✓" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { actions.previewVoice(voice.name) }) { Text("Play") }
                TextButton(onClick = { actions.useVoice(voice) }, enabled = !selected) { Text(if (selected) "Chosen" else "Use") }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ------------------------------------------------------------------ Settings

@Composable
private fun SettingsTab(ui: UiState, actions: UiActions) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Text(
                "Every feature can also be switched by voice, e.g. \"mood sensing off\" or \"bina bole kaam karo\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        FeatureGroup.entries.forEach { group ->
            item { SectionTitle(group.label) }
            items(FeatureFlag.entries.filter { it.group == group && it != FeatureFlag.MASTER }) { flag ->
                FeatureRow(flag, ui.flags[flag] ?: flag.defaultOn) { actions.toggle(flag, it) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .padding(top = 16.dp)
            .semantics { heading() },
    )
}

@Composable
private fun FeatureRow(flag: FeatureFlag, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(flag.title, style = MaterialTheme.typography.bodyLarge)
            if (flag.needsApproval) {
                Text(
                    "Coming soon · waiting for your approval",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = on, onCheckedChange = null)
    }
}
