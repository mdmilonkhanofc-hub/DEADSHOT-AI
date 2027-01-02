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
import androidx.compose.material3.Checkbox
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
import com.deadshot.ai.core.memory.RagDocumentScope

@Composable
fun RagDocumentLibraryCard(
    state: RagDocumentLibraryUiState,
    onImport: (RagDocumentScope, String?, Set<String>) -> Unit,
    onRefresh: () -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
    onRemoteSemanticConsentChange: (Boolean) -> Unit,
    onBuildSemanticIndex: () -> Unit,
    onInstallLocalSemanticModel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<RagDocumentSummary?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var selectedScopeName by remember { mutableStateOf(RagDocumentScope.OWNER.name) }
    var scopeMenuExpanded by remember { mutableStateOf(false) }
    var scopeIdDraft by remember { mutableStateOf("") }
    var tagsDraft by remember { mutableStateOf("") }
    val selectedScope = RagDocumentScope.valueOf(selectedScopeName)

    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("LOCAL DOCUMENT KNOWLEDGE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Imported text, Knowledge Graph facts and dense vectors are encrypted on this device. Local E5 keeps document chunks and queries on-device. Gemini is an optional alternative and sends selected text only after explicit owner consent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(
                    checked = state.remoteSemanticEmbeddingConsentGranted,
                    onCheckedChange = onRemoteSemanticConsentChange,
                    enabled = !state.busy
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Allow remote Gemini embeddings", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Explicitly authorizes transfer of imported chunks and search queries for semantic retrieval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Local multilingual-E5: " + if (state.localSemanticModelInstalled) "installed" else "not installed",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        if (state.localSemanticModelReady) "Model session loaded; inference stays on-device."
                        else if (state.localSemanticModelInstalled) "Verified model is installed and loads on demand."
                        else "Optional 235 MB ONNX model; owner-triggered download with SHA-256 verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onInstallLocalSemanticModel,
                    enabled = !state.busy
                ) {
                    Text(if (state.localSemanticModelInstalled) "Load / re-index local E5" else "Install local E5")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "Encrypted vector chunks: " + state.semanticIndexedChunkCount,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onBuildSemanticIndex,
                    enabled = !state.busy && (state.localSemanticModelInstalled || state.remoteSemanticEmbeddingConsentGranted)
                ) { Text("Build / repair vectors") }
            }
            Text("Import destination", style = MaterialTheme.typography.labelLarge)
            androidx.compose.foundation.layout.Box {
                OutlinedButton(onClick = { scopeMenuExpanded = true }, enabled = !state.busy) {
                    Text(selectedScope.name + " scope")
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = scopeMenuExpanded,
                    onDismissRequest = { scopeMenuExpanded = false }
                ) {
                    RagDocumentScope.entries.forEach { scope ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(scope.name.lowercase().replaceFirstChar(Char::uppercase)) },
                            onClick = {
                                selectedScopeName = scope.name
                                scopeMenuExpanded = false
                                if (scope == RagDocumentScope.OWNER) scopeIdDraft = ""
                            }
                        )
                    }
                }
            }
            if (selectedScope != RagDocumentScope.OWNER) {
                androidx.compose.material3.OutlinedTextField(
                    value = scopeIdDraft,
                    onValueChange = { scopeIdDraft = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (selectedScope == RagDocumentScope.PROJECT) "Project ID" else "Agent ID") },
                    supportingText = { Text("Use a stable ID; documents are visible only in this exact scope.") }
                )
            }
            androidx.compose.material3.OutlinedTextField(
                value = tagsDraft,
                onValueChange = { tagsDraft = it.take(400) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Tags (comma-separated, optional)") }
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val scopeId = if (selectedScope == RagDocumentScope.OWNER) null else scopeIdDraft.trim()
                        val tags = tagsDraft.split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                        onImport(selectedScope, scopeId, tags)
                    },
                    enabled = !state.busy && (
                        selectedScope == RagDocumentScope.OWNER ||
                            scopeIdDraft.trim().matches(Regex("[A-Za-z0-9._:-]{1,120}"))
                        )
                ) { Text("Import document") }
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
