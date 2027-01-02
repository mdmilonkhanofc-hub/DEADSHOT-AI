package com.deadshot.ai.core.audio

import android.content.Context
import com.deadshot.ai.core.io.CancellableFileDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** Pinned TinyASR v10 Bengali/English packs and its required Silero VAD helper. */
class TinyAsrModelInstaller(context: Context) {
    private val root = File(context.applicationContext.filesDir, "asr/tinyasr").apply {
        if (!exists() && !mkdirs()) throw IOException("Could not create TinyASR model storage.")
    }
    private val mutex = Mutex()

    private data class Asset(
        val fileName: String,
        val url: String,
        val sha256: String,
        val compressedLimit: Long,
        val expandedLimit: Long
    )

    private val assets = listOf(
        Asset("bn.tzf", "$MODEL_BASE_URL/models/bn.tzf.gz?download=true",
            "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791",
            45L * MIB, 160L * MIB),
        Asset("en-ru-uk.tzf", "$MODEL_BASE_URL/models/en-ru-uk.tzf.gz?download=true",
            "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
            45L * MIB, 160L * MIB),
        Asset("silero_vad.onnx", "$MODEL_BASE_URL/models/silero_vad.onnx.gz?download=true",
            "1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3",
            8L * MIB, 24L * MIB)
    )
    private val marker = File(root, ".tinyasr-v$MODEL_VERSION-verified")

    fun modelFile(language: String): File {
        require(language == "bn" || language == "en") { "Choose Bengali (bn) or English (en)." }
        return File(root, if (language == "bn") "bn.tzf" else "en-ru-uk.tzf")
    }

    fun vadFile(): File = File(root, "silero_vad.onnx")

    suspend fun installRequiredModels() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val validity = LinkedHashMap<Asset, Boolean>()
            for (asset in assets) {
                currentCoroutineContext().ensureActive()
                validity[asset] = isValid(File(root, asset.fileName), asset)
            }
            if (validity.values.any { !it }) marker.delete()
            for (asset in assets) {
                currentCoroutineContext().ensureActive()
                if (validity[asset] != true) installAsset(asset)
            }
            val body = "version=$MODEL_VERSION\n" +
                assets.joinToString("\n") { "${it.fileName}=${it.sha256}" } + "\n"
            val temporary = File(root, ".tinyasr-marker.part")
            temporary.writeText(body, Charsets.UTF_8)
            if (marker.exists() && !marker.delete()) throw IOException("Could not replace TinyASR verification marker.")
            if (!temporary.renameTo(marker)) {
                temporary.delete()
                throw IOException("Could not commit TinyASR verification marker.")
            }
        }
    }

    suspend fun verifyInstalled(): Boolean = withContext(Dispatchers.IO) {
        if (!marker.isFile) return@withContext false
        val expected = "version=$MODEL_VERSION\n" +
            assets.joinToString("\n") { "${it.fileName}=${it.sha256}" } + "\n"
        if (runCatching { marker.readText(Charsets.UTF_8) }.getOrNull() != expected) return@withContext false
        assets.all { asset ->
            val file = File(root, asset.fileName)
            file.isFile && file.length() in 1L..asset.expandedLimit
        }
    }

    suspend fun verifyIntegrity() = mutex.withLock {
        withContext(Dispatchers.IO) {
            for (asset in assets) {
                currentCoroutineContext().ensureActive()
                check(isValid(File(root, asset.fileName), asset)) {
                    "TinyASR asset ${asset.fileName} failed SHA-256 verification; reinstall the voice pack."
                }
            }
        }
    }

    private suspend fun installAsset(asset: Asset) {
        val compressed = File(root, asset.fileName + ".gz.part")
        val expanded = File(root, asset.fileName + ".part")
        val target = File(root, asset.fileName)
        compressed.delete()
        expanded.delete()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(asset.url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "DEADSHOT-AI-Android/1.0")
            }
            val status = connection.responseCode
            require(status == HttpURLConnection.HTTP_OK) {
                "TinyASR download failed for ${asset.fileName}: HTTP $status."
            }
            val declaredLength = connection.getHeaderFieldLong("Content-Length", -1L)
            require(declaredLength <= asset.compressedLimit) {
                "TinyASR compressed asset ${asset.fileName} exceeds its size limit."
            }
            connection.inputStream.buffered().use { input ->
                FileOutputStream(compressed).buffered(COPY_BUFFER_BYTES).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= asset.compressedLimit) { "TinyASR compressed asset exceeded its size limit." }
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    require(total > 0L && (declaredLength < 0L || total == declaredLength)) {
                        "TinyASR download was incomplete."
                    }
                }
            }
            GZIPInputStream(compressed.inputStream().buffered()).use { input ->
                FileOutputStream(expanded).buffered(COPY_BUFFER_BYTES).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= asset.expandedLimit) { "TinyASR expanded model exceeded its size limit." }
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                }
            }
            require(isValid(expanded, asset)) { "TinyASR asset ${asset.fileName} failed SHA-256 verification." }
            val backup = File(root, asset.fileName + ".previous")
            backup.delete()
            if (target.exists() && !target.renameTo(backup)) throw IOException("Could not stage the previous TinyASR asset.")
            if (!expanded.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                throw IOException("Could not atomically install TinyASR asset.")
            }
            backup.delete()
        } catch (failure: Throwable) {
            expanded.delete()
            throw failure
        } finally {
            compressed.delete()
            connection?.disconnect()
        }
    }

    private suspend fun isValid(file: File, asset: Asset): Boolean {
        if (!file.isFile || file.length() !in 1L..asset.expandedLimit) return false
        return CancellableFileDigest.sha256(file).equals(asset.sha256, ignoreCase = true)
    }

    companion object {
        const val MODEL_VERSION = 10
        const val MODEL_REVISION = "688bb321efd4609a4ff1378647faba0a6ce4e48e"
        private const val MODEL_BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$MODEL_REVISION"
        private const val MIB = 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 128 * 1024
    }
}
