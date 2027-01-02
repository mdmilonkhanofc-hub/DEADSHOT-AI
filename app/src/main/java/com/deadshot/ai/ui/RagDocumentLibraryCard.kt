package com.deadshot.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.core.memory.RagDocumentSummary

@Composable
fun RagDocumentLibraryCard(
    state: RagDocumentLibraryUiState,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<RagDocumentSummary?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("LOCAL DOCUMENT KNOWLEDGE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Documents are imported only after you select them. Extracted text and chunks are encrypted with Android Keystore-backed AES-GCM and stay on this device. Excerpts are attached only to Local Brain requests; cloud providers do not receive imported documents automatically. Retrieval currently uses BM25 lexical search; no embedding model is configured.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onImport, enabled = !state.busy) { Text("Import document") }
                OutlinedButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh") }
                if (state.busy) {
                    Spacer(Modifier.width(2.dp))
                    CircularProgressIndicator(Modifier.width(22.dp), strokeWidth = 2.dp)
                }
            }
            if (state.documents.isEmpty()) {
                Text(
                    "No indexed documents. Import PDF, DOCX, XLSX, PPTX, CSV, TXT or Markdown.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Text(
                    "${state.documents.size} encrypted document(s) · source-indexed retrieval",
                    style = MaterialTheme.typography.labelMedium
                )
                state.documents.take(12).forEach { document ->
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(document.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    document.sourceName + " · " + document.mimeType,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${document.chunkCount} chunks · SHA-256 " + document.contentSha256.take(16) + "…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Scope: " + document.scope.name +
                                        (document.scopeId?.let { " · $it" } ?: "") +
                                        (document.tags.takeIf { it.isNotEmpty() }?.let { " · tags: " + it.sorted().joinToString(", ") } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                enabled = !state.busy,
                                onClick = { pendingDelete = document }
                            ) { Text("Delete") }
                        }
                        androidx.compose.material3.Divider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                if (state.documents.size > 12) {
                    Text(
                        "Showing 12 of ${state.documents.size} documents. All indexed documents remain searchable.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    enabled = !state.busy,
                    onClick = { confirmDeleteAll = true }
                ) { Text("Delete all indexed documents") }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    pendingDelete?.let { document ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete indexed document?") },
            text = {
                Text(
                    "“${document.title}” and its encrypted chunks will be removed from local retrieval. The original file in Downloads or your provider is not deleted."
                )
            },
            confirmButton = {
                Button(
                    enabled = !state.busy,
                    onClick = {
                        onDelete(document.id)
                        pendingDelete = null
                    }
                ) { Text("Delete index entry") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Clear local document index?") },
            text = {
                Text("All imported document text, chunk records and retrieval provenance in DEADSHOT's encrypted RAG index will be deleted. Original files will remain untouched.")
            },
            confirmButton = {
                Button(
                    enabled = !state.busy,
                    onClick = {
                        onDeleteAll()
                        confirmDeleteAll = false
                    }
                ) { Text("Delete all indexed data") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") }
            }
        )
    }
}
