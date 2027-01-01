package com.deadshot.ai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deadshot.ai.core.agent.AgentBoardroomMode
import com.deadshot.ai.core.agent.AgentBoardroomSession
import com.deadshot.ai.core.agent.AgentBoardroomStatus
import com.deadshot.ai.core.agent.AgentPresenceState
import com.deadshot.ai.core.agent.PersonalAgentAnimationCatalog
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.core.agent.PersonalAgentMode
import com.deadshot.ai.core.agent.PersonalAgentProfile

@Composable
internal fun AgentPresenceStage(
    profile: PersonalAgentProfile,
    presence: AgentPresenceState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motionFrame by LocalMotionFrame.current
    val accent = Color(profile.avatarAccentArgb)
    val start = androidx.compose.runtime.remember(profile.id) { motionFrame.elapsedMillis }
    val progress = ((motionFrame.elapsedMillis - start).toFloat() / 720f).coerceIn(0f, 1f)
    val eased = 1f - (1f - progress) * (1f - progress)
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).graphicsLayer {
            alpha = 0.90f + eased * 0.10f
            scaleX = 0.96f + eased * 0.04f
            scaleY = 0.96f + eased * 0.04f
            translationY = (1f - eased) * 12f
        },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(82.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension * 0.46f
                    val spec = PersonalAgentAnimationCatalog.forAgent(profile.id)
                    val rotation = motionFrame.rotation(spec.orbitCycleMillis)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f), Color.Transparent),
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )
                    drawCircle(
                        accent.copy(alpha = 0.70f),
                        radius * (0.54f + motionFrame.oscillation(spec.idleCycleMillis) * 0.035f),
                        center,
                        style = Stroke(width = 2.2.dp.toPx())
                    )
                    drawArc(
                        accent,
                        rotation,
                        215f,
                        false,
                        topLeft = Offset(center.x - radius * 0.91f, center.y - radius * 0.91f),
                        size = androidx.compose.ui.geometry.Size(radius * 1.82f, radius * 1.82f),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    repeat(spec.particleCount) { index ->
                        val angle = Math.toRadians((rotation + index * (360f / spec.particleCount)).toDouble())
                        val point = Offset(
                            center.x + kotlin.math.cos(angle).toFloat() * radius * 0.90f,
                            center.y + kotlin.math.sin(angle).toFloat() * radius * 0.90f
                        )
                        drawCircle(accent.copy(alpha = 0.88f), 2.dp.toPx(), point)
                    }
                }
                Surface(Modifier.size(43.dp), shape = CircleShape, color = accent.copy(alpha = 0.92f)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(profile.avatarMonogram, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(profile.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(color = accent.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
                        Text(
                            if (profile.mode == PersonalAgentMode.NORMAL) "NORMAL" else "DARK",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }
                Text(profile.domain, style = MaterialTheme.typography.bodySmall)
                Text(
                    when (presence) {
                        AgentPresenceState.ENTERING -> "SUMMONING · উপস্থিত হচ্ছে"
                        AgentPresenceState.LISTENING -> "LISTENING · তোমার কথা শুনছে"
                        AgentPresenceState.THINKING -> "THINKING · বিশ্লেষণ করছে"
                        AgentPresenceState.SPEAKING -> "SPEAKING · কথা বলছে"
                        AgentPresenceState.WORKING -> "WORKING · registered skill চালাচ্ছে"
                        AgentPresenceState.DELEGATING -> "COORDINATING · কাজ সমন্বয় করছে"
                        AgentPresenceState.WAITING -> "WAITING · অনুমতি বা dependency প্রয়োজন"
                        AgentPresenceState.REPORTING -> "REPORTING · ফলাফল দিচ্ছে"
                        AgentPresenceState.SUCCESS -> "VERIFIED · কাজ যাচাই হয়েছে"
                        AgentPresenceState.ERROR -> "ERROR · ফলাফল যাচাই প্রয়োজন"
                        AgentPresenceState.EXITING -> "DISMISSING · বিদায় নিচ্ছে"
                        AgentPresenceState.IDLE -> "PRESENT · কথোপকথনের জন্য প্রস্তুত"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (presence == AgentPresenceState.ERROR) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.secondary
                )
                TextButton(onClick = onDismiss) { Text("DISMISS AGENT") }
            }
        }
    }
}

@Composable
internal fun PersonalAgentBoardroomStage(
    session: AgentBoardroomSession,
    onStop: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeId = session.activeAgentId
    val profiles = session.participantIds.mapNotNull { PersonalAgentCatalog.find(it) }
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("INTERACTIVE BOARDROOM", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(session.topic, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(session.status.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Text(
                when (session.mode) {
                    AgentBoardroomMode.NORMAL_ONLY -> "NORMAL BOARD · N1 / N2 / N3"
                    AgentBoardroomMode.DARK_ONLY -> "DARK BOARD · D1 / D2 / D3"
                    AgentBoardroomMode.MIXED -> "FULL BOARD · NORMAL 3 + DARK 3"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                profiles.forEach { profile ->
                    val accent = Color(profile.avatarAccentArgb)
                    val active = activeId == profile.id
                    Card(
                        modifier = Modifier.width(108.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (active) accent.copy(alpha = 0.19f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Surface(Modifier.size(37.dp), color = accent.copy(alpha = if (active) 0.96f else 0.55f), shape = CircleShape) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(profile.avatarMonogram, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(profile.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    active && session.activeAgentState == AgentPresenceState.SPEAKING -> "SPEAKING"
                                    active -> "THINKING"
                                    session.status == AgentBoardroomStatus.DISCUSSING -> "IN MEETING"
                                    else -> "PRESENT"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            session.turns.takeLast(6).forEach { turn ->
                val accent = PersonalAgentCatalog.find(turn.agentId)?.let { Color(it.avatarAccentArgb) }
                    ?: MaterialTheme.colorScheme.primary
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = 0.09f)) {
                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "ROUND ${turn.round} · ${turn.agentName} · ${if (turn.voiceStarted) "VOICE STARTED" else "TEXT / VOICE UNAVAILABLE"}",
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent
                        )
                        Text(turn.statement, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            session.chairpersonSummary?.takeIf { it.isNotBlank() }?.let {
                Text("MAIN BRAIN · CHAIRPERSON SUMMARY", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            session.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (session.status == AgentBoardroomStatus.DISCUSSING || session.status == AgentBoardroomStatus.SUMMARIZING) {
                    OutlinedButton(onClick = onStop) { Text("STOP MEETING") }
                } else {
                    TextButton(onClick = onHide) { Text("HIDE") }
                }
            }
        }
    }
}

@Composable
internal fun PersonalAgentGalleryScreen(
    vm: ChatViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeId by vm.activePersonalAgentId.collectAsStateWithLifecycle()
    val presence by vm.personalAgentPresenceStates.collectAsStateWithLifecycle()
    val profiles = vm.personalAgentProfiles()
    val activeProfile = profiles.firstOrNull { it.id == activeId }
    Column(modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "PERSONAL AGENT CENTER",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onClose) { Text("CLOSE") }
        }
        Text(
            "ছয়জন Core Agent backend-এ registered থাকে। এখানে summon করলে শুধু নির্বাচিত Agent-এর visual presence ও conversation সক্রিয় হয়।",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (activeProfile != null) {
            AgentPresenceStage(
                profile = activeProfile,
                presence = presence[activeProfile.id] ?: AgentPresenceState.IDLE,
                onDismiss = vm::dismissActivePersonalAgent
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item { Text("NORMAL TEAM · 3", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
            items(profiles.filter { it.mode == PersonalAgentMode.NORMAL }, key = { it.id }) { profile ->
                AgentGalleryCard(profile, activeId == profile.id, presence[profile.id] ?: AgentPresenceState.IDLE,
                    { vm.summonPersonalAgent(profile.id) }, vm::dismissActivePersonalAgent)
            }
            item { Text("DARK TEAM · 3", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge) }
            items(profiles.filter { it.mode == PersonalAgentMode.DARK }, key = { it.id }) { profile ->
                AgentGalleryCard(profile, activeId == profile.id, presence[profile.id] ?: AgentPresenceState.IDLE,
                    { vm.summonPersonalAgent(profile.id) }, vm::dismissActivePersonalAgent)
            }
        }
    }
}

@Composable
private fun AgentGalleryCard(
    profile: PersonalAgentProfile,
    active: Boolean,
    presence: AgentPresenceState,
    onSummon: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = Color(profile.avatarAccentArgb)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = if (active) accent.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceVariant
    )) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(Modifier.size(42.dp), color = accent, shape = CircleShape) {
                Box(contentAlignment = Alignment.Center) { Text(profile.avatarMonogram, color = Color.White, fontWeight = FontWeight.Bold) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(profile.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(profile.domain, style = MaterialTheme.typography.bodySmall)
                Text(if (active) presence.name else "DORMANT · BACKEND REGISTERED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (active) TextButton(onClick = onDismiss) { Text("DISMISS") }
            else Button(onClick = onSummon) { Text("SUMMON") }
        }
    }
}
