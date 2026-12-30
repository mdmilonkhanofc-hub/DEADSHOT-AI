package com.deadshot.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deadshot.ai.di.AppContainer
import com.deadshot.ai.core.agent.AgentPresenceState
import com.deadshot.ai.core.agent.PersonalAgentMemoryTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Six one-to-one agent workspaces backed by separate Keystore-encrypted memory partitions. */
@Composable
fun PersonalAgentCenterScreen(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val directory = container.personalAgentDirectory
    val runtime = container.personalAgentConversationRuntime
    val presenceByAgent by runtime.presenceStates.collectAsStateWithLifecycle()
    val metricsByAgent by runtime.performanceMetrics.collectAsStateWithLifecycle()
    var selectedAgentId by rememberSaveable { mutableStateOf<String?>(null) }
    var showingBoardroom by rememberSaveable { mutableStateOf(false) }
    var turns by remember { mutableStateOf<List<PersonalAgentMemoryTurn>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var speakReplies by rememberSaveable { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("") }

    val selectedAgent = selectedAgentId?.let(directory::findAgent)
    val selectedPresence = selectedAgentId?.let { presenceByAgent[it] } ?: AgentPresenceState.IDLE
    val selectedMetrics = selectedAgentId?.let { metricsByAgent[it] }

    DisposableEffect(runtime) {
        onDispose { runtime.dismiss() }
    }

    suspend fun refreshTranscript(agentId: String) {
        turns = withContext(Dispatchers.IO) {
            container.personalAgentMemoryStore.partition(agentId).recent()
        }
    }

    LaunchedEffect(selectedAgentId) {
        val agentId = selectedAgentId
        if (agentId != null && directory.findAgent(agentId) != null) {
            try {
                refreshTranscript(agentId)
                statusMessage = "Private encrypted conversation loaded."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Private agent memory could not be opened."
            }
        } else {
            turns = emptyList()
        }
    }

    BackHandler(enabled = showingBoardroom) {
        container.personalAgentBoardroomRuntime.stop()
        showingBoardroom = false
    }

    if (showingBoardroom) {
        PersonalAgentBoardroomScreen(
            runtime = container.personalAgentBoardroomRuntime,
            directory = directory,
            onBack = { showingBoardroom = false },
            modifier = modifier
        )
        return
    }

    BackHandler(enabled = selectedAgent != null) {
        runtime.dismiss()
        selectedAgentId = null
        draft = ""
        errorMessage = ""
        statusMessage = ""
    }

    if (selectedAgent == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { showingBoardroom = true }, modifier = Modifier.fillMaxWidth()) {
                Text("OPEN PERSONAL AGENT BOARDROOM")
            }
            PersonalAgentWorkspaceScreen(
            directory = directory,
            onDirectCommand = { agentId, command ->
                selectedAgentId = agentId
                errorMessage = ""
                statusMessage = "Sending a private message to the selected agent…"
                busy = true
                scope.launch {
                    try {
                        runtime.send(agentId, command, speakReply = speakReplies)
                        refreshTranscript(agentId)
                        statusMessage = "Agent response saved in its encrypted memory partition."
                    } catch (failure: Exception) {
                        errorMessage = failure.message ?: "Agent request failed."
                        runCatching { refreshTranscript(agentId) }
                    } finally {
                        busy = false
                    }
                }
            },
            onOpenConversation = { agentId ->
                selectedAgentId = agentId
                draft = ""
                errorMessage = ""
                statusMessage = ""
            },
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        val agent = selectedAgent
        val listState = rememberLazyListState()
        LaunchedEffect(turns.size) {
            if (turns.isNotEmpty()) listState.animateScrollToItem(turns.lastIndex)
        }

        Column(
            modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        runtime.dismiss()
                        selectedAgentId = null
                        draft = ""
                        errorMessage = ""
                        statusMessage = ""
                    },
                    enabled = !busy
                ) { Text("BACK TO AGENTS") }
                Text(
                    if (agent.mode.name == "DARK") "DARK TEAM" else "NORMAL TEAM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AgentPortraitAvatar(
                        agent = agent,
                        speaking = selectedPresence == AgentPresenceState.SPEAKING,
                        dimension = 64,
                        presence = selectedPresence
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(agent.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(agent.domain, style = MaterialTheme.typography.bodySmall)
                        Text(
                            selectedPresence.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selectedPresence == AgentPresenceState.ERROR) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            selectedMetrics?.let { metrics ->
                Text(
                    "Requests ${metrics.requestsReceived} · Verified tasks ${metrics.independentlyVerifiedTasks} · " +
                        "Waiting/blocked ${metrics.blockedOrApprovalTasks} · Failed ${metrics.failedRequests} · " +
                        "Average ${metrics.averageResponseLatencyMillis} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (turns.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text(
                                "এখানে ${agent.displayName}-এর সঙ্গে তোমার ব্যক্তিগত কথোপকথন থাকবে। প্রশ্ন, আলোচনা বা অনুমোদিত কাজের নির্দেশ পাঠাও।",
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                items(turns, key = { it.id }) { turn ->
                    val owner = turn.role == "owner"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (owner) Arrangement.End else Arrangement.Start
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(if (owner) 0.88f else 0.96f),
                            colors = CardDefaults.cardColors(
                                containerColor = if (owner) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    if (owner) "YOU · OWNER" else agent.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(turn.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            if (statusMessage.isNotBlank()) {
                Text(statusMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (errorMessage.isNotBlank()) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Speak replies", style = MaterialTheme.typography.labelMedium)
                Switch(
                    checked = speakReplies,
                    onCheckedChange = { speakReplies = it },
                    enabled = !busy
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                label = { Text("Message or task for ${agent.displayName}") },
                placeholder = { Text("বাংলা, Banglish বা English-এ লিখো…") },
                minLines = 2,
                maxLines = 4
            )
            Text(
                text = "Message length: " + draft.length + " / 4,000 characters" +
                    if (draft.length > 4_000) " — shorten the message before sending." else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (draft.length > 4_000) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    val message = draft.trim()
                    val agentId = agent.id
                    if (message.isNotBlank() && message.length <= 4_000 && !busy) {
                        draft = ""
                        errorMessage = ""
                        statusMessage = "Agent is processing your request…"
                        busy = true
                        scope.launch {
                            try {
                                runtime.send(agentId, message, speakReply = speakReplies)
                                refreshTranscript(agentId)
                                statusMessage = "Response saved to the private encrypted conversation."
                            } catch (failure: Exception) {
                                errorMessage = failure.message ?: "Agent request failed."
                                runCatching { refreshTranscript(agentId) }
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                enabled = !busy && draft.isNotBlank() && draft.length <= 4_000,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (busy) "WORKING…" else "SEND TO ${agent.displayName}")
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
