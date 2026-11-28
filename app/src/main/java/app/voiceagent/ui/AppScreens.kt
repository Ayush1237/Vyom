package app.voiceagent.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.voiceagent.R
import app.voiceagent.brain.ModelState
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.FeatureGroup
import app.voiceagent.safety.PaymentGuard
import app.voiceagent.settings.TrustedContact
import app.voiceagent.status.VoiceState
import app.voiceagent.wake.WakeModelState

/** One row of the setup checklist. Rows with a [tab] open that tab instead of running [fix]. */
data class SetupItem(
    val title: String,
    val why: String,
    val done: Boolean,
    val tab: Int? = null,
    val fix: () -> Unit = {},
)

data class VoiceChoice(val name: String, val label: String, val isHindi: Boolean)

/** An installed app, for the payment apps list. */
data class AppChoice(val pkg: String, val label: String)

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
    val wakeModel: WakeModelState,
    val wakePhrases: List<String>,
    val sosPhrases: List<String>,
    val sosContacts: List<TrustedContact>,
    val memories: List<String>,
    val passkeySet: Boolean,
    val unlocked: Boolean,
    /** Payment and bank apps Vyom steps aside for (installed ones). */
    val paymentApps: List<AppChoice>,
    /** Other installed apps the owner could add to that list (loaded when asked). */
    val otherApps: List<AppChoice>,
    val usageAccess: Boolean,
    val autoResumeGranted: Boolean,
    val hasProblemReport: Boolean,
)

/** What the screens can ask for. Methods returning String? return an error message, or null when it worked. */
interface UiActions {
    fun toggle(flag: FeatureFlag, on: Boolean)
    fun talk()
    fun run(command: String)
    fun downloadBrain(mobileDataOk: Boolean)
    fun cancelBrain()
    fun deleteBrain()
    fun previewVoice(name: String)
    fun useVoice(choice: VoiceChoice)
    fun downloadWakeModel()
    fun createPasskey(passkey: String, again: String): String?
    fun unlock(passkey: String): String?
    fun lock()
    fun addWakePhrase(phrase: String): String?
    fun removeWakePhrase(phrase: String)
    fun addSosPhrase(phrase: String): String?
    fun removeSosPhrase(phrase: String)
    fun pickSosContact()
    fun removeSosContact(contact: TrustedContact)
    fun forgetMemory(fact: String)
    fun forgetAllMemories()
    fun addPaymentApp(pkg: String)
    fun removePaymentApp(pkg: String)
    fun loadOtherApps()
    fun openUsageAccess()
    fun copyAdbCommand()
    fun openVyomShortcut()
    fun shareProblemReport()
    fun clearProblemReport()
}

private data class Tab(val emoji: String, val label: String)

private val TABS = listOf(Tab("🏠", "Home"), Tab("🧠", "Brain & voice"), Tab("🛡️", "Safety"), Tab("⚙️", "Settings"))

const val TAB_BRAIN = 1
const val TAB_SAFETY = 2

@Composable
fun AppRoot(ui: UiState, actions: UiActions) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Box(
        Modifier
            .fillMaxSize()
            .background(VyomColors.Background),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                NavigationBar(containerColor = VyomColors.Deep.copy(alpha = 0.96f)) {
                    TABS.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Text(item.emoji, modifier = Modifier.clearAndSetSemantics { }) },
                            label = { Text(item.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = VyomColors.Violet.copy(alpha = 0.35f),
                                selectedTextColor = VyomColors.Text,
                                unselectedTextColor = VyomColors.Muted,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
                label = "tabs",
                modifier = Modifier.padding(padding),
            ) { current ->
                when (current) {
                    0 -> HomeTab(ui, actions, openTab = { tab = it })
                    1 -> BrainTab(ui, actions)
                    2 -> SafetyTab(ui, actions)
                    else -> SettingsTab(ui, actions)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ shared pieces

@Composable
private fun Screen(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)) }
        content()
        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun Logo(size: Int) {
    Image(
        painter = painterResource(R.drawable.vyom_logo),
        contentDescription = null,
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.24f).dp)),
    )
}

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Logo(40)
        Spacer(Modifier.size(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VyomColors.Muted)
        }
    }
}

/** A rounded glassy card with a faint violet edge. */
@Composable
private fun VCard(modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (highlight) {
                    Brush.linearGradient(listOf(Color(0xFF3B1C7A), Color(0xFF1E1440)))
                } else {
                    Brush.linearGradient(listOf(VyomColors.CardHigh.copy(alpha = 0.92f), VyomColors.Card.copy(alpha = 0.92f)))
                },
            )
            .border(1.dp, VyomColors.Violet.copy(alpha = if (highlight) 0.55f else 0.22f), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String, emoji: String? = null) {
    Text(
        if (emoji != null) "$emoji  $text" else text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics {
            heading()
            contentDescription = text
        },
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = VyomColors.Muted)
}

/** The main gradient button. */
@Composable
private fun GlowButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = VyomColors.Card),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(if (enabled) VyomColors.Accent else Brush.linearGradient(listOf(VyomColors.Card, VyomColors.Card))),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = if (enabled) Color.White else VyomColors.Muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun vSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = VyomColors.Violet,
    uncheckedThumbColor = VyomColors.Muted,
    uncheckedTrackColor = VyomColors.Card,
    uncheckedBorderColor = VyomColors.Violet.copy(alpha = 0.4f),
)

// ------------------------------------------------------------------ Home

@Composable
private fun HomeTab(ui: UiState, actions: UiActions, openTab: (Int) -> Unit) {
    var command by rememberSaveable { mutableStateOf("") }
    val on = ui.flags[FeatureFlag.MASTER] == true
    val pending = ui.setup.filterNot { it.done }
    val wakeReady = ui.wakeModel == WakeModelState.Ready && ui.flags[FeatureFlag.WAKE_WORD] != false
    val wakeName = ui.wakePhrases.firstOrNull()?.let { phrase -> phrase.split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } } } ?: "Hey Vyom"

    Screen {
        item {
            VCard(highlight = true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .toggleable(value = on, role = Role.Switch, onValueChange = { actions.toggle(FeatureFlag.MASTER, it) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Logo(56)
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Vyom", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        Text(
                            when {
                                !on -> "Off · switch on to start"
                                wakeReady -> "Say \"$wakeName\" from anywhere in the room"
                                else -> "Tap the orb or hold volume-down"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = VyomColors.Lavender,
                        )
                    }
                    Switch(checked = on, onCheckedChange = null, colors = vSwitchColors())
                }
            }
        }

        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Orb(
                    state = ui.state,
                    animated = ui.flags[FeatureFlag.ANIMATION] != false,
                    onTap = { if (on) actions.talk() else actions.toggle(FeatureFlag.MASTER, true) },
                )
            }
        }

        item {
            Text(
                statusLine(ui.state, wakeReady, wakeName),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = VyomColors.Text,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (ui.step.isNotBlank()) {
            item {
                Text(
                    ui.step,
                    style = MaterialTheme.typography.bodyLarge,
                    color = VyomColors.Pink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (ui.heard.isNotBlank() || ui.reply.isNotBlank()) {
            item {
                VCard {
                    if (ui.heard.isNotBlank()) {
                        Text("You", style = MaterialTheme.typography.labelLarge, color = VyomColors.Muted)
                        Text(ui.heard, style = MaterialTheme.typography.bodyLarge)
                    }
                    if (ui.reply.isNotBlank()) {
                        Text("Vyom", style = MaterialTheme.typography.labelLarge, color = VyomColors.Lavender)
                        Text(
                            ui.reply,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                QuickAction("📖", "Read text", Modifier.weight(1f)) { actions.run("ye padho") }
                QuickAction("👀", "Around me", Modifier.weight(1f)) { actions.run("mere saamne kya hai") }
                QuickAction("🌙", "Curtain", Modifier.weight(1f)) { actions.run("parda lagao") }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Type instead of speaking") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        if (command.isNotBlank()) {
                            actions.run(command)
                            command = ""
                        }
                    }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                GlowButton("Run", enabled = command.isNotBlank(), modifier = Modifier.size(width = 84.dp, height = 56.dp)) {
                    actions.run(command)
                    command = ""
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EXAMPLES) { example -> Pill(example) { actions.run(example) } }
            }
        }

        if (pending.isNotEmpty()) {
            item {
                val total = ui.setup.size
                VCard {
                    CardTitle("Finish setup · ${total - pending.size} of $total done", "✨")
                    LinearProgressIndicator(
                        progress = { (total - pending.size).toFloat() / total },
                        color = VyomColors.Violet,
                        trackColor = VyomColors.Deep,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                    )
                    pending.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(item.why, style = MaterialTheme.typography.bodySmall, color = VyomColors.Muted)
                            }
                            TextButton(onClick = { item.tab?.let(openTab) ?: item.fix() }) {
                                Text(if (item.tab != null) "Open" else "Fix", color = VyomColors.Lavender)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAction(emoji: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(VyomColors.Card.copy(alpha = 0.9f))
            .border(1.dp, VyomColors.Violet.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(emoji, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics { })
        Text(label, style = MaterialTheme.typography.labelLarge, color = VyomColors.Text)
    }
}

@Composable
private fun Pill(text: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(VyomColors.Violet.copy(alpha = 0.18f))
            .border(1.dp, VyomColors.Violet.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = VyomColors.Text)
        if (onRemove != null) {
            Spacer(Modifier.size(6.dp))
            Text(
                "✕",
                color = VyomColors.Muted,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "Remove $text" }
                    .padding(6.dp),
            )
        }
    }
}

private fun statusLine(state: VoiceState, wakeReady: Boolean, wakeName: String): String = when (state) {
    VoiceState.OFF -> "Switch me on to begin"
    VoiceState.IDLE -> if (wakeReady) "Listening for \"$wakeName\" · or tap the orb" else "Tap the orb and speak"
    VoiceState.LISTENING -> "Listening…"
    VoiceState.THINKING -> "Thinking…"
    VoiceState.WORKING -> "Working on it…"
    VoiceState.SPEAKING -> "Speaking · tap to interrupt"
}

private val EXAMPLES = listOf(
    "Torch on", "Battery kitni hai", "YouTube kholo", "Notifications padho", "5 minute ka timer lagao",
    "Numbers dikhao", "Kya yaad hai", "Bharat ki rajdhani kya hai?",
)

// ------------------------------------------------------------------ Brain & voice

@Composable
private fun BrainTab(ui: UiState, actions: UiActions) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the offline brain?") },
            text = { Text("Vyom won't be able to answer questions or describe photos until you download it again (about ${ui.brainSizeGb} GB).") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.deleteBrain()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
            containerColor = VyomColors.CardHigh,
        )
    }
    Screen {
        item { PageTitle("Brain & voice", "Everything runs on your phone") }
        item {
            VCard {
                CardTitle("Offline brain", "🧠")
                Text("${ui.brainName} · about ${ui.brainSizeGb} GB", style = MaterialTheme.typography.bodyLarge, color = VyomColors.Lavender)
                Hint("Answers questions, plans long tasks and describes what the camera sees. Nothing you ask leaves the phone.")
                when (val brain = ui.brain) {
                    ModelState.Ready -> {
                        Text("Ready ✓", style = MaterialTheme.typography.titleMedium, color = VyomColors.Good)
                        OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete brain (free ${ui.brainSizeGb} GB)") }
                    }
                    is ModelState.Downloading -> {
                        Text(
                            if (brain.waitingForWifi) "Waiting for Wi-Fi… ${brain.percent}%" else "Downloading… ${brain.percent}%",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        LinearProgressIndicator(
                            progress = { brain.percent / 100f },
                            color = VyomColors.Violet,
                            trackColor = VyomColors.Deep,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(onClick = actions::cancelBrain) { Text("Cancel download") }
                    }
                    else -> {
                        if (brain is ModelState.Failed) Text(brain.reason, color = MaterialTheme.colorScheme.error)
                        GlowButton("Download on Wi-Fi", Modifier.fillMaxWidth()) { actions.downloadBrain(false) }
                        OutlinedButton(onClick = { actions.downloadBrain(true) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Download now (uses mobile data)")
                        }
                    }
                }
            }
        }

        item {
            VCard {
                CardTitle("Wake word", "👂")
                Hint(
                    "A small offline listener (about 42 MB) that hears \"Hey Vyom\" or your own wake words, even with the " +
                        "screen off and the phone across the room. Change the words in Wake & SOS.",
                )
                when (val wake = ui.wakeModel) {
                    WakeModelState.Ready -> Text("Ready ✓ · listening when Vyom is on", color = VyomColors.Good)
                    is WakeModelState.Downloading -> {
                        Text("Downloading… ${wake.percent}%", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        LinearProgressIndicator(
                            progress = { wake.percent / 100f },
                            color = VyomColors.Violet,
                            trackColor = VyomColors.Deep,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    WakeModelState.Unpacking -> Text("Getting it ready…")
                    else -> {
                        if (wake is WakeModelState.Failed) Text(wake.reason, color = MaterialTheme.colorScheme.error)
                        GlowButton("Download wake word (42 MB)", Modifier.fillMaxWidth()) { actions.downloadWakeModel() }
                    }
                }
            }
        }

        item {
            VCard {
                CardTitle("Her voice", "🎙️")
                Hint(
                    if (ui.voices.isEmpty()) {
                        "Loading voices… If none appear, install offline voices in the phone's text-to-speech settings."
                    } else {
                        "Play a few and choose the female voice you like, one for English and one for Hindi."
                    },
                )
                ui.voices.forEach { voice ->
                    val selected = voice.name == (if (voice.isHindi) ui.hindiVoice else ui.englishVoice)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            voice.label + if (selected) "  ✓" else "",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) VyomColors.Lavender else VyomColors.Text,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { actions.previewVoice(voice.name) }) { Text("Play") }
                        TextButton(onClick = { actions.useVoice(voice) }, enabled = !selected) { Text(if (selected) "Chosen" else "Use") }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Wake & SOS

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SafetyTab(ui: UiState, actions: UiActions) {
    var confirmForgetAll by rememberSaveable { mutableStateOf(false) }
    if (confirmForgetAll) {
        AlertDialog(
            onDismissRequest = { confirmForgetAll = false },
            title = { Text("Forget everything?") },
            text = { Text("Vyom will forget all ${ui.memories.size} things you asked her to remember.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmForgetAll = false
                    actions.forgetAllMemories()
                }) { Text("Forget all") }
            },
            dismissButton = { TextButton(onClick = { confirmForgetAll = false }) { Text("Keep") } },
            containerColor = VyomColors.CardHigh,
        )
    }
    Screen {
        item { PageTitle("Safety", "Wake words, SOS, payment apps and memories") }

        item { OwnerCard(ui, actions) }

        item {
            VCard {
                CardTitle("Wake words", "👂")
                Hint("Say any of these to wake Vyom, for example \"suno babu\" or \"suno Vyom\". Hindi or English letters both work.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.wakePhrases.forEach { phrase ->
                        Pill(phrase, onRemove = if (ui.unlocked && ui.wakePhrases.size > 1) ({ actions.removeWakePhrase(phrase) }) else null) {}
                    }
                }
                AddRow("New wake word", ui.unlocked, actions::addWakePhrase)
            }
        }

        item {
            VCard {
                CardTitle("Emergency SOS", "🆘")
                Hint(
                    "Say \"Help Vyom\" or \"Bachao Vyom\" (or one of your secret code words) and Vyom texts your location " +
                        "and battery to your trusted people, calls the first one, and sends updates every 5 minutes until " +
                        "you say \"I am safe\". Secret code words work silently. SMS works without internet.",
                )
                Text("Code words", style = MaterialTheme.typography.labelLarge, color = VyomColors.Lavender)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.sosPhrases.forEach { phrase ->
                        Pill(phrase, onRemove = if (ui.unlocked && ui.sosPhrases.size > 1) ({ actions.removeSosPhrase(phrase) }) else null) {}
                    }
                }
                AddRow("New code word", ui.unlocked, actions::addSosPhrase)
                Spacer(Modifier.height(4.dp))
                Text("Trusted people", style = MaterialTheme.typography.labelLarge, color = VyomColors.Lavender)
                if (ui.sosContacts.isEmpty()) Hint("No one yet. Add at least one person.")
                ui.sosContacts.forEach { contact ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(contact.name, style = MaterialTheme.typography.bodyLarge)
                            Text(contact.number, style = MaterialTheme.typography.bodySmall, color = VyomColors.Muted)
                        }
                        if (ui.unlocked) TextButton(onClick = { actions.removeSosContact(contact) }) { Text("Remove") }
                    }
                }
                OutlinedButton(onClick = actions::pickSosContact, enabled = ui.unlocked, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ui.unlocked) "Add trusted person" else "Unlock above to add people")
                }
            }
        }

        item { PaymentAppsCard(ui, actions) }

        item {
            VCard {
                CardTitle("Memories", "💜")
                Hint("Things you asked Vyom to remember (\"yaad rakho ki…\"). They stay on this phone.")
                if (ui.memories.isEmpty()) Hint("Nothing yet.")
                ui.memories.forEach { fact ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(fact, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { actions.forgetMemory(fact) }) { Text("Forget") }
                    }
                }
                AnimatedVisibility(ui.memories.size > 1) {
                    OutlinedButton(onClick = { confirmForgetAll = true }) { Text("Forget everything") }
                }
            }
        }
    }
}

@Composable
private fun OwnerCard(ui: UiState, actions: UiActions) {
    var first by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    VCard(highlight = !ui.unlocked) {
        CardTitle("Owner passkey", "🔐")
        when {
            !ui.passkeySet -> {
                Hint("Create a passkey only you know. It is needed to change wake words, SOS code words and trusted people.")
                PasskeyField("New passkey", first) { first = it }
                PasskeyField("Type it again", second) { second = it }
                GlowButton("Create passkey", Modifier.fillMaxWidth(), enabled = first.isNotEmpty() && second.isNotEmpty()) {
                    error = actions.createPasskey(first, second)
                    if (error == null) {
                        first = ""
                        second = ""
                    }
                }
            }
            !ui.unlocked -> {
                Hint("Locked. Enter your passkey to make changes.")
                PasskeyField("Passkey", first) { first = it }
                GlowButton("Unlock", Modifier.fillMaxWidth(), enabled = first.isNotEmpty()) {
                    error = actions.unlock(first)
                    first = ""
                }
            }
            else -> {
                Text("Unlocked ✓ · locks again when you leave the app", color = VyomColors.Good)
                OutlinedButton(onClick = actions::lock) { Text("Lock now") }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
    }
}

@Composable
private fun PasskeyField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AddRow(label: String, enabled: Boolean, add: (String) -> String?) {
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                error = null
            },
            label = { Text(if (enabled) label else "Locked") },
            enabled = enabled,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(8.dp))
        GlowButton("Add", enabled = enabled && text.isNotBlank(), modifier = Modifier.size(width = 76.dp, height = 56.dp)) {
            error = add(text)
            if (error == null) text = ""
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentAppsCard(ui: UiState, actions: UiActions) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) AppPicker(ui.otherApps, onPick = { actions.addPaymentApp(it) }, onClose = { picking = false })
    val autoReady = ui.usageAccess && ui.autoResumeGranted
    VCard {
        CardTitle("Payment and bank apps", "💳")
        Hint(
            "UPI, payment and bank apps refuse to work while a screen-control app is on, to stop fraud. Vyom " +
                "switches her phone control off by herself while one of these is open, so they work normally. " +
                "Voice, calls, messages and questions keep working.",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.paymentApps.forEach { app -> Pill(app.label, onRemove = { actions.removePaymentApp(app.pkg) }) {} }
        }
        if (ui.paymentApps.isEmpty()) Hint("No payment apps found yet.")
        OutlinedButton(
            onClick = {
                actions.loadOtherApps()
                picking = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Add another app (e.g. trading, wallet)") }

        Spacer(Modifier.height(4.dp))
        Text("Coming back afterwards", style = MaterialTheme.typography.labelLarge, color = VyomColors.Lavender)
        if (autoReady) {
            Text("Automatic ✓ · she comes back as soon as you leave the app", color = VyomColors.Good)
        } else {
            Hint("Two one-time steps let her come back by herself:")
            SetupStep("1. Allow usage access (to know which app is open)", ui.usageAccess) { actions.openUsageAccess() }
            SetupStep("2. One command from a computer (USB debugging on)", ui.autoResumeGranted, buttonText = "Copy") { actions.copyAdbCommand() }
            if (!ui.autoResumeGranted) {
                Text(
                    PaymentGuard.ADB_COMMAND,
                    style = MaterialTheme.typography.bodySmall,
                    color = VyomColors.Pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(VyomColors.Deep)
                        .padding(10.dp),
                )
            }
            Hint("Until then: hold both volume keys for 3 seconds after paying, or say \"control chalu karo\". Set the shortcut once:")
            OutlinedButton(onClick = actions::openVyomShortcut, modifier = Modifier.fillMaxWidth()) { Text("Set up the volume-key shortcut") }
        }
    }
}

@Composable
private fun SetupStep(text: String, done: Boolean, buttonText: String = "Open", onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
        Text(text + if (done) "  ✓" else "", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (!done) TextButton(onClick = onClick) { Text(buttonText, color = VyomColors.Lavender) }
    }
}

@Composable
private fun AppPicker(apps: List<AppChoice>, onPick: (String) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Step aside in which app?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                val shown = apps.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
                if (apps.isEmpty()) Hint("Loading apps…")
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.pkg }) { app ->
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    onPick(app.pkg)
                                    onClose()
                                }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        containerColor = VyomColors.CardHigh,
    )
}

// ------------------------------------------------------------------ Settings

@Composable
private fun SettingsTab(ui: UiState, actions: UiActions) {
    Screen {
        item { PageTitle("Settings", "Switch any feature on or off, also by voice") }
        item { Hint("Say for example \"animations off\" or \"bina bole kaam karo\".") }
        item {
            VCard {
                CardTitle("Works around other apps by herself", "🤝")
                Hint(
                    "Nothing to switch on and off: during calls she stays quiet and stops listening for her wake word; " +
                        "when another app records (voice notes, videos, voice typing) she lets it have the microphone; " +
                        "music pauses while she talks and comes back after; a ringing call or alarm cuts her off; " +
                        "holding volume-down changes the volume as usual while music plays, in calls and in the camera; " +
                        "on the lock screen she asks you to unlock instead of failing; on low battery the wake word rests " +
                        "(volume key still works); and she steps aside in payment and bank apps.",
                )
            }
        }
        FeatureGroup.entries.forEach { group ->
            val flags = FeatureFlag.entries.filter { it.group == group && it != FeatureFlag.MASTER }
            if (flags.isNotEmpty()) {
                item {
                    VCard {
                        CardTitle(group.label)
                        flags.forEach { flag -> FeatureRow(flag, ui.flags[flag] ?: flag.defaultOn) { actions.toggle(flag, it) } }
                    }
                }
            }
        }
        item {
            VCard {
                CardTitle("Something not working?", "🛠️")
                Hint("Vyom keeps a short problem report on this phone (no messages or contacts). Share it to get it fixed.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    GlowButton("Share problem report", Modifier.weight(1f)) { actions.shareProblemReport() }
                    if (ui.hasProblemReport) OutlinedButton(onClick = actions::clearProblemReport) { Text("Clear") }
                }
            }
        }
        item {
            Text(
                "Vyom 0.4.1 · private by design: your voice, memories and files stay on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = VyomColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FeatureRow(flag: FeatureFlag, on: Boolean, onChange: (Boolean) -> Unit) {
    val soon = flag.comingSoon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on && !soon, enabled = !soon, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(flag.title, style = MaterialTheme.typography.bodyLarge, color = if (soon) VyomColors.Muted else VyomColors.Text)
            if (soon) Text("Coming soon", style = MaterialTheme.typography.bodySmall, color = VyomColors.Pink)
        }
        Switch(checked = on && !soon, onCheckedChange = null, enabled = !soon, colors = vSwitchColors())
    }
}
