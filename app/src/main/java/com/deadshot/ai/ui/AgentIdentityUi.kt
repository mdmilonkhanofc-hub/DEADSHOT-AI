package com.deadshot.ai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.core.agent.PersonalAgentProfile

/**
 * Compact procedural avatar renderer. Every profile receives its own stable asset
 * identity, accent and geometric signature; the renderer avoids heavyweight image
 * decoding and remains suitable for low-memory Android devices.
 */
@Composable
internal fun AgentAvatar(
    profile: PersonalAgentProfile,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    val accent = Color(profile.avatarAccentArgb)
    Surface(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "${profile.displayName} agent avatar" },
        shape = CircleShape,
        color = Color(0xFF101A27),
        tonalElevation = 2.dp
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size * 0.88f)) {
                val radius = this.size.minDimension / 2f
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(accent.copy(alpha = 0.10f), radius * 0.96f, center)
                drawCircle(
                    accent.copy(alpha = 0.72f),
                    radius * 0.88f,
                    center,
                    style = Stroke(width = radius * 0.045f)
                )
                val inner = radius * 0.36f
                when (profile.id) {
                    "nexa" -> {
                        val hex = Path().apply {
                            moveTo(center.x, center.y - inner)
                            lineTo(center.x + inner * 0.86f, center.y - inner * 0.5f)
                            lineTo(center.x + inner * 0.86f, center.y + inner * 0.5f)
                            lineTo(center.x, center.y + inner)
                            lineTo(center.x - inner * 0.86f, center.y + inner * 0.5f)
                            lineTo(center.x - inner * 0.86f, center.y - inner * 0.5f)
                            close()
                        }
                        drawPath(hex, accent, style = Stroke(width = radius * 0.075f))
                        drawCircle(accent, radius * 0.07f, center)
                    }
                    "muse" -> {
                        val diamond = Path().apply {
                            moveTo(center.x, center.y - inner)
                            lineTo(center.x + inner * 0.72f, center.y)
                            lineTo(center.x, center.y + inner)
                            lineTo(center.x - inner * 0.72f, center.y)
                            close()
                        }
                        drawPath(diamond, accent, style = Stroke(width = radius * 0.075f))
                        drawCircle(accent.copy(alpha = 0.9f), radius * 0.10f, center)
                    }
                    "pulse" -> {
                        drawCircle(accent, inner, center, style = Stroke(width = radius * 0.07f))
                        drawArc(
                            color = accent.copy(alpha = 0.92f),
                            startAngle = 205f,
                            sweepAngle = 130f,
                            useCenter = false,
                            topLeft = Offset(center.x - inner * 0.72f, center.y - inner * 0.72f),
                            size = Size(inner * 1.44f, inner * 1.44f),
                            style = Stroke(width = radius * 0.08f)
                        )
                        drawLine(accent, Offset(center.x - inner, center.y), Offset(center.x - inner * 0.35f, center.y), radius * 0.06f)
                        drawLine(accent, Offset(center.x - inner * 0.35f, center.y), Offset(center.x - inner * 0.08f, center.y - inner * 0.42f), radius * 0.06f)
                        drawLine(accent, Offset(center.x - inner * 0.08f, center.y - inner * 0.42f), Offset(center.x + inner * 0.16f, center.y + inner * 0.35f), radius * 0.06f)
                        drawLine(accent, Offset(center.x + inner * 0.16f, center.y + inner * 0.35f), Offset(center.x + inner, center.y), radius * 0.06f)
                    }
                    "forge" -> {
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(center.x - inner * 0.78f, center.y - inner * 0.78f),
                            size = Size(inner * 1.56f, inner * 1.56f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * 0.08f),
                            style = Stroke(width = radius * 0.075f)
                        )
                        drawLine(accent, Offset(center.x - inner, center.y), Offset(center.x - inner * 0.52f, center.y), radius * 0.07f)
                        drawLine(accent, Offset(center.x + inner * 0.52f, center.y), Offset(center.x + inner, center.y), radius * 0.07f)
                        drawCircle(accent, radius * 0.11f, center)
                    }
                    "phantom" -> {
                        val shield = Path().apply {
                            moveTo(center.x, center.y - inner)
                            lineTo(center.x + inner * 0.78f, center.y - inner * 0.58f)
                            lineTo(center.x + inner * 0.62f, center.y + inner * 0.45f)
                            lineTo(center.x, center.y + inner)
                            lineTo(center.x - inner * 0.62f, center.y + inner * 0.45f)
                            lineTo(center.x - inner * 0.78f, center.y - inner * 0.58f)
                            close()
                        }
                        drawPath(shield, accent, style = Stroke(width = radius * 0.075f))
                        drawLine(accent, Offset(center.x - inner * 0.34f, center.y), Offset(center.x + inner * 0.34f, center.y), radius * 0.06f)
                    }
                    else -> {
                        rotate(32f, center) {
                            drawOval(
                                color = accent.copy(alpha = 0.95f),
                                topLeft = Offset(center.x - inner, center.y - inner * 0.43f),
                                size = Size(inner * 2f, inner * 0.86f),
                                style = Stroke(width = radius * 0.075f)
                            )
                        }
                        rotate(-32f, center) {
                            drawOval(
                                color = accent.copy(alpha = 0.68f),
                                topLeft = Offset(center.x - inner, center.y - inner * 0.43f),
                                size = Size(inner * 2f, inner * 0.86f),
                                style = Stroke(width = radius * 0.055f)
                            )
                        }
                        drawCircle(accent, radius * 0.09f, center)
                    }
                }
            }
            Text(
                profile.avatarMonogram,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

/** Long-press Orb surface: system diagnostics plus the six-agent roster. */
@Composable
internal fun OrbControlSurface(
    onDismiss: () -> Unit,
    onOpenSystem: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 430.dp)
                .heightIn(max = 620.dp)
                .semantics { contentDescription = "Orb system controls and agent roster" }
                .testTag("orb-control-surface"),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("DEADSHOT CONTROL CORE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("System & Agent Roster", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Orb-এর নিয়ন্ত্রণ এখানেই থাকবে। Fullboard এবং আলাদা Browser screen নেই।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onOpenSystem,
                    modifier = Modifier.fillMaxWidth().testTag("orb-system-settings")
                ) {
                    Text("System settings & diagnostics")
                }
                Divider()
                Text("AGENT ROSTER", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .testTag("orb-agent-roster"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(PersonalAgentCatalog.all, key = { it.id }) { profile ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))
                                .padding(10.dp)
                                .testTag("agent-roster-${profile.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AgentAvatar(profile = profile, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(profile.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    profile.domain,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                profile.voiceCharacterId,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}
