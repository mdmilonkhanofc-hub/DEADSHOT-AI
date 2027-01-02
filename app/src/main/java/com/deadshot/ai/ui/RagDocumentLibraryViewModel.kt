package com.deadshot.ai.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.memory.EncryptedRagDocumentIndex
import com.deadshot.ai.core.memory.RagDocumentImportService
import com.deadshot.ai.core.memory.RagDocumentSummary
import com.deadshot.ai.core.memory.RagDocumentScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RagDocumentLibraryUiState(
    val documents: List<RagDocumentSummary> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

/** Owner-directed, local-only document import/index lifecycle. */
class RagDocumentLibraryViewModel(
    context: Context,
    private val index: EncryptedRagDocumentIndex
) : ViewModel() {
    private val importer = RagDocumentImportService(context.applicationContext, index)
    private val mutableState = MutableStateFlow(RagDocumentLibraryUiState())
    val state = mutableState.asStateFlow()

    init { refresh() }

    fun refresh() {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val documents = index.list()
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    message = if (documents.isEmpty()) {
                        "No documents indexed. Import a file to make its extracted text available to local retrieval."
                    } else {
                        "Encrypted document index refreshed. Retrieval currently uses local BM25 lexical ranking."
                    }
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(busy = false, message = "Document index refresh cancelled.")
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Could not read encrypted document index: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

    fun importDocument(
        uri: Uri,
        scope: RagDocumentScope = RagDocumentScope.OWNER,
        scopeId: String? = null,
        tags: Set<String> = emptySet()
    ) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = "Importing and indexing the selected document locally…")
            try {
                val summary = importer.importDocument(uri, scope, scopeId, tags)
                val documents = index.list()
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    message = "Imported “${summary.title}” into the encrypted local RAG index (${summary.chunkCount} chunks)."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Document import cancelled. Any temporary cache file was removed."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Document import failed: " +
                        (failure.message ?: failure.javaClass.simpleName).take(300)
                )
            }
        }
    }

    fun delete(documentId: String) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val removed = index.delete(documentId)
                mutableState.value = mutableState.value.copy(
                    documents = index.list(),
                    busy = false,
                    message = if (removed) "Document and its encrypted retrieval chunks were deleted."
                    else "Document was already absent from the index."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(busy = false, message = "Document deletion cancelled.")
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Document deletion failed: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

    fun deleteAll() {
        if (mutableState.value.busy || mutableState.value.documents.isEmpty()) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                index.deleteAll()
                mutableState.value = mutableState.value.copy(
                    documents = emptyList(),
                    busy = false,
                    message = "All indexed document records and chunks were deleted."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(busy = false, message = "Clear-all cancelled.")
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Could not clear the encrypted document index: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

}
