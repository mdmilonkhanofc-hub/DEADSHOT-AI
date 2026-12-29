package com.deadshot.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.core.agent.AgentBoardroomStatus
import com.deadshot.ai.core.agent.AgentBoardroomMode
import com.deadshot.ai.core.agent.AgentBoardroomRosterPolicy
import com.deadshot.ai.core.agent.PersonalAgentAvailability
import com.deadshot.ai.core.agent.PersonalAgentBoardroomRuntime
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.core.agent.PersonalAgentMode

@Composable
fun PersonalAgentWorkspaceScreen(
    directory: PersonalAgentCatalog.Directory,
    onDirectCommand: (agentId: String, command: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable { mutableStateOf(PersonalAgentMode.NORMAL) }
    var selectedId by rememberSaveable { mutableStateOf("nexa") }
    var command by rememberSaveable { mutableStateOf("") }
    val visibleAgents = PersonalAgentCatalog.forMode(mode)
    val selected = PersonalAgentCatalog.find(selectedId)?.takeIf { it.mode == mode } ?: visibleAgents.first()
    val available = directory.availableBackendSkillIds(selected)
    val availability = directory.availability(selected)

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("PERSONAL AGENT CENTER", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "তোমার ব্যক্তিগত DEADSHOT AI-এর ছয়টি Agent। প্রত্যেকটির একাধিক সম্পর্কিত Skill Group আছে; Direct Command Board Meeting ছাড়াই চলবে।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == PersonalAgentMode.NORMAL,
                onClick = { mode = PersonalAgentMode.NORMAL; selectedId = "nexa" },
                label = { Text("NORMAL · 3") }
            )
            FilterChip(
                selected = mode == PersonalAgentMode.DARK,
                onClick = { mode = PersonalAgentMode.DARK; selectedId = "forge" },
                label = { Text("DARK · 3") }
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(visibleAgents, key = { it.id }) { agent ->
                val active = directory.availableBackendSkillIds(agent)
                val status = directory.availability(agent)
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedId = agent.id
                        command = ""
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (agent.id == selected.id)
                            MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AgentAvatar(agent.avatarMonogram, agent.avatarAccentArgb)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(agent.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(agent.domain, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${active.size} connected skill IDs · ${agent.skillGroups.size} skill groups",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AgentAvailabilityLabel(status)
                    }
                }
            }

            item {
                Spacer(Modifier.height(2.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AgentAvatar(selected.avatarMonogram, selected.avatarAccentArgb, 48)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selected.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(selected.domain, style = MaterialTheme.typography.labelMedium)
                            }
                            AgentAvailabilityLabel(availability)
                        }
                        Text(selected.summary, style = MaterialTheme.typography.bodyMedium)
                        Text("Personality", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(selected.personality, style = MaterialTheme.typography.bodySmall)
                        Text("Skill Groups", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        selected.skillGroups.forEach { group ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(group.title, style = MaterialTheme.typography.titleSmall)
                                Text(group.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                group.skills.forEach { skill ->
                                    val connected = directory.isSkillConnected(skill)
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Box(
                                            Modifier.padding(top = 5.dp).size(7.dp)
                                                .background(
                                                    if (connected) Color(0xFF22A06B) else Color(0xFFD69A3A),
                                                    CircleShape
                                                )
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(skill.name, style = MaterialTheme.typography.labelMedium)
                                            Text(skill.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text(
                                            if (connected) "WIRED" else "SETUP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (connected) Color(0xFF22A06B) else Color(0xFFD69A3A)
                                        )
                                    }
                                }
                            }
                        }
                        if (selected.inheritedAgentIds.isNotEmpty()) {
                            Text("Inherited Normal capabilities", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            selected.inheritedAgentIds.forEach { inheritedId ->
                                val inherited = PersonalAgentCatalog.find(inheritedId)
                                inherited?.let { parent ->
                                    Text(parent.displayName + " · " + parent.domain, style = MaterialTheme.typography.titleSmall)
                                    parent.skillGroups.forEach { group ->
                                        Text(
                                            group.title + ": " + group.skills.joinToString(", ") { skill ->
                                                skill.name + if (directory.isSkillConnected(skill)) " ✓" else " · setup"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        if (selected.inheritedAgentIds.isNotEmpty()) {
                            Text(
                                "Dark capability inheritance: " + selected.inheritedAgentIds.joinToString(", ") +
                                    ". Only actually registered skills enter the execution allowlist.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("Direct Agent Command", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = command,
                            onValueChange = { command = it.take(4_000) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = available.isNotEmpty(),
                            label = { Text("Command for ${selected.displayName}") },
                            placeholder = { Text("এজেন্টকে সরাসরি কী করতে হবে লিখো…") },
                            minLines = 2,
                            maxLines = 4
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = command.isNotBlank() && available.isNotEmpty(),
                                onClick = {
                                    val value = command.trim()
                                    if (value.isNotEmpty()) {
                                        onDirectCommand(selected.id, value)
                                        command = ""
                                    }
                                }
                            ) { Text("Send Direct Command") }
                            Text(
                                if (available.isEmpty()) "এই Agent-এর জন্য বর্তমানে executable skill সংযুক্ত নেই।"
                                else "Main Brain planner + Agent allowlist + Sentinel approval",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PersonalAgentBoardroomScreen(
    runtime: PersonalAgentBoardroomRuntime,
    onSaveMinutes: (String) -> Unit,
    onStartBoardroom: (String, List<String>, AgentBoardroomMode, (String) -> Unit) -> Unit,
    localModelReady: Boolean,
    modifier: Modifier = Modifier
) {
    val runtimeState by runtime.state.collectAsState()
    val session = runtimeState.session
    var modeKey by rememberSaveable { mutableStateOf(AgentBoardroomMode.MIXED.name) }
    val mode = AgentBoardroomMode.valueOf(modeKey)
    val selected = remember {
        mutableStateListOf("nexa", "muse", "forge", "phantom", "atlas", "pulse")
    }
    var topic by rememberSaveable { mutableStateOf("") }
    var running by rememberSaveable { mutableStateOf(false) }
    val busy = session?.status == AgentBoardroomStatus.DISCUSSING ||
        session?.status == AgentBoardroomStatus.SUMMARIZING

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AI BOARDROOM", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Main Brain সভার Chairperson। বেছে নেওয়া Agent-রা নিজস্ব Personality অনুযায়ী মত দেবে, দ্বিমত ও ঝুঁকি তুলে ধরবে। সভা কোনো বাস্তব action নিজে থেকে অনুমোদন করে না।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it.take(4_000) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Board Meeting Topic") },
            placeholder = { Text("কোন সিদ্ধান্ত বা প্রজেক্ট নিয়ে আলোচনা হবে?") },
            minLines = 2,
            maxLines = 4
        )
        Text("Meeting composition", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = mode == AgentBoardroomMode.NORMAL_ONLY,
                onClick = {
                    modeKey = AgentBoardroomMode.NORMAL_ONLY.name
                    selected.clear()
                    selected.addAll(AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.NORMAL_ONLY))
                },
                label = { Text("NORMAL") }
            )
            FilterChip(
                selected = mode == AgentBoardroomMode.DARK_ONLY,
                onClick = {
                    modeKey = AgentBoardroomMode.DARK_ONLY.name
                    selected.clear()
                    selected.addAll(AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.DARK_ONLY))
                },
                label = { Text("DARK") }
            )
            FilterChip(
                selected = mode == AgentBoardroomMode.MIXED,
                onClick = {
                    modeKey = AgentBoardroomMode.MIXED.name
                    selected.clear()
                    selected.addAll(AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.MIXED))
                },
                label = { Text("MIXED") }
            )
        }
        Text("Participants · choose 2 to 6", style = MaterialTheme.typography.labelLarge)
        PersonalAgentCatalog.forMode(
            when (mode) {
                AgentBoardroomMode.NORMAL_ONLY -> PersonalAgentMode.NORMAL
                AgentBoardroomMode.DARK_ONLY -> PersonalAgentMode.DARK
                AgentBoardroomMode.MIXED -> PersonalAgentMode.NORMAL
            }
        ).let { firstGroup ->
            val visible = if (mode == AgentBoardroomMode.MIXED) PersonalAgentCatalog.all else firstGroup
            visible.forEach { agent ->
            val checked = agent.id in selected
            Card(
                modifier = Modifier.fillMaxWidth().clickable {
                    if (checked) {
                        if (selected.size > 2) selected.remove(agent.id)
                    } else if (selected.size < 6) {
                        selected.add(agent.id)
                    }
                },
                colors = CardDefaults.cardColors(
                    containerColor = if (checked) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surface
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    AgentAvatar(agent.avatarMonogram, agent.avatarAccentArgb, 40)
                    Column(Modifier.weight(1f)) {
                        Text(agent.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(agent.boardroomStyle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (checked) "JOINED" else "ADD", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = topic.isNotBlank() && selected.size in 2..6 && !busy && !running && localModelReady,
                onClick = {
                    if (!running) {
                        running = true
                        onStartBoardroom(topic.trim(), selected.toList(), mode) { minutes ->
                            onSaveMinutes(minutes)
                            running = false
                        }
                    }
                }
            ) { Text(if (busy || running) "Meeting Running" else "Start Board Meeting") }
            TextButton(
                enabled = busy || running,
                onClick = { runtime.stop(); running = false }
            ) { Text("Stop") }
        }
        if (!localModelReady) {
            Text(
                "Boardroom ব্যক্তিগত আলোচনার গোপনীয়তার জন্য local model ব্যবহার করে। আগে Settings থেকে supported local model install ও load করতে হবে।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        runtimeState.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        session?.let { current ->
            Text(
                "Meeting status: ${current.status} · ${current.mode.name} · ${current.roundsRequested} rounds",
                style = MaterialTheme.typography.labelMedium
            )
            current.turns.forEach { turn ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val profile = PersonalAgentCatalog.find(turn.agentId)
                            AgentAvatar(profile?.avatarMonogram ?: "?", profile?.avatarAccentArgb ?: 0xFF94A3B8, 38)
                            Text(turn.agentName + " · Round " + turn.round, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            Text(if (turn.voiceStarted) "VOICE" else "TEXT", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(turn.statement, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            current.chairpersonSummary?.let { summary ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("MAIN BRAIN · CHAIRPERSON SUMMARY", style = MaterialTheme.typography.titleSmall)
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { onSaveMinutes(current.minutes()) }) { Text("Save Meeting Minutes to Chat") }
                    }
                }
            }
            current.error?.let { Text("Meeting error: $it", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun AgentAvatar(monogram: String, accent: Long, dimension: Int = 52) {
    Box(
        Modifier.size(dimension.dp).background(Color(accent), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            monogram,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AgentAvailabilityLabel(availability: PersonalAgentAvailability) {
    val text = when (availability) {
        PersonalAgentAvailability.READY_WITH_LIMITS -> "CONNECTED"
        PersonalAgentAvailability.PARTIALLY_CONNECTED -> "PARTIAL"
        PersonalAgentAvailability.NEEDS_ENGINE_SETUP -> "SETUP"
    }
    val tint = when (availability) {
        PersonalAgentAvailability.READY_WITH_LIMITS -> Color(0xFF22A06B)
        PersonalAgentAvailability.PARTIALLY_CONNECTED -> Color(0xFFD69A3A)
        PersonalAgentAvailability.NEEDS_ENGINE_SETUP -> MaterialTheme.colorScheme.error
    }
    AssistChip(onClick = {}, enabled = false, label = { Text(text, color = tint) })
}

