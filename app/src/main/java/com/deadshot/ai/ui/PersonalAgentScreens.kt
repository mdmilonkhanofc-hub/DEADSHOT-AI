package com.deadshot.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.core.agent.AgentBoardroomStatus
import com.deadshot.ai.core.agent.AgentBoardroomMode
import com.deadshot.ai.core.agent.AgentBoardroomRosterPolicy
import com.deadshot.ai.core.agent.PersonalAgentAvailability
import com.deadshot.ai.core.agent.PersonalAgentAnimationCatalog
import com.deadshot.ai.core.agent.PersonalAgentBoardroomRuntime
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.core.agent.PersonalAgentMode
import com.deadshot.ai.core.agent.AgentPresenceState
import com.deadshot.ai.core.agent.PersonalAgentPerformanceMetrics

@Composable
fun PersonalAgentWorkspaceScreen(
    directory: PersonalAgentCatalog.Directory,
    onDirectCommand: (agentId: String, command: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable { mutableStateOf(PersonalAgentMode.NORMAL) }
    var selectedId by rememberSaveable { mutableStateOf("nexa") }
    var command by rememberSaveable { mutableStateOf("") }
    val visibleAgents = directory.forMode(mode)
    val selected = directory.findAgent(selectedId)?.takeIf { it.mode == mode } ?: visibleAgents.first()
    val available = directory.availableBackendSkillIds(selected)
    val availability = directory.availability(selected)

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("PERSONAL AGENT CENTER", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "তোমার ছয়টি স্থায়ী Core Agent এবং Owner-approved Dynamic Specialist Agent। প্রত্যেকটি নিজস্ব Skill Allowlist অনুযায়ী কাজ করে; Direct Command Board Meeting ছাড়াই চলবে।",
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
                        AgentPortraitAvatar(agent, dimension = 52)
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
                            AgentPortraitAvatar(selected, dimension = 48)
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
    directory: PersonalAgentCatalog.Directory? = null,
    modifier: Modifier = Modifier
) {
    val runtimeState by runtime.state.collectAsState()
    fun resolveAgent(id: String) = directory?.findAgent(id) ?: PersonalAgentCatalog.find(id)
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
            current.activeAgentId?.let { activeId ->
                resolveAgent(activeId)?.let { activeAgent ->
                    MotionEntrance(
                        key = "boardroom-active-stage-" + current.id + "-" + activeId + "-" + current.turns.size,
                        durationMillis = 360L
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                AgentPortraitAvatar(
                                    activeAgent,
                                    speaking = current.activeAgentState == AgentPresenceState.SPEAKING,
                                    dimension = 104,
                                    presence = current.activeAgentState ?: AgentPresenceState.THINKING
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text("ACTIVE SPEAKER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(activeAgent.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(activeAgent.domain, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "Round " + (current.turns.lastOrNull()?.round ?: 1L) + " · " +
                                            (current.activeAgentState?.name ?: "THINKING"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Main Brain chairperson · owner has final authority · discussion cannot approve actions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                current.participantIds.forEach { participantId ->
                    val participant = resolveAgent(participantId)
                    if (participant != null) {
                        val active = current.activeAgentId == participantId
                        val memberState = when {
                            active -> current.activeAgentState ?: AgentPresenceState.THINKING
                            current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.DISCUSSING &&
                                current.activeAgentId != null -> AgentPresenceState.LISTENING
                            current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.COMPLETED -> AgentPresenceState.SUCCESS
                            current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.FAILED -> AgentPresenceState.ERROR
                            current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.STOPPED -> AgentPresenceState.WAITING
                            else -> AgentPresenceState.IDLE
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AgentPortraitAvatar(
                                participant,
                                speaking = memberState == AgentPresenceState.SPEAKING,
                                dimension = 42,
                                presence = memberState
                            )
                            Text(
                                participant.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            MotionEntrance(
                key = "boardroom-status-" + current.id + "-" + current.status.name,
                durationMillis = 220L
            ) {
                Text(
                    current.activeAgentId?.let { activeId ->
                        val activeProfile = PersonalAgentCatalog.find(activeId)
                        (activeProfile?.displayName ?: activeId) + " · " +
                            (current.activeAgentState?.name ?: "ACTIVE")
                    } ?: ("Meeting status: " + current.status.name),
                    style = MaterialTheme.typography.labelMedium,
                    color = when (current.status) {
                        com.deadshot.ai.core.agent.AgentBoardroomStatus.FAILED -> MaterialTheme.colorScheme.error
                        com.deadshot.ai.core.agent.AgentBoardroomStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.secondary
                    }
                )
            }
            current.turns.forEach { turn ->
                val profile = resolveAgent(turn.agentId)
                MotionEntrance(key = "boardroom-turn-" + current.id + "-" + turn.index, durationMillis = 300L) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                profile?.let {
                                    val active = current.activeAgentId == turn.agentId
                                    val memberState = when {
                                        active -> current.activeAgentState ?: AgentPresenceState.THINKING
                                        current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.DISCUSSING &&
                                            current.activeAgentId != null -> AgentPresenceState.LISTENING
                                        current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.COMPLETED -> AgentPresenceState.SUCCESS
                                        current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.FAILED -> AgentPresenceState.ERROR
                                        current.status == com.deadshot.ai.core.agent.AgentBoardroomStatus.STOPPED -> AgentPresenceState.WAITING
                                        else -> AgentPresenceState.IDLE
                                    }
                                    AgentPortraitAvatar(
                                        it,
                                        speaking = memberState == AgentPresenceState.SPEAKING,
                                        dimension = 48,
                                        presence = memberState
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(turn.agentName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Round " + turn.round + " · " +
                                            if (turn.voiceStarted) "Voice completed" else "Text / voice unavailable",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            Text(turn.statement, style = MaterialTheme.typography.bodyMedium)
                        }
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
    presence: AgentPresenceState = AgentPresenceState.IDLE,
    audioVm: AudioRuntimeViewModel,
    performance: PersonalAgentPerformanceMetrics? = null,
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
    val visiblePresence = when {
        listening -> AgentPresenceState.LISTENING
        busy && presence == AgentPresenceState.IDLE -> AgentPresenceState.THINKING
        else -> presence
    }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AgentPortraitAvatar(agent, speaking = visiblePresence == AgentPresenceState.SPEAKING, dimension = 96, presence = visiblePresence)
            Column(Modifier.weight(1f)) {
                Text(agent.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(agent.domain, style = MaterialTheme.typography.labelMedium)
                Text("PRIVATE EMPLOYEE SESSION · ${agent.mode.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
        Text(agent.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        performance?.let { metrics ->
            MotionEntrance(key = "agent-performance-" + agent.id, durationMillis = 240L) {
                Text(
                    "এই সেশনের মেট্রিক্স · অনুরোধ " + metrics.requestsReceived +
                        " · যাচাইকৃত কাজ " + metrics.independentlyVerifiedTasks +
                        " · যাচাই অপেক্ষমাণ/blocked " + metrics.blockedOrApprovalTasks +
                        " · ব্যর্থ " + metrics.failedRequests +
                        " · গড় সময় " + metrics.averageResponseLatencyMillis + " ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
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
                MotionEntrance(key = "agent-message-" + message.id, durationMillis = 280L) {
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
        }
        val presenceLabel = when (visiblePresence) {
            AgentPresenceState.LISTENING -> "তোমার কথা শুনছে"
            AgentPresenceState.THINKING -> "বিশ্লেষণ করছে"
            AgentPresenceState.SPEAKING -> "কথা বলছে"
            AgentPresenceState.WORKING -> "নিজের registered skills দিয়ে কাজ করছে"
            AgentPresenceState.DELEGATING -> "সীমিত সহায়তা সমন্বয় করছে"
            AgentPresenceState.WAITING -> "অনুমোদন / dependency-এর অপেক্ষায়"
            AgentPresenceState.REPORTING -> "ফলাফল প্রস্তুত করছে"
            AgentPresenceState.SUCCESS -> "যাচাইকৃত ধাপ সম্পন্ন"
            AgentPresenceState.ERROR -> "সমস্যা হয়েছে — ফলাফল যাচাই প্রয়োজন"
            AgentPresenceState.EXITING -> "সেশন বন্ধ হচ্ছে"
            else -> ""
        }
        if (presenceLabel.isNotBlank()) {
            MotionEntrance(key = "agent-state-" + agent.id + "-" + visiblePresence.name, durationMillis = 180L) {
                Text(
                    presenceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (visiblePresence == AgentPresenceState.ERROR) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.secondary
                )
            }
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
    speaking: Boolean = false,
    dimension: Int = 60,
    presence: AgentPresenceState = if (speaking) AgentPresenceState.SPEAKING else AgentPresenceState.IDLE
) {
    val frame = LocalMotionFrame.current.value
    val animationSpec = PersonalAgentAnimationCatalog.forAgent(agent.id)
    val color = Color(agent.avatarAccentArgb)
    val breath = frame.oscillation(animationSpec.idleCycleMillis)
    val bob = (breath - 0.5f) * 2.4f
    val motionPeriod = when (presence) {
        AgentPresenceState.SPEAKING -> animationSpec.speechCycleMillis
        AgentPresenceState.LISTENING -> 2_600L
        AgentPresenceState.THINKING -> 3_800L
        AgentPresenceState.WORKING -> 2_800L
        AgentPresenceState.DELEGATING -> 1_500L
        AgentPresenceState.WAITING -> 8_000L
        else -> animationSpec.idleCycleMillis
    }
    val orbit = frame.rotation(animationSpec.orbitCycleMillis)
    val statePulse = frame.oscillation(motionPeriod)
    val speakingPulse = frame.oscillation(animationSpec.speechCycleMillis)
    val blinkPeriod = 4_100L + (agent.id.hashCode().toLong().let { kotlin.math.abs(it % 1_700L) })
    val blinking = frame.elapsedMillis % blinkPeriod in 0L..125L
    val active = presence in setOf(
        AgentPresenceState.LISTENING,
        AgentPresenceState.THINKING,
        AgentPresenceState.SPEAKING,
        AgentPresenceState.WORKING,
        AgentPresenceState.DELEGATING
    )
    val presenceTint = when (presence) {
        AgentPresenceState.ERROR -> Color(0xFFE35D68)
        AgentPresenceState.SUCCESS -> Color(0xFF36B77A)
        AgentPresenceState.WAITING -> Color(0xFFE5AF58)
        else -> color
    }
    val leaving = presence == AgentPresenceState.EXITING
    val presenceStartedAt = remember(agent.id, presence) { frame.elapsedMillis }
    val exitProgress = if (leaving) {
        ((frame.elapsedMillis - presenceStartedAt).toFloat() / 480f).coerceIn(0f, 1f)
    } else 0f
    val fade = if (leaving) 1f - exitProgress else 1f
    MotionEntrance(key = "agent-avatar-entry-" + agent.id, durationMillis = 520L) {
    androidx.compose.foundation.Canvas(
        Modifier.size(dimension.dp)
            .graphicsLayer {
                alpha = fade
                translationY = exitProgress * 18.dp.toPx()
                scaleX = 1f - exitProgress * 0.08f
                scaleY = 1f - exitProgress * 0.08f
            }
            .semantics {
                contentDescription = agent.displayName + " male animated character, " +
                    agent.domain + ", state " + presence.name
            }
    ) {
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val unit = size.minDimension
        val radius = unit * 0.46f
        val faceColor = Color(0xFFE8C5A8)
        val hairColor = Color(0xFF202630)
        val headBob = bob * size.height / 100f
        val accentAlpha = if (active) 0.42f + breath * 0.38f else 0.16f + breath * 0.08f

        // Multi-layer holographic aura: radial depth, reactor core and rotating identity rings.
        drawCircle(
            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(presenceTint.copy(alpha = 0.48f * fade), color.copy(alpha = 0.16f * fade), Color.Transparent),
                center = center,
                radius = radius * 1.35f
            ),
            radius = radius * 1.35f
        )
        drawCircle(presenceTint.copy(alpha = accentAlpha * fade), radius = radius)
        drawCircle(color.copy(alpha = 0.07f * fade), radius = radius * (0.88f + statePulse * 0.035f))
        drawCircle(
            color.copy(alpha = 0.24f * fade),
            radius = radius * (0.62f + breath * 0.025f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f)
        )
        drawCircle(color.copy(alpha = 0.10f * fade), radius = radius * 0.78f)
        drawArc(
            presenceTint.copy(alpha = if (active || presence == AgentPresenceState.SUCCESS) 0.98f else 0.58f),
            startAngle = orbit,
            sweepAngle = if (active) 250f else 165f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.045f)
        )
        drawArc(
            presenceTint.copy(alpha = (0.20f + statePulse * 0.18f) * fade),
            startAngle = orbit * 0.72f + 125f,
            sweepAngle = 42f + statePulse * 38f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.035f, unit * 0.035f),
            size = androidx.compose.ui.geometry.Size(unit * 0.93f, unit * 0.93f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f)
        )
        drawArc(
            color.copy(alpha = 0.28f * fade),
            startAngle = -orbit * 0.45f,
            sweepAngle = 85f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.14f, unit * 0.14f),
            size = androidx.compose.ui.geometry.Size(unit * 0.72f, unit * 0.72f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.018f)
        )
        // Each role has a different animated visual language, not merely a different tint.
        when (animationSpec.effect) {
            com.deadshot.ai.core.agent.AgentVisualEffect.EXECUTIVE_HOLOGRAM -> {
                drawLine(Color.White.copy(alpha = 0.48f * fade),
                    androidx.compose.ui.geometry.Offset(unit * 0.20f, unit * 0.50f),
                    androidx.compose.ui.geometry.Offset(unit * 0.80f, unit * 0.50f), unit * 0.012f)
                drawArc(presenceTint.copy(alpha = 0.78f * fade), orbit * 0.8f, 110f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.19f, unit * 0.19f),
                    size = androidx.compose.ui.geometry.Size(unit * 0.62f, unit * 0.62f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.022f))
            }
            com.deadshot.ai.core.agent.AgentVisualEffect.CREATIVE_PRISM -> {
                val prism = androidx.compose.ui.geometry.Offset(center.x, unit * 0.16f)
                drawLine(Color.White.copy(alpha = 0.68f * fade), prism,
                    androidx.compose.ui.geometry.Offset(unit * 0.77f, unit * 0.50f), unit * 0.014f)
                drawLine(Color.White.copy(alpha = 0.44f * fade), prism,
                    androidx.compose.ui.geometry.Offset(unit * 0.23f, unit * 0.50f), unit * 0.014f)
                drawCircle(Color.White.copy(alpha = 0.52f * fade), unit * (0.025f + statePulse * 0.012f), prism)
            }
            com.deadshot.ai.core.agent.AgentVisualEffect.DIGITAL_PULSE -> {
                for (ring in 1..3) {
                    val radiusScale = 0.22f + ring * 0.055f + statePulse * 0.018f
                    drawCircle(presenceTint.copy(alpha = (0.42f - ring * 0.08f) * fade),
                        radius = unit * radiusScale, center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f))
                }
            }
            com.deadshot.ai.core.agent.AgentVisualEffect.ENGINEERING_REACTOR -> {
                drawCircle(Color.White.copy(alpha = 0.34f * fade), radius = unit * 0.31f,
                    center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f))
                drawLine(presenceTint.copy(alpha = 0.72f * fade),
                    androidx.compose.ui.geometry.Offset(center.x, unit * 0.09f),
                    androidx.compose.ui.geometry.Offset(center.x, unit * 0.23f), unit * 0.025f)
                drawLine(presenceTint.copy(alpha = 0.72f * fade),
                    androidx.compose.ui.geometry.Offset(center.x, unit * 0.77f),
                    androidx.compose.ui.geometry.Offset(center.x, unit * 0.91f), unit * 0.025f)
            }
            com.deadshot.ai.core.agent.AgentVisualEffect.DEFENSE_SHADOW -> {
                drawArc(Color(0xFF171923).copy(alpha = 0.62f * fade), orbit * 0.45f, 145f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.13f, unit * 0.13f),
                    size = androidx.compose.ui.geometry.Size(unit * 0.74f, unit * 0.74f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.035f))
                drawLine(presenceTint.copy(alpha = 0.58f * fade),
                    androidx.compose.ui.geometry.Offset(unit * 0.18f, unit * (0.30f + statePulse * 0.32f)),
                    androidx.compose.ui.geometry.Offset(unit * 0.82f, unit * (0.30f + statePulse * 0.32f)), unit * 0.012f)
            }
            com.deadshot.ai.core.agent.AgentVisualEffect.SYSTEM_ORBIT -> {
                drawArc(presenceTint.copy(alpha = 0.56f * fade), orbit * 0.6f, 250f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.10f, unit * 0.27f),
                    size = androidx.compose.ui.geometry.Size(unit * 0.80f, unit * 0.46f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.016f))
                drawArc(Color.White.copy(alpha = 0.32f * fade), -orbit * 0.8f, 250f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.27f, unit * 0.10f),
                    size = androidx.compose.ui.geometry.Size(unit * 0.46f, unit * 0.80f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f))
            }
        }
        for (index in 0 until animationSpec.particleCount) {
            val angle = Math.toRadians((orbit + index * (360f / animationSpec.particleCount)).toDouble())
            val dotCenter = androidx.compose.ui.geometry.Offset(
                center.x + kotlin.math.cos(angle).toFloat() * radius * 0.91f,
                center.y + kotlin.math.sin(angle).toFloat() * radius * 0.91f
            )
            val particleRadius = unit * (0.018f + ((index % 3) * 0.006f))
            drawCircle(presenceTint.copy(alpha = (0.48f + statePulse * 0.48f) * fade), radius = particleRadius, center = dotCenter)
            drawCircle(Color.White.copy(alpha = 0.26f * fade), radius = particleRadius * 0.36f, center = dotCenter)
        }
        // A moving scan arc gives each state a visible, continuous holographic signature.
        if (presence in setOf(AgentPresenceState.THINKING, AgentPresenceState.WORKING, AgentPresenceState.DELEGATING)) {
            drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(
                    listOf(Color.Transparent, presenceTint.copy(alpha = 0.92f * fade), Color.Transparent),
                    center
                ),
                startAngle = orbit * 1.35f,
                sweepAngle = 68f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(unit * 0.08f, unit * 0.08f),
                size = androidx.compose.ui.geometry.Size(unit * 0.84f, unit * 0.84f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.025f)
            )
        }

        // Male head, neck and shoulders. Per-agent armor/insignia details create six visual identities.
        drawRoundRect(
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.34f * fade), color.copy(alpha = 0.98f * fade), Color(0xFF101923).copy(alpha = 0.96f * fade)),
                start = androidx.compose.ui.geometry.Offset(unit * 0.18f, unit * 0.62f),
                end = androidx.compose.ui.geometry.Offset(unit * 0.82f, unit * 0.96f)
            ),
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.22f, unit * 0.66f),
            size = androidx.compose.ui.geometry.Size(unit * 0.56f, unit * 0.27f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(unit * 0.16f)
        )
        drawArc(Color.White.copy(alpha = 0.42f * fade), 195f, 150f, false,
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.25f, unit * 0.66f),
            size = androidx.compose.ui.geometry.Size(unit * 0.50f, unit * 0.22f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.014f))
        drawRoundRect(
            color.copy(alpha = 0.75f * fade),
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.37f, unit * 0.65f),
            size = androidx.compose.ui.geometry.Size(unit * 0.26f, unit * 0.11f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(unit * 0.04f)
        )
        drawRoundRect(
            faceColor.copy(alpha = fade),
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.43f, unit * 0.49f + headBob),
            size = androidx.compose.ui.geometry.Size(unit * 0.14f, unit * 0.20f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(unit * 0.035f)
        )
        drawOval(
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(Color(0xFFFFE0C6).copy(alpha = fade), faceColor.copy(alpha = fade), Color(0xFF9B6C5B).copy(alpha = 0.88f * fade)),
                start = androidx.compose.ui.geometry.Offset(unit * 0.30f, unit * 0.22f + headBob),
                end = androidx.compose.ui.geometry.Offset(unit * 0.70f, unit * 0.60f + headBob)
            ),
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.32f, unit * 0.19f + headBob),
            size = androidx.compose.ui.geometry.Size(unit * 0.36f, unit * 0.43f)
        )
        drawArc(
            hairColor.copy(alpha = fade),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = androidx.compose.ui.geometry.Offset(unit * 0.29f, unit * 0.12f + headBob),
            size = androidx.compose.ui.geometry.Size(unit * 0.42f, unit * 0.32f)
        )
        when (agent.id) {
            "nexa" -> {
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(unit * 0.60f, unit * 0.31f + headBob),
                    androidx.compose.ui.geometry.Size(unit * 0.12f, unit * 0.045f),
                    androidx.compose.ui.geometry.CornerRadius(unit * 0.02f))
            }
            "muse" -> {
                drawCircle(color, unit * 0.038f, androidx.compose.ui.geometry.Offset(center.x, unit * 0.22f + headBob))
                drawArc(color.copy(alpha = 0.9f), 210f, 120f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.26f, unit * 0.15f + headBob),
                    size = androidx.compose.ui.geometry.Size(unit * 0.48f, unit * 0.21f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.018f))
            }
            "pulse" -> {
                drawArc(color, 205f, 65f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.26f, unit * 0.37f + headBob),
                    size = androidx.compose.ui.geometry.Size(unit * 0.18f, unit * 0.10f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.02f))
                drawArc(color, -90f, 65f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.56f, unit * 0.37f + headBob),
                    size = androidx.compose.ui.geometry.Size(unit * 0.18f, unit * 0.10f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.02f))
            }
            "forge" -> {
                drawRoundRect(color.copy(alpha = 0.82f), androidx.compose.ui.geometry.Offset(unit * 0.31f, unit * 0.30f + headBob),
                    androidx.compose.ui.geometry.Size(unit * 0.38f, unit * 0.055f),
                    androidx.compose.ui.geometry.CornerRadius(unit * 0.02f))
            }
            "phantom" -> {
                drawRoundRect(Color(0xFF25212A).copy(alpha = 0.88f), androidx.compose.ui.geometry.Offset(unit * 0.34f, unit * 0.47f + headBob),
                    androidx.compose.ui.geometry.Size(unit * 0.32f, unit * 0.075f),
                    androidx.compose.ui.geometry.CornerRadius(unit * 0.025f))
                drawCircle(presenceTint, unit * 0.018f, androidx.compose.ui.geometry.Offset(unit * 0.39f, unit * 0.50f + headBob))
                drawCircle(presenceTint, unit * 0.018f, androidx.compose.ui.geometry.Offset(unit * 0.61f, unit * 0.50f + headBob))
            }
            "atlas" -> {
                drawArc(color, 205f, 130f, false,
                    topLeft = androidx.compose.ui.geometry.Offset(unit * 0.28f, unit * 0.06f + headBob),
                    size = androidx.compose.ui.geometry.Size(unit * 0.44f, unit * 0.25f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.035f))
                drawCircle(color, unit * 0.025f, androidx.compose.ui.geometry.Offset(center.x, unit * 0.065f + headBob))
            }
        }

        val eyeY = unit * 0.405f + headBob
        // Eye sockets, luminous iris highlights and expressive brows add facial depth.
        drawCircle(color.copy(alpha = 0.16f * fade), unit * 0.052f,
            androidx.compose.ui.geometry.Offset(unit * 0.43f, eyeY),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f))
        drawCircle(color.copy(alpha = 0.16f * fade), unit * 0.052f,
            androidx.compose.ui.geometry.Offset(unit * 0.57f, eyeY),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.012f))
        drawLine(hairColor.copy(alpha = 0.76f * fade), androidx.compose.ui.geometry.Offset(unit * 0.39f, eyeY - unit * 0.035f),
            androidx.compose.ui.geometry.Offset(unit * 0.465f, eyeY - unit * 0.045f), unit * 0.014f)
        drawLine(hairColor.copy(alpha = 0.76f * fade), androidx.compose.ui.geometry.Offset(unit * 0.535f, eyeY - unit * 0.045f),
            androidx.compose.ui.geometry.Offset(unit * 0.61f, eyeY - unit * 0.035f), unit * 0.014f)
        if (blinking) {
            drawLine(hairColor, androidx.compose.ui.geometry.Offset(unit * 0.405f, eyeY),
                androidx.compose.ui.geometry.Offset(unit * 0.455f, eyeY), unit * 0.018f)
            drawLine(hairColor, androidx.compose.ui.geometry.Offset(unit * 0.545f, eyeY),
                androidx.compose.ui.geometry.Offset(unit * 0.595f, eyeY), unit * 0.018f)
        } else {
            drawCircle(hairColor.copy(alpha = fade), unit * 0.014f,
                androidx.compose.ui.geometry.Offset(unit * 0.43f, eyeY))
            drawCircle(hairColor.copy(alpha = fade), unit * 0.014f,
                androidx.compose.ui.geometry.Offset(unit * 0.57f, eyeY))
            val gaze = (statePulse - 0.5f) * unit * 0.012f
            drawCircle(presenceTint.copy(alpha = 0.88f * fade), unit * 0.006f,
                androidx.compose.ui.geometry.Offset(unit * 0.43f + gaze, eyeY))
            drawCircle(presenceTint.copy(alpha = 0.88f * fade), unit * 0.006f,
                androidx.compose.ui.geometry.Offset(unit * 0.57f + gaze, eyeY))
        }
        // The mouth reacts to real TTS playback state; this is not phoneme-level lip-sync.
        val mouthWidth = unit * (if (presence == AgentPresenceState.SPEAKING) 0.065f + speakingPulse * 0.035f else 0.055f)
        val mouthHeight = unit * (if (presence == AgentPresenceState.SPEAKING) 0.012f + speakingPulse * 0.026f else 0.008f)
        if (agent.id != "phantom") {
            drawOval(
                hairColor.copy(alpha = fade),
                topLeft = androidx.compose.ui.geometry.Offset(center.x - mouthWidth / 2f, unit * 0.525f + headBob),
                size = androidx.compose.ui.geometry.Size(mouthWidth, mouthHeight)
            )
        }
        if (presence == AgentPresenceState.LISTENING) {
            drawArc(presenceTint, -55f, 110f, false,
                topLeft = androidx.compose.ui.geometry.Offset(unit * 0.10f, unit * 0.29f),
                size = androidx.compose.ui.geometry.Size(unit * 0.80f, unit * 0.36f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.025f))
        }
        if (presence == AgentPresenceState.THINKING || presence == AgentPresenceState.WORKING ||
            presence == AgentPresenceState.DELEGATING
        ) {
            val markerX = unit * (0.77f + frame.oscillation(1_100L) * 0.06f)
            drawCircle(presenceTint, unit * 0.035f, androidx.compose.ui.geometry.Offset(markerX, unit * 0.24f))
            drawCircle(presenceTint.copy(alpha = 0.55f), unit * 0.021f,
                androidx.compose.ui.geometry.Offset(markerX - unit * 0.07f, unit * 0.18f))
        }
        if (presence == AgentPresenceState.ERROR) {
            drawArc(presenceTint, 35f, 110f, false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * 0.035f))
        }
    }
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

