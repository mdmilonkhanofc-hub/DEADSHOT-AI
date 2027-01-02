package com.deadshot.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deadshot.ai.core.audio.AudioPipelineDiagnostics
import com.deadshot.ai.core.audio.AudioPipelineStageSnapshot
import com.deadshot.ai.core.audio.AudioPipelineStatus

/** Shows observed runtime stage outcomes, not a simulated "voice ready" badge. */
@Composable
fun AudioPipelineDiagnosticsCard(modifier: Modifier = Modifier) {
    val stages by AudioPipelineDiagnostics.state.collectAsStateWithLifecycle()
    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("VOICE PIPELINE DIAGNOSTICS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "This panel reports actual local voice subsystem events. It never stores audio, transcript text or credentials.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (stages.isEmpty()) {
                Text(
                    "No voice pipeline diagnostic event has been recorded in this process. Refresh the voice settings or start a verified local session to collect status.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                stages.forEach { stage ->
                    AudioPipelineDiagnosticRow(stage)
                }
            }
        }
    }
}

@Composable
private fun AudioPipelineDiagnosticRow(stage: AudioPipelineStageSnapshot) {
    val color = when (stage.status) {
        AudioPipelineStatus.FAILED -> MaterialTheme.colorScheme.error
        AudioPipelineStatus.UNAVAILABLE -> MaterialTheme.colorScheme.tertiary
        AudioPipelineStatus.SUCCEEDED, AudioPipelineStatus.READY -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stage.stage.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stage.status.name,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
        Text(stage.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        stage.durationMs?.let {
            Text("$it ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Divider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
