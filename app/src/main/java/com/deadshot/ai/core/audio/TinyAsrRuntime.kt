package com.deadshot.ai.core.audio

import android.content.Context
import android.os.StatFs
import com.deadshot.ai.core.io.CancellableFileDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Installs and runs the pinned Telegram TinyASR engine.
 *
 * Bengali and English packs are stored side-by-side, but only one pack is loaded
 * for a transcription. TinyASR supplies its own Silero VAD; no second VAD model
 * is installed for the command transcription path.
 */
internal class TinyAsrRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val parent = File(appContext.filesDir, "asr")
    private val root = File(parent, "tinyasr")
    private val installMutex = Mutex()
    private val inferenceMutex = Mutex()

    @Volatile
    var preferredLanguage: String = "bn"
        set(value) {
            require(value == "bn" || value == "en") { "TinyASR supports Bengali (bn) or English (en) in this voice profile." }
            field = value
        }

    private data class Asset(
        val compressedName: String,
        val outputName: String,
        val url: String,
        val maximumCompressedBytes: Long,
        val maximumOutputBytes: Long
    )

    private val assets = listOf(
        Asset(
            "bn.tzf.gz",
            "bn.tzf",
            "$MODEL_BASE_URL/models/bn.tzf.gz",
            48L * MIB,
            128L * MIB
        ),
        Asset(
            "en-ru-uk.tzf.gz",
            "en-ru-uk.tzf",
            "$MODEL_BASE_URL/models/en-ru-uk.tzf.gz",
            52L * MIB,
            128L * MIB
        ),
        Asset(
            "silero_vad.onnx.gz",
            "silero_vad.onnx",
            "$MODEL_BASE_URL/models/silero_vad.onnx.gz",
            8L * MIB,
            16L * MIB
        ),
        Asset(
            "tinylid.bin.gz",
            "tinylid.bin",
            "$MODEL_BASE_URL/models/tinylid.bin.gz",
            12L * MIB,
            24L * MIB
        )
    )

    private val asrAssets = assets.take(2)
    private val vadAsset = assets[2]
    private val lidAsset = assets[3]
    private val markerName = ".tinyasr-verified"

    val isInstalled: Boolean
        get() = File(root, markerName).isFile &&
            assets.all { File(root, it.outputName).isFile && File(root, it.outputName).length() > 0L }

    val installedSizeBytes: Long
        get() = assets.sumOf { asset -> File(root, asset.outputName).takeIf { it.isFile }?.length() ?: 0L }

    suspend fun installModels() = installMutex.withLock {
        withContext(Dispatchers.IO) {
            val alreadyInstalled = try {
                verifyInstalledLocked()
            } catch (failure: LinkageError) {
                throw IllegalStateException(
                    "TinyASR native runtime is unavailable for this Android ABI. Reinstall a build containing the matching native library.",
                    failure
                )
            }
            if (alreadyInstalled) return@withContext
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException("Could not create private TinyASR model storage.")
            }
            val staging = File(parent, ".tinyasr-staging")
            val backup = File(parent, ".tinyasr-backup")
            staging.deleteRecursively()
            if (!staging.mkdirs()) throw IOException("Could not create TinyASR staging storage.")

            try {
                assets.forEach { asset -> downloadAndUnpack(asset, staging) }
                val hashes = assets.associate { asset ->
                    asset.outputName to CancellableFileDigest.sha256(File(staging, asset.outputName))
                }
                val manifest = buildString {
                    appendLine("revision=$MODEL_REVISION")
                    appendLine("engine_version=$MODEL_ENGINE_VERSION")
                    hashes.forEach { (name, hash) -> appendLine("$name=$hash") }
                }
                File(staging, markerName).writeText(manifest, Charsets.UTF_8)

                // Validate each language pack with the actual native loader, one at a time.
                // A corrupt/incompatible pack is rejected before it can become active.
                val vadPath = File(staging, vadAsset.outputName).absolutePath
                asrAssets.forEach { asset ->
                    currentCoroutineContext().ensureActive()
                    val handle = TinyAsrNative.nativeLoad(
                        File(staging, asset.outputName).absolutePath,
                        vadPath,
                        1
                    )
                    check(handle != 0L) { "TinyASR returned an empty model handle for ${asset.outputName}." }
                    TinyAsrNative.nativeFree(handle)
                }

                backup.deleteRecursively()
                if (root.exists() && !root.renameTo(backup)) {
                    throw IOException("Could not stage the previous TinyASR model pack.")
                }
                if (!staging.renameTo(root)) {
                    if (backup.exists()) backup.renameTo(root)
                    throw IOException("Could not atomically activate the verified TinyASR model pack.")
                }
                backup.deleteRecursively()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                staging.deleteRecursively()
                throw cancelled
            } catch (failure: Exception) {
                staging.deleteRecursively()
                throw failure
            } catch (failure: LinkageError) {
                staging.deleteRecursively()
                throw IllegalStateException(
                    "TinyASR native runtime is unavailable for this Android ABI. Reinstall the app build with its matching native library.",
                    failure
                )
            }
        }
    }

    suspend fun verifyInstalled(): Boolean = withContext(Dispatchers.IO) {
        try {
            installMutex.withLock { verifyInstalledLocked() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } catch (_: LinkageError) {
            false
        }
    }

    private suspend fun verifyInstalledLocked(): Boolean = withContext(Dispatchers.IO) {
        val marker = File(root, markerName)
        if (!marker.isFile) return@withContext false
        val values = marker.readLines(Charsets.UTF_8).mapNotNull { line ->
            val split = line.indexOf('=')
            if (split <= 0) null else line.substring(0, split) to line.substring(split + 1)
        }.toMap()
        if (values["revision"] != MODEL_REVISION ||
            values["engine_version"]?.toIntOrNull() != MODEL_ENGINE_VERSION ||
            TinyAsrNative.nativeVersion() != MODEL_ENGINE_VERSION
        ) return@withContext false

        for (asset in assets) {
            currentCoroutineContext().ensureActive()
            val file = File(root, asset.outputName)
            val expected = values[asset.outputName] ?: return@withContext false
            if (!file.isFile || file.length() <= 0L ||
                !CancellableFileDigest.sha256(file).equals(expected, ignoreCase = true)
            ) return@withContext false
        }
        true
    }

    suspend fun transcribe(samples: FloatArray): OfflineTranscription = try {
        installMutex.withLock { inferenceMutex.withLock { withContext(Dispatchers.IO) {
            require(samples.size in (SAMPLE_RATE / 2)..(SAMPLE_RATE * MAX_RECORD_SECONDS)) {
                "Speech audio must be between 0.5 and $MAX_RECORD_SECONDS seconds."
            }
            check(verifyInstalledLocked()) { "Install and verify the Bengali and English TinyASR model packs first." }

            val vadPath = File(root, vadAsset.outputName).absolutePath
            val lidPath = File(root, lidAsset.outputName).absolutePath
            val detected = runCatching {
                TinyAsrNative.nativeDetectLanguage(lidPath, vadPath, samples)
            }.getOrDefault("")
            val (detectedLanguage, probability) = parseLanguageDetection(detected)
            val language = if (probability >= MIN_LANGUAGE_CONFIDENCE) detectedLanguage else preferredLanguage
            val modelAsset = if (language == "en") asrAssets[1] else asrAssets[0]
            val handle = TinyAsrNative.nativeLoad(
                File(root, modelAsset.outputName).absolutePath,
                vadPath,
                1
            )
            check(handle != 0L) { "TinyASR could not load the selected $language model." }
            try {
                val result = TinyAsrNative.nativeTranscribe(handle, samples, language)
                val text = parseTranscript(result)
                OfflineTranscription(text, language)
            } finally {
                TinyAsrNative.nativeFree(handle)
            }
        } } }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: LinkageError) {
        throw IllegalStateException(
            "TinyASR native runtime is unavailable for this Android ABI. Reinstall a build containing the matching native library.",
            failure
        )
    }

    private fun parseLanguageDetection(value: String): Pair<String, Float> {
        val parts = value.split('|', limit = 2)
        val language = parts.firstOrNull()?.lowercase().orEmpty()
        val probability = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
        return (if (language == "en" || language == "bn") language else "") to probability
    }

    private fun parseTranscript(json: String): String {
        val chunks = JSONObject(json).optJSONArray("chunks") ?: return ""
        val result = StringBuilder()
        for (chunkIndex in 0 until chunks.length()) {
            val words = chunks.optJSONArray(chunkIndex) ?: continue
            for (wordIndex in 0 until words.length()) {
                val word = words.optJSONObject(wordIndex) ?: continue
                val text = word.optString("text").orEmpty()
                if (text.isBlank()) continue
                if (result.isNotEmpty() && !word.optBoolean("join", false)) result.append(' ')
                result.append(text)
            }
        }
        return result.toString().trim()
    }

    private suspend fun downloadAndUnpack(asset: Asset, staging: File) = withContext(Dispatchers.IO) {
        val compressed = File(staging, asset.compressedName + ".part")
        val unpacked = File(staging, asset.outputName + ".part")
        compressed.delete()
        unpacked.delete()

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
            val code = connection.responseCode
            require(code == HttpURLConnection.HTTP_OK) {
                "TinyASR model server returned HTTP $code for ${asset.compressedName}."
            }
            val expectedCompressedBytes = connection.getHeaderFieldLong("Content-Length", -1L)
            if (expectedCompressedBytes >= 0L) {
                require(expectedCompressedBytes in 1L..asset.maximumCompressedBytes) {
                    "TinyASR compressed model size is outside the allowed bound."
                }
            }
            connection.inputStream.buffered().use { input ->
                FileOutputStream(compressed).buffered(BUFFER_SIZE).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= asset.maximumCompressedBytes) {
                            "TinyASR compressed model exceeded its safety limit."
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (expectedCompressedBytes >= 0L) {
                require(compressed.length() == expectedCompressedBytes) {
                    "TinyASR compressed model download was incomplete."
                }
            }
            GZIPInputStream(FileInputStream(compressed).buffered()).use { input ->
                FileOutputStream(unpacked).buffered(BUFFER_SIZE).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= asset.maximumOutputBytes) {
                            "TinyASR unpacked model exceeded its safety limit."
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            require(unpacked.isFile && unpacked.length() > 0L) {
                "TinyASR unpacked model is empty."
            }
            val destination = File(staging, asset.outputName)
            if (destination.exists() && !destination.delete()) {
                throw IOException("Could not replace staged TinyASR model ${asset.outputName}.")
            }
            if (!unpacked.renameTo(destination)) {
                throw IOException("Could not finalize staged TinyASR model ${asset.outputName}.")
            }
        } finally {
            connection?.disconnect()
            compressed.delete()
            unpacked.delete()
        }
    }

    companion object {
        private const val MODEL_REVISION = "688bb321efd4609a4ff1378647faba0a6ce4e48e"
        private const val MODEL_ENGINE_VERSION = 10
        private const val MODEL_BASE_URL =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$MODEL_REVISION"
        private const val SAMPLE_RATE = 16_000
        private const val MAX_RECORD_SECONDS = 15
        private const val MIN_LANGUAGE_CONFIDENCE = 0.45f
        private const val BUFFER_SIZE = 128 * 1024
        private const val MIB = 1024L * 1024L
    }
}
