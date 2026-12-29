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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    modifier: Modifier = Modifier
) {
    val runtimeState by runtime.state.collectAsState()
    val session = runtimeState.session
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("DEADSHOT · BOARDROOM", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        session?.let { current ->
            Text(
                "${current.mode.name} · ${current.participantIds.size} MEMBERS · ${current.roundsRequested} ROUNDS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(current.topic, style = MaterialTheme.typography.titleMedium)
            Text(
                "Main Brain chairperson · owner has final authority · discussion cannot approve actions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Meeting status: ${current.status}", style = MaterialTheme.typography.labelMedium)
            current.turns.forEach { turn ->
                val profile = PersonalAgentCatalog.find(turn.agentId)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            profile?.let { AgentPortraitAvatar(it, speaking = turn.voiceStarted, dimension = 48) }
                            Column(Modifier.weight(1f)) {
                                Text(turn.agentName, style = MaterialTheme.typography.titleSmall)
                                Text("Round ${turn.round} · ${if (turn.voiceStarted) "Spoken" else "Text response"}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(turn.statement, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            current.chairpersonSummary?.let { summary ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("MAIN BRAIN · CHAIRPERSON REPORT", style = MaterialTheme.typography.titleSmall)
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Meeting minutes have been saved to Chat History.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            current.error?.let { Text("Meeting error: $it", color = MaterialTheme.colorScheme.error) }
        } ?: Text(
            "Boardroom is waiting for an owner command from Chat.",
            style = MaterialTheme.typography.bodyMedium
        )
        runtimeState.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun PersonalAgentConversationScreen(
    agent: com.deadshot.ai.core.agent.PersonalAgentProfile,
    messages: List<com.deadshot.ai.core.data.ChatMessage>,
    busy: Boolean,
    audioVm: AudioRuntimeViewModel,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val listening by audioVm.listening.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[android.Manifest.permission.RECORD_AUDIO] == true) {
            audioVm.startListening(context)
        } else {
            audioVm.setMessage("মাইক্রোফোন অনুমতি না থাকায় Agent voice conversation শুরু হয়নি।")
        }
    }
    LaunchedEffect(agent.id, messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AgentPortraitAvatar(agent, speaking = listening.not() && !busy, dimension = 76)
            Column(Modifier.weight(1f)) {
                Text(agent.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(agent.domain, style = MaterialTheme.typography.labelMedium)
                Text("PRIVATE EMPLOYEE SESSION · ${agent.mode.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
        Text(agent.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "তুমি সরাসরি ${agent.displayName}-এর সঙ্গে কথা বলতে পারো। প্রশ্ন করো, কাজ দাও বা রিপোর্ট চাও।",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            items(messages, key = { it.id }) { message ->
                val owner = message.source.endsWith(":user")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (owner) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (owner) "YOU · OWNER" else agent.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(message.content, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (busy) {
            Text("${agent.displayName} is thinking / working…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.IconButton(
                enabled = listening || !busy,
                onClick = {
                    if (listening) {
                        audioVm.stopListening(context)
                    } else if (
                        context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        audioVm.startListening(context)
                    } else {
                        val requested = buildList {
                            add(android.Manifest.permission.RECORD_AUDIO)
                            if (android.os.Build.VERSION.SDK_INT >= 33) {
                                add(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        permissionLauncher.launch(requested)
                    }
                }
            ) {
                androidx.compose.material3.Icon(
                    if (listening) androidx.compose.material.icons.Icons.Default.MicOff
                    else androidx.compose.material.icons.Icons.Default.Mic,
                    contentDescription = if (listening) "Stop voice conversation" else "Talk to ${agent.displayName}"
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(4_000) },
                modifier = Modifier.weight(1f),
                enabled = !busy,
                placeholder = { Text("তোমার নির্দেশ বা প্রশ্ন…") },
                maxLines = 3
            )
            androidx.compose.material3.IconButton(
                enabled = draft.isNotBlank() && !busy,
                onClick = {
                    val text = draft.trim()
                    draft = ""
                    onSend(text)
                }
            ) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Default.Send,
                    contentDescription = "Send to ${agent.displayName}"
                )
            }
        }
        audioVm.state.collectAsStateWithLifecycle().value.message?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AgentPortraitAvatar(
    agent: com.deadshot.ai.core.agent.PersonalAgentProfile,
    speaking: Boolean,
    dimension: Int = 60
) {
    val frame = LocalMotionFrame.current.value
    val color = Color(agent.avatarAccentArgb)
    androidx.compose.foundation.Canvas(Modifier.size(dimension.dp)) {
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.46f
        drawCircle(color.copy(alpha = 0.12f), radius = radius)
        drawArc(
            color = color.copy(alpha = if (speaking) 0.95f else 0.55f),
            startAngle = frame.rotation(if (speaking) 2_800L else 9_000L),
            sweepAngle = if (speaking) 235f else 150f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.045f)
        )
        drawCircle(color.copy(alpha = 0.22f), radius = radius * 0.72f)
        // Stylized masculine head, hairline, neck and shoulders; each Agent keeps
        // its own role palette and monogram while the orbital ring is frame animated.
        drawRoundRect(
            color.copy(alpha = 0.95f),
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.24f, size.height * 0.62f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.52f, size.height * 0.28f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.14f)
        )
        drawRoundRect(
            Color(0xFFE0B99B),
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.42f, size.height * 0.47f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.16f, size.height * 0.19f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.04f)
        )
        drawCircle(
            Color(0xFFE8C5A8),
            radius = radius * 0.34f,
            center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.36f)
        )
        drawArc(
            Color(0xFF202630),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.30f, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.28f)
        )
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

