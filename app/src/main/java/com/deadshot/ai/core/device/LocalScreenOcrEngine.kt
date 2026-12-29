package com.deadshot.ai.core.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LocalScreenOcrResult(
    val text: String,
    val meanConfidencePercent: Int,
    val language: String
)

/**
 * On-demand Bengali/English OCR for one owner-approved Android screen frame.
 *
 * No neural vision model or projector is loaded. The two small LSTM data files
 * are fetched only on the first OCR request, verified against pinned SHA-256
 * values, and kept in app-private storage. Raw frames and decoded bitmaps are
 * memory-only and are cleared/recycled after recognition.
 */
class LocalScreenOcrEngine(context: Context) {
    private val appContext = context.applicationContext
    private val operationMutex = Mutex()
    private val dataRoot = File(appContext.filesDir, "screen-ocr")
    private val tessData = File(dataRoot, "tessdata")

    suspend fun recognize(jpegBytes: ByteArray): LocalScreenOcrResult = withContext(Dispatchers.IO) {
        require(jpegBytes.isNotEmpty() && jpegBytes.size <= MAX_JPEG_BYTES) {
            "The one-shot screen image is empty or exceeds the 2 MiB safety limit."
        }
        operationMutex.withLock {
            installVerifiedModels()
            val bitmap = decodeBoundedBitmap(jpegBytes)
            val api = TessBaseAPI()
            try {
                check(api.init(dataRoot.absolutePath + File.separator, LANGUAGES, TessBaseAPI.OEM_LSTM_ONLY)) {
                    "Bengali/English OCR model initialization failed."
                }
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(bitmap)
                val text = api.getUTF8Text().orEmpty()
                    .replace('\u0000', ' ')
                    .lineSequence()
                    .map(String::trim)
                    .filter(String::isNotBlank)
                    .joinToString("\n")
                    .take(MAX_TEXT_CHARS)
                LocalScreenOcrResult(
                    text = text,
                    meanConfidencePercent = api.meanConfidence().coerceIn(0, 100),
                    language = LANGUAGES
                )
            } finally {
                runCatching { api.clear() }
                api.recycle()
                bitmap.recycle()
            }
        }
    }

    private fun decodeBoundedBitmap(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "The approved screen frame is not a valid image."
        }
        require(bounds.outWidth.toLong() * bounds.outHeight.toLong() <= MAX_SOURCE_PIXELS) {
            "Screen image dimensions exceed the local OCR safety limit."
        }
        var sample = 1
        while (bounds.outWidth / sample > MAX_IMAGE_SIDE || bounds.outHeight / sample > MAX_IMAGE_SIDE) {
            sample *= 2
        }
        return requireNotNull(
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        ) { "Android could not decode the approved screen frame." }
    }

    private suspend fun installVerifiedModels() {
        if (!tessData.isDirectory && !tessData.mkdirs()) {
            throw IllegalStateException("Could not prepare private screen OCR model storage.")
        }
        for (model in MODELS) {
            val destination = File(tessData, model.fileName)
            if (isVerified(destination, model)) continue

            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Could not replace an invalid " + model.language + " OCR model.")
            }
            downloadVerifiedModel(model, destination)
        }
    }

    private fun isVerified(file: File, model: OcrModel): Boolean =
        file.isFile &&
            file.length() in 1..model.maximumBytes &&
            sha256(file).equals(model.sha256, ignoreCase = true)

    private suspend fun downloadVerifiedModel(model: OcrModel, destination: File) {
        val temporary = File(tessData, model.fileName + ".part")
        if (temporary.exists() && !temporary.delete()) {
            throw IllegalStateException("Could not clear an incomplete " + model.language + " OCR download.")
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(model.downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "DEADSHOT-AI-Android/1.0")
            }
            val code = connection.responseCode
            require(code in 200..299) { "OCR model server returned HTTP " + code + "." }
            val declaredLength = connection.getHeaderFieldLong("Content-Length", -1L)
            require(declaredLength <= model.maximumBytes) {
                model.language + " OCR model exceeded its pinned download-size limit."
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        require(copied <= model.maximumBytes) {
                            model.language + " OCR model exceeded its pinned download-size limit."
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            require(copied in 1..model.maximumBytes && (declaredLength <= 0L || copied == declaredLength)) {
                model.language + " OCR model download was incomplete."
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualHash.equals(model.sha256, ignoreCase = true)) {
                model.language + " OCR model failed SHA-256 verification."
            }
            if (!temporary.renameTo(destination)) {
                throw IllegalStateException("Could not atomically install the verified " + model.language + " OCR model.")
            }
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class OcrModel(
        val language: String,
        val fileName: String,
        val downloadUrl: String,
        val sha256: String,
        val maximumBytes: Long
    )

    private companion object {
        const val LANGUAGES = "ben+eng"
        const val MAX_JPEG_BYTES = 2 * 1024 * 1024
        const val MAX_IMAGE_SIDE = 1_280
        const val MAX_SOURCE_PIXELS = 8_000_000L
        const val MAX_TEXT_CHARS = 12_000
        const val COPY_BUFFER_BYTES = 64 * 1024
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 90_000
        const val MODEL_REVISION = "87416418657359cb625c412a48b6e1d6d41c29bd"
        val MODELS = listOf(
            OcrModel(
                "ben",
                "ben.traineddata",
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$MODEL_REVISION/ben.traineddata",
                "31163084c279aaebd376216f0c3d5c17ad4b5fee8db49dae79c20000b5de5964",
                1_500_000L
            ),
            OcrModel(
                "eng",
                "eng.traineddata",
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$MODEL_REVISION/eng.traineddata",
                "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
                6_000_000L
            )
        )
    }
}
