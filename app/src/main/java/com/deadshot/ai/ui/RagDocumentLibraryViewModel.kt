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
import com.deadshot.ai.core.memory.MultilingualE5EmbeddingModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RagDocumentLibraryUiState(
    val documents: List<RagDocumentSummary> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
    val remoteSemanticEmbeddingConsentGranted: Boolean = false,
    val semanticIndexedChunkCount: Int = 0,
    val localSemanticModelInstalled: Boolean = false,
    val localSemanticModelReady: Boolean = false
)

/** Owner-directed, local-only document import/index lifecycle. */
class RagDocumentLibraryViewModel(
    context: Context,
    private val index: EncryptedRagDocumentIndex,
    private val semanticRagRetriever: SemanticRagRetriever? = null,
    private val remoteEmbeddingConsentStore: RemoteEmbeddingConsentStore? = null,
    private val localEmbeddingModel: MultilingualE5EmbeddingModel? = null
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
                val localInstalled = localEmbeddingModel?.isInstalled == true
                val localReady = localEmbeddingModel?.isReady == true
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    remoteSemanticEmbeddingConsentGranted = consent,
                    semanticIndexedChunkCount = vectorCount,
                    localSemanticModelInstalled = localInstalled,
                    localSemanticModelReady = localReady,
                    message = if (documents.isEmpty()) {
                        "No documents indexed. Import a file to make its extracted text available to local retrieval."
                    } else if (localInstalled) {
                        "Encrypted RAG refreshed. On-device multilingual-E5 semantic retrieval is available; " +
                            vectorCount + " encrypted vector chunk(s) are indexed. No cloud transfer is required."
                    } else if (consent) {
                        "Encrypted RAG refreshed. Gemini semantic retrieval is enabled by explicit owner consent; " +
                            vectorCount + " encrypted vector chunk(s) are indexed."
                    } else {
                        "Encrypted RAG refreshed. Local BM25 remains active. Install local E5 for on-device semantic search; Gemini transfer is off."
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
                val localAvailable = localEmbeddingModel?.isInstalled == true
                val remoteApproved = remoteEmbeddingConsentStore?.isGranted() == true
                if ((localAvailable || remoteApproved) && semanticRagRetriever != null) {
                    val wasLocalReady = localEmbeddingModel?.isReady == true
                    try {
                        val indexed = semanticRagRetriever.indexDocument(summary.id)
                        message += " Generated " + indexed + " semantic vector chunk(s) using " +
                            (if (localAvailable) "on-device E5." else "owner-approved remote Gemini embeddings.")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (semanticFailure: Exception) {
                        message += " Semantic indexing did not complete; BM25 remains available: " +
                            (semanticFailure.message ?: semanticFailure.javaClass.simpleName).take(160)
                    } finally {
                        if (localAvailable && !wasLocalReady) runCatching { localEmbeddingModel?.unload() }
                    }
                } else {
                    message += " Semantic indexing is off; the document stayed local and BM25 is available."
                }
                val documents = index.list()
                val vectorCount = runCatching { semanticRagRetriever?.indexedChunkCount() ?: 0 }.getOrDefault(0)
                mutableState.value = mutableState.value.copy(
                    documents = documents,
                    busy = false,
                    semanticIndexedChunkCount = vectorCount,
                    remoteSemanticEmbeddingConsentGranted = remoteEmbeddingConsentStore?.isGranted() == true,
                    localSemanticModelInstalled = localEmbeddingModel?.isInstalled == true,
                    localSemanticModelReady = localEmbeddingModel?.isReady == true,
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
                    "Owner consent saved. If local E5 is not installed, selected document chunks and search queries may now be sent to Gemini for dense embeddings."
                } else {
                    "Remote embedding consent revoked. No new chunks or queries will be sent to Gemini; installed local E5 remains available."
                }
            )
        } catch (failure: Exception) {
            mutableState.value = mutableState.value.copy(
                message = "Could not update encrypted embedding consent: " +
                    (failure.message ?: failure.javaClass.simpleName).take(200)
            )
        }
    }

    private suspend fun reindexAllMissingDocuments(): Int {
        val retriever = semanticRagRetriever ?: return 0
        var indexed = 0
        repeat(MAX_REINDEX_BATCHES) {
            val batch = retriever.reindexMissing(limit = REINDEX_BATCH_SIZE)
            indexed += batch
            if (batch == 0) return indexed
        }
        return indexed
    }

    fun buildSemanticIndex() {
        if (mutableState.value.busy) return
        val localAvailable = localEmbeddingModel?.isInstalled == true
        val remoteApproved = remoteEmbeddingConsentStore?.isGranted() == true
        if (!localAvailable && !remoteApproved) {
            mutableState.value = mutableState.value.copy(
                message = "Install the local multilingual-E5 model or explicitly approve remote Gemini embeddings before building semantic vectors."
            )
            return
        }
        val retriever = semanticRagRetriever ?: return
        viewModelScope.launch {
            val wasLocalReady = localEmbeddingModel?.isReady == true
            mutableState.value = mutableState.value.copy(busy = true, message = "Generating encrypted semantic vectors… local E5 is preferred; Gemini is used only with explicit consent.")
            try {
                if (localAvailable && !wasLocalReady) localEmbeddingModel?.load()
                val indexed = reindexAllMissingDocuments()
                val count = retriever.indexedChunkCount()
                mutableState.value = mutableState.value.copy(
                    documents = index.list(),
                    semanticIndexedChunkCount = count,
                    busy = false,
                    localSemanticModelInstalled = localEmbeddingModel?.isInstalled == true,
                    localSemanticModelReady = localEmbeddingModel?.isReady == true,
                    message = if (retriever.lastSemanticIssue.isNullOrBlank()) {
                        "Semantic indexing complete: " + indexed + " document(s) updated and " + count + " encrypted vector chunk(s) available using " +
                            (if (localAvailable) "local E5." else "owner-approved Gemini.")
                    } else {
                        "Indexed " + indexed + " document(s); remaining semantic work: " +
                            retriever.lastSemanticIssue!!.take(180) + ". BM25 fallback remains active."
                    }
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    localSemanticModelReady = localEmbeddingModel?.isReady == true,
                    message = "Semantic indexing cancelled; existing BM25 and encrypted vectors remain available."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    localSemanticModelReady = localEmbeddingModel?.isReady == true,
                    message = "Semantic indexing failed; BM25 fallback remains available: " +
                        (failure.message ?: failure.javaClass.simpleName).take(220)
                )
            } finally {
                if (localAvailable && !wasLocalReady) runCatching { localEmbeddingModel?.unload() }
                mutableState.value = mutableState.value.copy(
                    localSemanticModelInstalled = localEmbeddingModel?.isInstalled == true,
                    localSemanticModelReady = localEmbeddingModel?.isReady == true
                )
            }
        }
    }

    fun installLocalSemanticModel() {
        if (mutableState.value.busy) return
        val model = localEmbeddingModel
        if (model == null) {
            mutableState.value = mutableState.value.copy(
                message = "Local multilingual-E5 model installer is not configured."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                busy = true,
                message = "Downloading the pinned multilingual-E5 ONNX model and tokenizer. Files stay in app-private storage."
            )
            try {
                model.install()
                model.load()
                val indexed = reindexAllMissingDocuments()
                val count = semanticRagRetriever?.indexedChunkCount() ?: 0
                mutableState.value = mutableState.value.copy(
                    documents = index.list(),
                    semanticIndexedChunkCount = count,
                    localSemanticModelInstalled = model.isInstalled,
                    localSemanticModelReady = true,
                    busy = false,
                    message = "Local multilingual-E5 installed, SHA-256 verified and loaded. Indexed " +
                        indexed + " document(s) into " + count + " encrypted semantic vector chunk(s). No cloud transfer was used."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    localSemanticModelInstalled = model.isInstalled,
                    localSemanticModelReady = model.isReady,
                    message = "Local semantic model installation cancelled. Existing BM25 and encrypted vectors remain available."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    localSemanticModelInstalled = model.isInstalled,
                    localSemanticModelReady = model.isReady,
                    message = "Local E5 installation/load failed: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240) +
                        ". BM25 remains available; no cloud fallback was attempted."
                )
            } finally {
                if (model.isReady) runCatching { model.unload() }
            }
            mutableState.value = mutableState.value.copy(
                localSemanticModelInstalled = model.isInstalled,
                localSemanticModelReady = model.isReady
            )
        }
    }

    fun delete(documentId: String) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                // Remove stale embeddings first. If the authoritative document/graph
                // transaction then fails, BM25 remains available and missing vectors can be rebuilt.
                semanticRagRetriever?.deleteDocument(documentId)
                val removed = index.delete(documentId)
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
                // Clear semantic vectors before deleting authoritative documents and graph
                // facts. A failed source-store transaction can then be repaired by reindexing.
                semanticRagRetriever?.deleteAll()
                index.deleteAll()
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

    private companion object {
        const val REINDEX_BATCH_SIZE = 80
        const val MAX_REINDEX_BATCHES = 64
    }
}
