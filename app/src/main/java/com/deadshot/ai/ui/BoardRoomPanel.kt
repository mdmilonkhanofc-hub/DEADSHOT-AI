package com.deadshot.ai.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.deadshot.ai.core.board.BoardMemberState
import com.deadshot.ai.core.board.BoardMeetingController
import com.deadshot.ai.core.board.BoardMeetingSession
import com.deadshot.ai.core.board.BoardMeetingStatus
import com.deadshot.ai.core.board.BoardTeamId
import com.deadshot.ai.core.board.BoardNoteType
import com.deadshot.ai.core.character.AssistantCharacterMode
import com.deadshot.ai.core.character.CharacterPresentationCatalog

@Composable
internal fun BoardRoomPanel(
    vm: ChatViewModel,
    sessions: List<BoardMeetingSession>,
    characterMode: AssistantCharacterMode
) {
    var selectedTeam by rememberSaveable(characterMode) {
        mutableStateOf(if (characterMode == AssistantCharacterMode.DARK) BoardTeamId.DARK else BoardTeamId.NORMAL)
    }
    var topic by rememberSaveable { mutableStateOf("") }
    var evidenceIdsText by rememberSaveable { mutableStateOf("") }
    var additionalEvidenceIdsText by rememberSaveable { mutableStateOf("") }
    var ownerQuestion by rememberSaveable { mutableStateOf("") }
    var minutesDraft by rememberSaveable { mutableStateOf("") }
    var noteDraft by rememberSaveable { mutableStateOf("") }
    val motionIntensity = LocalMotionIntensity.current
    val current = sessions
        .filter { it.status in setOf(BoardMeetingStatus.CREATED, BoardMeetingStatus.ACTIVE, BoardMeetingStatus.PAUSED) }
        .maxByOrNull { it.updatedAtEpochMillis }
    val lastFinalized = sessions
        .filter { it.status == BoardMeetingStatus.ENDED && !it.minutes.isNullOrBlank() }
        .maxByOrNull { it.updatedAtEpochMillis }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("AGENT BOARD ROOM", modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "আপনি Owner seat-এ · তিনজন specialist member",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    if (current == null) "READY" else current.status.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            if (current == null) {
                lastFinalized?.let { previous ->
                    Text("LAST VERIFIED BOARD MINUTES", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(
                        previous.topic + " · " + previous.teamId.name + " · " +
                            (previous.verification?.summary ?: "Independent verification details unavailable."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(previous.minutes.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Evidence IDs: " + previous.verification?.evidenceIds?.joinToString(", ").orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { selectedTeam = BoardTeamId.NORMAL },
                        enabled = selectedTeam != BoardTeamId.NORMAL
                    ) { Text("Normal Board") }
                    TextButton(
                        onClick = { selectedTeam = BoardTeamId.DARK },
                        enabled = selectedTeam != BoardTeamId.DARK
                    ) { Text("Dark Board") }
                }
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it.take(500) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Board Meeting-এর বিষয়") },
                    placeholder = { Text("কাজের লক্ষ্য বা প্রশ্ন লিখুন") },
                    minLines = 2,
                    maxLines = 4
                )
                OutlinedTextField(
                    value = evidenceIdsText,
                    onValueChange = { evidenceIdsText = it.take(800) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Owner-verified evidence IDs (optional)") },
                    placeholder = { Text("Creator Research থেকে VERIFIED claim ID, comma দিয়ে আলাদা করুন") },
                    minLines = 1,
                    maxLines = 2
                )
                Text(
                    "শুধু আগে Owner VERIFIED করা source claim ID গ্রহণ করা হবে। অজানা বা project-ambiguous ID দিলে meeting শুরু হবে না।",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        val evidenceIds = evidenceIdsText.split(Regex("[,\\s]+"))
                            .map(String::trim)
                            .filter(String::isNotBlank)
                            .distinct()
                        vm.startBoardMeeting(selectedTeam, topic, evidenceIds)
                    },
                    enabled = topic.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (selectedTeam == BoardTeamId.DARK) "Start Dark Board" else "Start Normal Board")
                }
            } else {
                Text(current.topic, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (current.teamId == BoardTeamId.DARK) "DARK TEAM · D1 / D2 / D3" else "NORMAL TEAM · N1 / N2 / N3",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "OWNER-VERIFIED SOURCES: " + current.availableEvidenceIds.joinToString(", ").ifBlank { "none attached" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (current.status == BoardMeetingStatus.ACTIVE || current.status == BoardMeetingStatus.PAUSED) {
                    OutlinedTextField(
                        value = additionalEvidenceIdsText,
                        onValueChange = { additionalEvidenceIdsText = it.take(800) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Attach more verified source IDs") },
                        placeholder = { Text("Creator Research VERIFIED claim IDs") },
                        singleLine = true
                    )
                    TextButton(
                        enabled = additionalEvidenceIdsText.isNotBlank(),
                        onClick = {
                            val evidenceIds = additionalEvidenceIdsText.split(Regex("[,\\s]+"))
                                .map { it.trim() }
                                .filter { it.isNotBlank() }
                                .distinct()
                            vm.attachBoardEvidence(current.id, evidenceIds)
                            additionalEvidenceIdsText = ""
                        }
                    ) { Text("Attach owner-verified sources") }
                }
                current.verification?.let { receipt ->
                    Text(
                        (if (receipt.passed) "INDEPENDENT VERIFIER · PASSED" else "INDEPENDENT VERIFIER · NOT PASSED") +
                            " — " + receipt.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (receipt.passed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "YOU · OWNER",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                val members = vm.boardMembers(current.teamId)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    members.forEach { member ->
                        val presentation = CharacterPresentationCatalog.forId(member.profile.characterId)
                        val state = current.memberStates[member.profile.characterId] ?: BoardMemberState.IDLE
                        BoardMemberCard(
                            modifier = Modifier.weight(1f),
                            name = presentation.displayNameEn,
                            role = presentation.roleBn,
                            characterId = member.profile.characterId,
                            monogram = presentation.monogram,
                            accent = Color(presentation.accentArgb),
                            skillSummary = member.roles.joinToString { it.skillId },
                            state = state
                        )
                    }
                }
                BoardSpeechPlaybackIndicator(isSpeaking = current.activeSpeakerId != null)
                val liveCaption = current.activeSpeakerId?.let { speakerId ->
                    current.turns.lastOrNull { it.speakerId == speakerId }
                }
                liveCaption?.let { turn ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = "Live spoken caption from ${turn.characterId}, role ${turn.roleId.orEmpty()}: ${turn.text.take(1_800)}"
                        }
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "LIVE CAPTION · ${turn.characterId} · ${turn.roleId.orEmpty()}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(turn.text.take(1_800), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Text("MEETING AGENDA · DISCUSSION ORDER", modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    current.agenda.forEachIndexed { index, item ->
                        val stage = when {
                            item.id in current.completedAgendaItemIds -> "COMPLETED"
                            item.id == current.activeAgendaItemId -> "ACTIVE"
                            else -> "UP NEXT"
                        }
                        Surface(
                            color = if (stage == "ACTIVE") MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    "${index + 1}. $stage · ${item.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    item.objective,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (current.status) {
                        BoardMeetingStatus.ACTIVE -> TextButton(onClick = { vm.pauseBoardMeeting(current.id) }) { Text("Pause") }
                        BoardMeetingStatus.PAUSED -> TextButton(onClick = { vm.resumeBoardMeeting(current.id) }) { Text("Resume") }
                        else -> Unit
                    }
                    TextButton(onClick = { vm.stopBoardMeeting(current.id) }) { Text("Stop Meeting") }
                }
                Text("MEETING TRANSCRIPT", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 230.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    current.turns.takeLast(24).forEach { turn ->
                        val speaker = if (turn.kind.name == "OWNER") "YOU · OWNER" else {
                            CharacterPresentationCatalog.forId(turn.characterId).displayNameEn
                        }
                        Surface(
                            color = if (turn.kind.name == "OWNER") MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(speaker, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                turn.roleId?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary) }
                                Text(turn.text, style = MaterialTheme.typography.bodySmall)
                                turn.executionStatus?.let {
                                    Text(
                                        "ENGINE · " + it.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (current.turns.isEmpty()) {
                        Text("Member-রা এখনো কোনো result দেয়নি।", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (current.decisions.isNotEmpty() || current.disagreements.isNotEmpty() || current.unresolvedItems.isNotEmpty()) {
                    Text("WORKING NOTES · NOT VERIFIED MINUTES", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    current.decisions.forEach { note ->
                        Text("DECISION PROPOSAL · $note", style = MaterialTheme.typography.bodySmall)
                    }
                    current.disagreements.forEach { note ->
                        Text("DISSENT · $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    current.unresolvedItems.forEach { note ->
                        Text("OPEN ITEM · $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (current.status == BoardMeetingStatus.ACTIVE || current.status == BoardMeetingStatus.PAUSED) {
                    Text("OWNER NOTES · DECISION / DISSENT / OPEN ITEM", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it.take(800) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Owner note") },
                        placeholder = { Text("যে সিদ্ধান্ত, আপত্তি বা অসম্পূর্ণ কাজ Board record-এ রাখতে চান") },
                        minLines = 2,
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            enabled = noteDraft.isNotBlank(),
                            onClick = {
                                vm.recordBoardNote(current.id, noteDraft, BoardNoteType.DECISION)
                                noteDraft = ""
                            }
                        ) { Text("Decision") }
                        TextButton(
                            enabled = noteDraft.isNotBlank(),
                            onClick = {
                                vm.recordBoardNote(current.id, noteDraft, BoardNoteType.DISSENT)
                                noteDraft = ""
                            }
                        ) { Text("Dissent") }
                        TextButton(
                            enabled = noteDraft.isNotBlank(),
                            onClick = {
                                vm.recordBoardNote(current.id, noteDraft, BoardNoteType.OPEN_ITEM)
                                noteDraft = ""
                            }
                        ) { Text("Open item") }
                    }
                    Text("VERIFIER-GATED MINUTES", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = minutesDraft,
                        onValueChange = { minutesDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Draft meeting minutes") },
                        placeholder = { Text("প্রস্তাবিত সিদ্ধান্ত, dissent ও open item লিখুন") },
                        minLines = 3,
                        maxLines = 6,
                        isError = minutesDraft.length > BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS
                    )
                    Text(
                        "${minutesDraft.length}/${BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS} characters",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (minutesDraft.length > BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (minutesDraft.length > BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS) {
                        Text(
                            "Draft minutes exceed the verifier's complete-review limit. Shorten the text; it will not be truncated automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Button(
                        onClick = { vm.verifyAndFinishBoardMeeting(current.id, minutesDraft) },
                        enabled = minutesDraft.isNotBlank() &&
                            minutesDraft.length <= BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS &&
                            current.availableEvidenceIds.isNotEmpty() &&
                            current.turns.any { it.evidenceIds.isNotEmpty() } &&
                            current.activeAgendaItemId == null &&
                            current.completedAgendaItemIds.size == current.agenda.size,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Verify evidence & finalize minutes") }
                    if (current.availableEvidenceIds.isEmpty() || current.turns.none { it.evidenceIds.isNotEmpty() }) {
                        Text(
                            "Finalization locked: attach owner-verified evidence and ensure member turns cite those exact IDs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (current.activeAgendaItemId != null ||
                        current.completedAgendaItemIds.size != current.agenda.size
                    ) {
                        Text(
                            "Finalization locked: complete each agenda checkpoint through an owner-directed Board round.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (current.status == BoardMeetingStatus.ACTIVE) {
                    OutlinedTextField(
                        value = ownerQuestion,
                        onValueChange = { ownerQuestion = it.take(8_000) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("আপনার প্রশ্ন / নির্দেশ") },
                        placeholder = { Text("যে member-কে প্রশ্ন করতে চান, role উল্লেখ করতে পারেন") },
                        minLines = 2,
                        maxLines = 4
                    )
                    Button(
                        onClick = {
                            vm.askBoardQuestion(current.id, ownerQuestion)
                            ownerQuestion = ""
                        },
                        enabled = ownerQuestion.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send to Board") }
                }
                Text(
                    "Avatar highlight শুধু matching TTS playback event চলার সময় সক্রিয় হয়। Monogram হলো artwork না থাকা অবস্থার fallback.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * A playback-synchronised status pulse, not a microphone or measured audio-level
 * waveform. It animates only while the host reports an actual TTS speaker.
 */
@Composable
private fun BoardSpeechPlaybackIndicator(isSpeaking: Boolean) {
    val frame = if (isSpeaking) LocalMotionFrame.current.value else MotionFrame()
    val color = if (isSpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val contentLabel = if (isSpeaking) {
        "Text to speech playback active. Animated status pulse; not measured audio amplitude."
    } else {
        "Text to speech playback idle."
    }
    Canvas(
        Modifier.fillMaxWidth().heightIn(min = 22.dp).semantics {
            contentDescription = contentLabel
            stateDescription = if (isSpeaking) "Playback active" else "Playback idle"
        }
    ) {
        val barCount = 9
        val gap = size.width * 0.018f
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        repeat(barCount) { index ->
            val normalized = if (isSpeaking) {
                0.18f + frame.oscillation(720L, index * 0.82) * 0.82f
            } else {
                0.18f
            }
            val barHeight = size.height * normalized
            val x = index * (barWidth + gap)
            drawRoundRect(
                color = color.copy(alpha = if (isSpeaking) 0.82f else 0.28f),
                topLeft = Offset(x, (size.height - barHeight) / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
    Text(
        if (isSpeaking) "TTS PLAYBACK · ACTIVE" else "TTS PLAYBACK · IDLE",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun BoardMemberAvatar(
    characterId: String,
    monogram: String,
    accent: Color,
    speaking: Boolean
) {
    val motionIntensity = LocalMotionIntensity.current
    val avatarForeground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f)
    val aura by animateColorAsState(
        targetValue = if (speaking) accent.copy(alpha = 0.34f) else accent.copy(alpha = 0.08f),
        animationSpec = if (motionIntensity <= 0.12f) snap() else tween(durationMillis = 220),
        label = "board-avatar-aura"
    )
    Box(
        Modifier.size(50.dp).semantics(mergeDescendants = true) {
            contentDescription = "$characterId avatar"
            stateDescription = if (speaking) "Speaking" else "Not speaking"
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension * 0.43f
            val white = avatarForeground
            val stroke = (if (speaking) 2.6f else 1.7f).dp.toPx()
            drawCircle(aura, radius, center)
            drawCircle(accent, radius * 0.80f, center, style = Stroke(stroke))
            // Shared head/shoulder silhouette with role-specific visual emblems.
            drawCircle(white, radius * 0.17f, Offset(center.x, center.y - radius * 0.23f))
            drawRoundRect(
                white,
                topLeft = Offset(center.x - radius * 0.40f, center.y + radius * 0.02f),
                size = androidx.compose.ui.geometry.Size(radius * 0.80f, radius * 0.52f),
                cornerRadius = CornerRadius(radius * 0.24f)
            )
            when (characterId) {
                "normal_n1" -> {
                    // Evidence notebook: indexed lines and a source marker.
                    drawRoundRect(accent, Offset(center.x - radius * 0.62f, center.y + radius * 0.10f),
                        androidx.compose.ui.geometry.Size(radius * 0.24f, radius * 0.34f), CornerRadius(radius * 0.04f))
                    repeat(3) { index ->
                        val y = center.y + radius * (0.17f + index * 0.08f)
                        drawLine(white, Offset(center.x - radius * 0.57f, y), Offset(center.x - radius * 0.45f, y), stroke * 0.55f)
                    }
                }
                "normal_n2" -> {
                    // Engineering cog: precision ring and cardinal teeth.
                    val gear = Offset(center.x + radius * 0.53f, center.y - radius * 0.48f)
                    drawCircle(accent, radius * 0.17f, gear, style = Stroke(stroke))
                    drawCircle(white, radius * 0.05f, gear)
                    drawLine(accent, Offset(gear.x, gear.y - radius * 0.27f), Offset(gear.x, gear.y - radius * 0.17f), stroke)
                    drawLine(accent, Offset(gear.x, gear.y + radius * 0.17f), Offset(gear.x, gear.y + radius * 0.27f), stroke)
                    drawLine(accent, Offset(gear.x - radius * 0.27f, gear.y), Offset(gear.x - radius * 0.17f, gear.y), stroke)
                    drawLine(accent, Offset(gear.x + radius * 0.17f, gear.y), Offset(gear.x + radius * 0.27f, gear.y), stroke)
                }
                "normal_n3" -> {
                    // Publishing headset: separate ear cups and a microphone stem.
                    drawCircle(accent, radius * 0.14f, Offset(center.x - radius * 0.47f, center.y - radius * 0.05f), style = Stroke(stroke * 1.2f))
                    drawCircle(accent, radius * 0.14f, Offset(center.x + radius * 0.47f, center.y - radius * 0.05f), style = Stroke(stroke * 1.2f))
                    drawLine(accent, Offset(center.x + radius * 0.47f, center.y + radius * 0.08f),
                        Offset(center.x + radius * 0.27f, center.y + radius * 0.25f), stroke)
                }
                "dark_d1" -> {
                    // Cyber shield: bounded perimeter with a signal point.
                    val top = Offset(center.x, center.y - radius * 0.63f)
                    val left = Offset(center.x - radius * 0.25f, center.y - radius * 0.45f)
                    val right = Offset(center.x + radius * 0.25f, center.y - radius * 0.45f)
                    val bottom = Offset(center.x, center.y - radius * 0.10f)
                    drawLine(accent, top, left, stroke)
                    drawLine(accent, top, right, stroke)
                    drawLine(accent, left, bottom, stroke)
                    drawLine(accent, right, bottom, stroke)
                    drawCircle(white, radius * 0.06f, Offset(center.x, center.y - radius * 0.36f))
                }
                "dark_d2" -> {
                    // Security lock: shackle and squared body.
                    val lockTop = center.y + radius * 0.20f
                    drawCircle(accent, radius * 0.16f, Offset(center.x, lockTop), style = Stroke(stroke))
                    drawRoundRect(accent, Offset(center.x - radius * 0.24f, lockTop),
                        androidx.compose.ui.geometry.Size(radius * 0.48f, radius * 0.31f), CornerRadius(radius * 0.05f))
                    drawCircle(white, radius * 0.045f, Offset(center.x, lockTop + radius * 0.13f))
                }
                "dark_d3" -> {
                    // Forensics magnifier: inspectable evidence lens and handle.
                    val lens = Offset(center.x + radius * 0.42f, center.y + radius * 0.30f)
                    drawCircle(accent, radius * 0.21f, lens, style = Stroke(stroke * 1.2f))
                    drawLine(accent, Offset(lens.x + radius * 0.14f, lens.y + radius * 0.14f),
                        Offset(lens.x + radius * 0.34f, lens.y + radius * 0.34f), stroke * 1.5f)
                }
                else -> Unit
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomEnd),
            color = accent,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = androidx.compose.foundation.shape.CircleShape
        ) {
            Text(
                monogram,
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp
            )
        }
    }
}

@Composable
private fun BoardMemberCard(
    modifier: Modifier,
    name: String,
    role: String,
    characterId: String,
    monogram: String,
    accent: Color,
    skillSummary: String,
    state: BoardMemberState
) {
    val speaking = state == BoardMemberState.SPEAKING
    val motionIntensity = LocalMotionIntensity.current
    val stateLabel = when (state) {
        BoardMemberState.SPEAKING -> "SPEAKING"
        BoardMemberState.THINKING -> "THINKING"
        BoardMemberState.LISTENING -> "LISTENING"
        BoardMemberState.CHALLENGING -> "CHALLENGING"
        BoardMemberState.AGREEING -> "AGREEING"
        BoardMemberState.DISAGREEING -> "DISSENT"
        BoardMemberState.WAITING_APPROVAL -> "APPROVAL"
        BoardMemberState.VERIFYING -> "VERIFYING"
        BoardMemberState.RESULT_READY -> "RESULT READY"
        BoardMemberState.BLOCKED -> "BLOCKED"
        BoardMemberState.FAILED -> "FAILED"
        BoardMemberState.PAUSED -> "PAUSED"
        BoardMemberState.IDLE -> "IDLE"
    }
    val target = when {
        speaking -> accent.copy(alpha = 0.30f)
        state == BoardMemberState.BLOCKED || state == BoardMemberState.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val background by animateColorAsState(
        target,
        animationSpec = if (motionIntensity <= 0.12f) snap() else tween(durationMillis = 240),
        label = "board-member-state"
    )
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$name, $role, $skillSummary"
            stateDescription = stateLabel
        },
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = BorderStroke(
            if (speaking) 2.dp else 1.dp,
            if (speaking) accent else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            BoardMemberAvatar(
                characterId = characterId,
                monogram = monogram,
                accent = accent,
                speaking = speaking
            )
            Text(name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                skillSummary.take(72),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            Text(
                stateLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (speaking) accent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
