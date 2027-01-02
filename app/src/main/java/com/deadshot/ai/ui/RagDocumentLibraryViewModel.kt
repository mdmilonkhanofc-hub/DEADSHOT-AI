package com.deadshot.ai.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.memory.EncryptedRagDocumentIndex
import com.deadshot.ai.core.memory.RagDocumentImportService
import com.deadshot.ai.core.memory.RagDocumentSummary
import com.deadshot.ai.core.memory.RagDocumentScope
import com.deadshot.ai.core.memory.RemoteEmbeddingConsentStore
import com.deadshot.ai.core.memory.SemanticRagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RagDocumentLibraryUiState(
    val documents: List<RagDocumentSummary> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
    val remoteSemanticEmbeddingConsentGranted: Boolean = false,
    val semanticIndexedChunkCount: Int = 0
)

/** Owner-directed, local-only document import/index lifecycle. */
class RagDocumentLibraryViewModel(
    context: Context,
    private val index: EncryptedRagDocumentIndex,
    private val semanticRagRetriever: SemanticRagRetriever? = null,
    private val remoteEmbeddingConsentStore: RemoteEmbeddingConsentStore? = null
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
                val consent = runCatching { remoteEmbeddingConsentStore?.isGranted() == true }.getOrDefault(false)
                val vectorCount = runCatching { semanticRagRetriever?.indexedChunkCount() ?: 0 }.getOrDefault(0)
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    remoteSemanticEmbeddingConsentGranted = consent,
                    semanticIndexedChunkCount = vectorCount,
                    message = if (documents.isEmpty()) {
                        "No documents indexed. Import a file to make its extracted text available to local retrieval."
                    } else if (consent) {
                        "Encrypted RAG refreshed. Hybrid BM25 + semantic retrieval is enabled; " +
                            vectorCount + " encrypted vector chunk(s) are indexed."
                    } else {
                        "Encrypted RAG refreshed. Local BM25 remains active. Remote semantic embeddings are disabled until owner consent."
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
                var message = "Imported “${summary.title}” into the encrypted local RAG index (${summary.chunkCount} chunks)."
                if (remoteEmbeddingConsentStore?.isGranted() == true && semanticRagRetriever != null) {
                    try {
                        val indexed = semanticRagRetriever.indexDocument(summary.id)
                        message += " Generated " + indexed + " semantic vector chunk(s)."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (semanticFailure: Exception) {
                        message += " Semantic indexing did not complete; BM25 remains available: " +
                            (semanticFailure.message ?: semanticFailure.javaClass.simpleName).take(160)
                    }
                } else {
                    message += " Semantic transfer is off; the document stayed local and BM25 is available."
                }
                val documents = index.list()
                val vectorCount = runCatching { semanticRagRetriever?.indexedChunkCount() ?: 0 }.getOrDefault(0)
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    semanticIndexedChunkCount = vectorCount,
                    remoteSemanticEmbeddingConsentGranted = remoteEmbeddingConsentStore?.isGranted() == true,
                    message = message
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

    fun setRemoteSemanticEmbeddingConsent(enabled: Boolean) {
        val store = remoteEmbeddingConsentStore ?: return
        try {
            store.setGranted(enabled)
            mutableState.value = mutableState.value.copy(
                remoteSemanticEmbeddingConsentGranted = enabled,
                message = if (enabled) {
                    "Owner consent saved. Selected document chunks and search queries may now be sent to Gemini for dense embeddings."
                } else {
                    "Remote embedding consent revoked. No new chunks or queries will be sent; existing encrypted vectors remain stored."
                }
            )
        } catch (failure: Exception) {
            mutableState.value = mutableState.value.copy(
                message = "Could not update encrypted embedding consent: " +
                    (failure.message ?: failure.javaClass.simpleName).take(200)
            )
        }
    }

    fun buildSemanticIndex() {
        if (mutableState.value.busy) return
        if (remoteEmbeddingConsentStore?.isGranted() != true) {
            mutableState.value = mutableState.value.copy(
                message = "Enable explicit remote embedding consent before generating semantic vectors."
            )
            return
        }
        val retriever = semanticRagRetriever ?: return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = "Generating encrypted semantic vectors for imported documents…")
            try {
                val indexed = retriever.reindexMissing(limit = 80)
                val count = retriever.indexedChunkCount()
                mutableState.value = mutableState.value.copy(
                    documents = index.list(),
                    semanticIndexedChunkCount = count,
                    busy = false,
                    message = if (retriever.lastSemanticIssue.isNullOrBlank()) {
                        "Semantic vector indexing complete: " + indexed + " document(s) updated and " + count + " encrypted vector chunk(s) available."
                    } else {
                        "Indexed " + indexed + " document(s); remaining semantic work: " +
                            retriever.lastSemanticIssue!!.take(180) + ". BM25 fallback remains active."
                    }
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Semantic indexing cancelled; existing BM25 and encrypted vectors remain available."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Semantic indexing failed; BM25 fallback remains available: " +
                        (failure.message ?: failure.javaClass.simpleName).take(220)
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
                semanticRagRetriever?.deleteDocument(documentId)
                val vectorCount = runCatching { semanticRagRetriever?.indexedChunkCount() ?: 0 }.getOrDefault(0)
                mutableState.value = mutableState.value.copy(
                    documents = index.list(),
                    semanticIndexedChunkCount = vectorCount,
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
                semanticRagRetriever?.deleteAll()
                mutableState.value = mutableState.value.copy(
                    documents = emptyList(),
                    semanticIndexedChunkCount = 0,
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
