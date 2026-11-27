package app.voiceagent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.FeatureGroup
import app.voiceagent.status.VoiceState

data class VoiceChoice(val name: String, val label: String)

/**
 * Home: master switch, Talk button with live transcript, a box to test commands by typing,
 * her voice picker, phone-control setup and every feature switch.
 * Fully usable with TalkBack: each row is one control with a spoken label.
 */
@Composable
fun HomeScreen(
    flags: Map<FeatureFlag, Boolean>,
    state: VoiceState,
    heard: String,
    lastReply: String,
    voices: List<VoiceChoice>,
    selectedVoice: String?,
    onToggle: (FeatureFlag, Boolean) -> Unit,
    onTalk: () -> Unit,
    onRunCommand: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onUseVoice: (String) -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    var command by remember { mutableStateOf("") }

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Assistant",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .semantics { heading() },
                )
            }
            item {
                FeatureRow(FeatureFlag.MASTER, flags[FeatureFlag.MASTER] == true, onToggle, big = true)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onTalk,
                        enabled = state != VoiceState.OFF,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                    ) {
                        Text(
                            when (state) {
                                VoiceState.OFF -> "Turn the Assistant on to talk"
                                VoiceState.LISTENING -> "Listening…"
                                VoiceState.THINKING -> "Working on it…"
                                VoiceState.SPEAKING -> "Talk (interrupts her)"
                                VoiceState.IDLE -> "Talk"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    Text(
                        "Or hold volume-down, or use the Talk tile in Quick Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (heard.isNotBlank()) {
                        Text(
                            "You: $heard",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (lastReply.isNotBlank()) {
                        Text(
                            "Her: $lastReply",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text("Or type a command, e.g. \"torch on\"") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onRunCommand(command)
                            command = ""
                        },
                        enabled = command.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Run command") }
                    OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                        Text("Turn on phone control (Accessibility)")
                    }
                }
            }

            item { SectionTitle("Her voice") }
            item {
                Text(
                    if (voices.isEmpty()) {
                        "Loading voices… If none appear, install offline voices in the phone's text-to-speech settings."
                    } else {
                        "Android doesn't label voices as female or male. Play each one and choose the female voice you like."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(voices) { voice ->
                VoiceRow(voice, selected = voice.name == selectedVoice, onPreviewVoice, onUseVoice)
            }

            FeatureGroup.entries.forEach { group ->
                item { SectionTitle(group.label) }
                items(FeatureFlag.entries.filter { it.group == group && it != FeatureFlag.MASTER }) { flag ->
                    FeatureRow(flag, flags[flag] ?: flag.defaultOn, onToggle)
                }
            }
        }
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
private fun VoiceRow(
    voice: VoiceChoice,
    selected: Boolean,
    onPreview: (String) -> Unit,
    onUse: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            voice.label + if (selected) " (her voice)" else "",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onPreview(voice.name) }) { Text("Play") }
        TextButton(onClick = { onUse(voice.name) }, enabled = !selected) { Text(if (selected) "Chosen" else "Use") }
    }
}

@Composable
private fun FeatureRow(
    flag: FeatureFlag,
    on: Boolean,
    onToggle: (FeatureFlag, Boolean) -> Unit,
    big: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle(flag, it) })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                flag.title,
                style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
            )
            val note = buildString {
                append("Milestone ${flag.milestone}")
                if (flag.needsApproval) append(" · waiting for your approval")
            }
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null)
    }
}
