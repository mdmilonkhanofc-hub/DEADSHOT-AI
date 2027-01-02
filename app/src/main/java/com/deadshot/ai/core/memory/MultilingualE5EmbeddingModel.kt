package com.deadshot.ai.core.memory

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions
import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.deadshot.ai.core.mcp.McpOAuthPinnedConnectionBuilder
import com.deadshot.ai.core.network.PublicInternetHostPolicy
import com.sentencepiece.Model
import com.sentencepiece.ResultBuilderImpl
import com.sentencepiece.Scoring
import com.sentencepiece.SentencePieceAlgorithm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * On-device multilingual-e5-small inference. Model artifacts are downloaded only
 * after owner action, pinned to immutable Hugging Face revisions, SHA-256 checked,
 * kept in no-backup app storage and never sent to a cloud provider.
 *
 * The 235 MB ONNX model is not bundled in the APK. It is an optional local feature.
 */
class MultilingualE5EmbeddingModel(context: Context) : TextEmbeddingProvider, AutoCloseable {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.noBackupFilesDir, "models/multilingual-e5-small")
    private val modelFile = File(modelDirectory, "model_O4.onnx")
    private val tokenizerFile = File(modelDirectory, "sentencepiece.bpe.model")
    private val modelMutex = Mutex()
    private val inferenceMutex = Mutex()
    @Volatile private var session: OrtSession? = null
    @Volatile private var tokenizer: Model? = null
    @Volatile private var sessionOptions: SessionOptions? = null
    @Volatile private var ready = false

    override val modelId: String get() = MODEL_ID
    override val dimensions: Int get() = EMBEDDING_DIMENSIONS
    val isInstalled: Boolean
        get() = modelFile.isFile && tokenizerFile.isFile &&
            modelFile.length() in MIN_MODEL_BYTES..MAX_MODEL_BYTES &&
            tokenizerFile.length() == TOKENIZER_BYTES
    val isReady: Boolean get() = ready

    suspend fun install(
        onProgress: ((artifact: String, downloadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ) = inferenceMutex.withLock {
        withContext(Dispatchers.IO) {
            modelMutex.withLock {
                check(modelDirectory.isDirectory || modelDirectory.mkdirs()) {
                "Local semantic model storage could not be created."
            }
            val modelMissing = !verifiedFile(modelFile, MODEL_SHA256, MIN_MODEL_BYTES, MAX_MODEL_BYTES)
            val tokenizerMissing = !verifiedFile(tokenizerFile, TOKENIZER_SHA256, TOKENIZER_BYTES, TOKENIZER_BYTES)
            if (!modelMissing && !tokenizerMissing) return@withLock
            val missingBytes = (if (modelMissing) MODEL_RESERVE_BYTES else 0L) +
                (if (tokenizerMissing) TOKENIZER_BYTES else 0L)
            val available = StatFs(modelDirectory.absolutePath).availableBytes
            require(available >= missingBytes + STORAGE_RESERVE_BYTES) {
                "Insufficient free storage for the semantic model while preserving the device reserve."
            }
            if (tokenizerMissing) {
                downloadVerified(
                    url = TOKENIZER_URL,
                    destination = tokenizerFile,
                    expectedSha256 = TOKENIZER_SHA256,
                    minBytes = TOKENIZER_BYTES,
                    maxBytes = TOKENIZER_BYTES,
                    artifactName = "SentencePiece tokenizer",
                    onProgress = onProgress
                )
            }
            if (modelMissing) {
                downloadVerified(
                    url = MODEL_URL,
                    destination = modelFile,
                    expectedSha256 = MODEL_SHA256,
                    minBytes = MIN_MODEL_BYTES,
                    maxBytes = MAX_MODEL_BYTES,
                    artifactName = "multilingual-e5-small ONNX model",
                    onProgress = onProgress
                )
            }
                check(verifiedFile(modelFile, MODEL_SHA256, MIN_MODEL_BYTES, MAX_MODEL_BYTES))
                check(verifiedFile(tokenizerFile, TOKENIZER_SHA256, TOKENIZER_BYTES, TOKENIZER_BYTES))
            }
        }
    }

    suspend fun load(): Boolean = inferenceMutex.withLock { loadWithInferenceLock() }

    private suspend fun loadWithInferenceLock(): Boolean = withContext(Dispatchers.IO) {
        modelMutex.withLock {
            if (ready && session != null && tokenizer != null) return@withLock true
            require(isInstalled) {
                "The semantic embedding model is not installed. Download it from Local Knowledge settings first."
            }
            require(
                verifiedFile(modelFile, MODEL_SHA256, MIN_MODEL_BYTES, MAX_MODEL_BYTES) &&
                    verifiedFile(tokenizerFile, TOKENIZER_SHA256, TOKENIZER_BYTES, TOKENIZER_BYTES)
            ) { "The installed semantic model or tokenizer failed SHA-256 verification." }
            val memory = appContext.getSystemService(ActivityManager::class.java)
                ?: error("Android memory service is unavailable.")
            val snapshot = ActivityManager.MemoryInfo().also(memory::getMemoryInfo)
            require(!snapshot.lowMemory && snapshot.availMem >= MIN_AVAILABLE_RAM_BYTES) {
                "Not enough available RAM to load multilingual-e5-small safely. Free memory and retry."
            }

            val loadedTokenizer = Model.parseFrom(tokenizerFile.toPath())
            val options = SessionOptions()
            val loadedSession = try {
                options.setIntraOpNumThreads(INTRA_OP_THREADS)
                options.setInterOpNumThreads(1)
                options.setOptimizationLevel(SessionOptions.OptLevel.ALL_OPT)
                OrtEnvironment.getEnvironment().createSession(modelFile.absolutePath, options)
            } catch (failure: Throwable) {
                options.close()
                throw failure
            }
            val inputs = loadedSession.inputNames
            require("input_ids" in inputs && "attention_mask" in inputs) {
                loadedSession.close()
                "The installed ONNX model does not expose the expected input_ids and attention_mask tensors."
            }
            require(loadedSession.outputNames.isNotEmpty()) {
                loadedSession.close()
                "The installed ONNX model has no output tensors."
            }
            session?.close()
            sessionOptions?.close()
            session = loadedSession
            sessionOptions = options
            tokenizer = loadedTokenizer
            ready = true
            true
        }
    }

    override suspend fun embed(text: String, task: EmbeddingTask): FloatArray = withContext(Dispatchers.Default) {
        require(text.isNotBlank() && text.length <= MAX_INPUT_CHARS) {
            "Embedding input is empty or exceeds the local model budget."
        }
        inferenceMutex.withLock {
            if (!ready) loadWithInferenceLock()
            val model = requireNotNull(tokenizer) { "SentencePiece tokenizer is not loaded." }
            val activeSession = requireNotNull(session) { "ONNX embedding session is not loaded." }
            val prefix = if (task == EmbeddingTask.RETRIEVAL_QUERY) "query: " else "passage: "
            val tokenIds = encodePreservingCase(model, prefix + text)
            require(tokenIds.size in 2..MAX_SEQUENCE_TOKENS) {
                "The SentencePiece tokenizer returned an invalid sequence length."
            }
            val ids = tokenIds.map(Int::toLong).toLongArray()
            val mask = LongArray(ids.size) { 1L }
            val env = OrtEnvironment.getEnvironment()
            val tensors = linkedMapOf<String, OnnxTensor>()
            try {
                tensors["input_ids"] = OnnxTensor.createTensor(
                    env, directLongBuffer(ids), longArrayOf(1L, ids.size.toLong())
                )
                tensors["attention_mask"] = OnnxTensor.createTensor(
                    env, directLongBuffer(mask), longArrayOf(1L, mask.size.toLong())
                )
                if ("token_type_ids" in activeSession.inputNames) {
                    val types = LongArray(ids.size)
                    tensors["token_type_ids"] = OnnxTensor.createTensor(
                        env, directLongBuffer(types), longArrayOf(1L, types.size.toLong())
                    )
                }
                activeSession.run(tensors).use { result ->
                    val output = result.get(0).value as? Array<*>
                        ?: error("ONNX embedding output is not a tensor batch.")
                    val batch = output.firstOrNull() as? Array<*>
                        ?: error("ONNX embedding output has an invalid batch shape.")
                    require(batch.size == ids.size) {
                        "ONNX output sequence length does not match the tokenizer input."
                    }
                    val hidden = batch.map { row ->
                        (row as? FloatArray) ?: error("ONNX hidden-state row is not Float32.")
                    }
                    require(hidden.isNotEmpty() && hidden.all { it.size == EMBEDDING_DIMENSIONS }) {
                        "ONNX hidden-state dimensions differ from the pinned multilingual-e5-small model."
                    }
                    val vector = FloatArray(EMBEDDING_DIMENSIONS)
                    // E5 retrieval uses attention-mask mean pooling followed by L2 normalization.
                    hidden.forEach { row ->
                        for (dimension in row.indices) vector[dimension] += row[dimension]
                    }
                    val divisor = mask.sum().toFloat().coerceAtLeast(1f)
                    for (dimension in vector.indices) vector[dimension] /= divisor
                    val norm = kotlin.math.sqrt(vector.sumOf { it.toDouble() * it.toDouble() }).toFloat()
                    require(norm.isFinite() && norm > 1e-12f) {
                        "ONNX embedding output has an invalid norm."
                    }
                    for (dimension in vector.indices) {
                        vector[dimension] /= norm
                        require(vector[dimension].isFinite()) { "ONNX embedding contains a non-finite value." }
                    }
                    vector
                }
            } finally {
                tensors.values.forEach { runCatching { it.close() } }
            }
        }
    }

    /** Serialize teardown with inference so native ONNX sessions are never closed mid-run. */
    suspend fun unload() = inferenceMutex.withLock {
        withContext(Dispatchers.IO) {
            modelMutex.withLock { closeNativeResources() }
        }
    }

    /** Best-effort synchronous cleanup; busy sessions are left for the serialized suspend path. */
    override fun close() {
        if (!inferenceMutex.tryLock()) return
        try {
            if (!modelMutex.tryLock()) return
            try {
                closeNativeResources()
            } finally {
                modelMutex.unlock()
            }
        } finally {
            inferenceMutex.unlock()
        }
    }

    private fun closeNativeResources() {
        ready = false
        tokenizer = null
        session?.let { runCatching { it.close() } }
        session = null
        sessionOptions?.let { runCatching { it.close() } }
        sessionOptions = null
    }

    private fun encodePreservingCase(model: Model, input: String): List<Int> {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFKC)
            .trim().replace(Regex("\\s+"), " ")
        require(normalized.isNotBlank())
        val prepared = buildString {
            normalized.split(' ').forEach { token ->
                append('▁').append(token)
            }
        }
        val builder = ResultBuilderImpl()
        SentencePieceAlgorithm(true, Scoring.HIGHEST_SCORE).segment(prepared, builder, model)
        val bos = model.getIdForToken("<s>")
        val eos = model.getIdForToken("</s>")
        require(bos >= 0 && eos >= 0) { "The SentencePiece model is missing XLM-R special tokens." }
        return buildList {
            add(bos)
            addAll(builder.tokenIds.take(MAX_SEQUENCE_TOKENS - 2))
            add(eos)
        }
    }

    private fun directLongBuffer(values: LongArray): LongBuffer =
        ByteBuffer.allocateDirect(values.size * java.lang.Long.BYTES)
            .order(ByteOrder.nativeOrder())
            .asLongBuffer()
            .apply { put(values); rewind() }

    private fun verifiedFile(file: File, expectedHash: String, minBytes: Long, maxBytes: Long): Boolean {
        if (!file.isFile || file.length() !in minBytes..maxBytes) return false
        return sha256(file).equals(expectedHash, ignoreCase = true)
    }

    private suspend fun downloadVerified(
        url: String,
        destination: File,
        expectedSha256: String,
        minBytes: Long,
        maxBytes: Long,
        artifactName: String,
        onProgress: ((artifact: String, downloadedBytes: Long, totalBytes: Long) -> Unit)?
    ) {
        require(PublicInternetHostPolicy.isAllowedHttpsUrl(url)) { "The model download URL is not an allowed HTTPS destination." }
        val partial = File(destination.parentFile, destination.name + ".part")
        var completed = false
        var attempts = 0
        while (!completed && attempts++ < MAX_DOWNLOAD_RESUMES) {
            currentCoroutineContext().ensureActive()
            var currentUrl = url
            var redirectCount = 0
            var restartDownload = false
            while (true) {
                val parsed = URI(currentUrl)
                val host = parsed.host ?: error("Model artifact redirect has no hostname.")
                require(isTrustedModelHost(host) && PublicInternetHostPolicy.isAllowedHttpsUrl(currentUrl)) {
                    "Model artifact redirected outside the approved Hugging Face download hosts."
                }
                val connection = McpOAuthPinnedConnectionBuilder()
                    .openConnection(Uri.parse(currentUrl)) as HttpsURLConnection
                try {
                    val offset = partial.length()
                    if (offset > 0L) connection.setRequestProperty("Range", "bytes=$offset-")
                    connection.setRequestProperty("Accept-Encoding", "identity")
                    connection.setRequestProperty("User-Agent", "DEADSHOT-AI/semantic-model-installer")
                    when (val status = connection.responseCode) {
                        in 300..399 -> {
                            val location = connection.getHeaderField("Location")
                                ?: error("Model server returned a redirect without a Location header.")
                            require(redirectCount++ < MAX_REDIRECTS) { "Too many model download redirects." }
                            currentUrl = URI(currentUrl).resolve(location).toString()
                            require(isTrustedModelHost(URI(currentUrl).host.orEmpty())) {
                                "Model artifact redirect host is not allowlisted."
                            }
                        }
                        200, 206 -> {
                            val append = status == 206
                            if (append) {
                                val range = connection.getHeaderField("Content-Range")
                                    ?: error("Resumed model download omitted Content-Range.")
                                val match = CONTENT_RANGE.matchEntire(range)
                                    ?: error("Resumed model download returned an invalid Content-Range.")
                                val rangeStart = match.groupValues[1].toLong()
                                val rangeEnd = match.groupValues[2].toLong()
                                val total = match.groupValues[3].toLong()
                                require(rangeStart == offset && rangeEnd >= rangeStart && total in minBytes..maxBytes) {
                                    "Resumed model download range does not match the existing partial file."
                                }
                                require(rangeEnd == total - 1L) { "Partial model ranges are not accepted." }
                            } else {
                                if (offset > 0L) {
                                    partial.delete()
                                    restartDownload = true
                                }
                            }
                            val totalBytes = if (append) {
                                Regex("^bytes \\d+-\\d+/(\\d+)$").matchEntire(
                                    connection.getHeaderField("Content-Range").orEmpty()
                                )?.groupValues?.get(1)?.toLong()
                            } else connection.getHeaderFieldLong("Content-Length", -1L).takeIf { it > 0L }
                            if (totalBytes != null) require(totalBytes in minBytes..maxBytes) {
                                "Model server returned an unexpected artifact size."
                            }
                            connection.inputStream.use { input ->
                                FileOutputStream(partial, append).use { output ->
                                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        if (read == 0) continue
                                        require(partial.length() + read <= maxBytes) {
                                            "Model artifact exceeded its maximum allowed size."
                                        }
                                        output.write(buffer, 0, read)
                                        onProgress?.invoke(
                                            artifactName,
                                            partial.length(),
                                            totalBytes ?: maxBytes
                                        )
                                    }
                                    output.fd.sync()
                                }
                            }
                            if (totalBytes != null && partial.length() < totalBytes) {
                                require(partial.length() < maxBytes) { "Model partial file exceeded the maximum size." }
                                completed = false
                            } else {
                                require(partial.length() in minBytes..maxBytes) {
                                    "Downloaded model artifact has an unexpected file size."
                                }
                                val actualHash = sha256(partial)
                                require(actualHash.equals(expectedSha256, ignoreCase = true)) {
                                    partial.delete()
                                    "Downloaded $artifactName failed SHA-256 verification."
                                }
                                if (destination.exists()) require(destination.delete()) {
                                    "Unable to replace the previous model artifact."
                                }
                                check(partial.renameTo(destination)) { "Verified model artifact could not be committed atomically." }
                                completed = true
                            }
                            if (!completed && !restartDownload) break
                            if (completed) break
                        }
                        else -> throw IllegalStateException("Model server returned HTTP $status.")
                    }
                } finally {
                    connection.disconnect()
                }
                if (completed || restartDownload) break
            }
        }
        require(completed) { "The $artifactName download did not complete after bounded resume attempts." }
    }

    private fun isTrustedModelHost(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
        return normalized == "huggingface.co" ||
            normalized.endsWith(".huggingface.co") ||
            normalized == "hf.co" ||
            normalized.endsWith(".xethub.hf.co")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(DOWNLOAD_BUFFER_BYTES).use { input ->
            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MODEL_ID = "multilingual-e5-small-onnx-O4-ccc66d3"
        const val EMBEDDING_DIMENSIONS = 384
        const val MAX_SEQUENCE_TOKENS = 256
        const val MAX_INPUT_CHARS = 20_000
        const val INTRA_OP_THREADS = 2
        const val DOWNLOADING_MODEL_REVISION = "ccc66d3"
        const val TOKENIZER_REVISION = "7cf867cae19b6df205046e9c11907797649fb552"
        const val MODEL_URL = "https://huggingface.co/intfloat/multilingual-e5-small/resolve/ccc66d3/onnx/model_O4.onnx"
        const val TOKENIZER_URL = "https://huggingface.co/intfloat/multilingual-e5-small/resolve/7cf867cae19b6df205046e9c11907797649fb552/onnx/sentencepiece.bpe.model"
        const val MODEL_SHA256 = "4654c156f3e4171abc9c716cdb771bf9116455d15ac1aab364aeeede0e3205b0"
        const val TOKENIZER_SHA256 = "cfc8146abe2a0488e9e2a0c56de7952f7c11ab059eca145a0a727afce0db2865"
        const val MODEL_RESERVE_BYTES = 260L * 1024L * 1024L
        const val MIN_MODEL_BYTES = 220L * 1024L * 1024L
        const val MAX_MODEL_BYTES = 260L * 1024L * 1024L
        const val TOKENIZER_BYTES = 5_069_051L
        const val STORAGE_RESERVE_BYTES = 256L * 1024L * 1024L
        const val MIN_AVAILABLE_RAM_BYTES = 512L * 1024L * 1024L
        const val MAX_REDIRECTS = 5
        const val MAX_DOWNLOAD_RESUMES = 8
        const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        val CONTENT_RANGE = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$")
    }
}
