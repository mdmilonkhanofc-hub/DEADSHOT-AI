package com.deadshot.ai.core.documents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.deadshot.ai.core.device.LocalScreenOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Sequential on-device PDF OCR. It renders and recognizes one page at a time, keeping
 * the source PDF file-backed and the transient bitmap within the current Android heap budget.
 * Bengali/English Tesseract data are pinned and SHA-256 verified by LocalScreenOcrEngine.
 */
class PdfAttachmentTextExtractor(context: Context) {
    private val appContext = context.applicationContext

    suspend fun extract(source: File, displayName: String): ImportedOfficeDocument =
        withContext(Dispatchers.IO) {
            require(source.isFile && source.length() > 0L) {
                "The selected PDF is missing or empty."
            }
            val title = displayName.substringBeforeLast('.', displayName)
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(180)
                .ifBlank { "Imported PDF" }
            val output = StringBuilder()
            val runtime = Runtime.getRuntime()

            LocalScreenOcrEngine(appContext).use { ocr ->
                val descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try {
                    PdfRenderer(descriptor)
                } catch (failure: Throwable) {
                    runCatching { descriptor.close() }
                    throw failure
                }
                renderer.use { pdfRenderer ->
                    require(pdfRenderer.pageCount > 0) { "The PDF contains no pages." }
                    for (pageIndex in 0 until pdfRenderer.pageCount) {
                        currentCoroutineContext().ensureActive()
                        pdfRenderer.openPage(pageIndex).use { page ->
                            val bitmap = renderWithinBudget(page.width, page.height, runtime)
                            try {
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val jpeg = encodeForLocalOcr(bitmap)
                                val recognized = ocr.recognize(jpeg).text.trim()
                                if (recognized.isNotBlank()) {
                                    val separator = if (output.isEmpty()) "" else "\n\n"
                                    val pageText = "PAGE ${pageIndex + 1}\n$recognized"
                                    val usedBytes = runtime.totalMemory() - runtime.freeMemory()
                                    val headroom = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
                                    val resultBudget = headroom / OUTPUT_HEADROOM_DIVISOR
                                    require(resultBudget >= MINIMUM_OUTPUT_BUDGET_BYTES) {
                                        "Insufficient Android heap headroom to continue PDF text extraction safely."
                                    }
                                    require((output.length.toLong() + separator.length + pageText.length) * 2L <= resultBudget) {
                                        "PDF text extraction reached the current Android memory budget at page ${pageIndex + 1}. The source PDF remains saved; process smaller page ranges."
                                    }
                                    output.append(separator).append(pageText)
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }

            require(output.isNotBlank()) {
                "No readable Bengali or English text was detected in the PDF pages."
            }
            ImportedOfficeDocument(title, output.toString(), OfficeArtifactFormat.PDF)
        }

    private fun renderWithinBudget(pageWidth: Int, pageHeight: Int, runtime: Runtime): Bitmap {
        require(pageWidth > 0 && pageHeight > 0) { "The PDF page dimensions are invalid." }
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        val headroom = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
        val bitmapBudget = headroom / BITMAP_HEADROOM_DIVISOR
        val maxPixels = bitmapBudget / BYTES_PER_PIXEL
        require(maxPixels >= MINIMUM_PAGE_PIXELS) {
            "Insufficient Android heap headroom to render one PDF page safely. Close other apps or unload the local model first."
        }

        val naturalPixels = pageWidth.toLong() * pageHeight.toLong()
        val scaleForSide = min(MAX_RENDER_SIDE.toFloat() / pageWidth, MAX_RENDER_SIDE.toFloat() / pageHeight)
        val scaleForHeap = sqrt(maxPixels.toDouble() / naturalPixels.toDouble()).toFloat()
        val scale = min(MAX_RENDER_SCALE, min(scaleForSide, scaleForHeap))
        val width = (pageWidth * scale).toInt().coerceAtLeast(1)
        val height = (pageHeight * scale).toInt().coerceAtLeast(1)
        require(width.toLong() * height.toLong() <= maxPixels) {
            "PDF page render exceeds the current Android bitmap budget."
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }

    private fun encodeForLocalOcr(bitmap: Bitmap): ByteArray {
        var quality = 88
        while (quality >= MIN_JPEG_QUALITY) {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                "Android could not encode the rendered PDF page for OCR."
            }
            val bytes = output.toByteArray()
            if (bytes.size <= MAX_OCR_JPEG_BYTES) return bytes
            quality -= JPEG_QUALITY_STEP
        }
        throw IOException("A rendered PDF page could not fit the local OCR image budget. Try a smaller page crop or lower-resolution source.")
    }

    private companion object {
        const val MAX_RENDER_SIDE = 1_280
        const val MAX_RENDER_SCALE = 1.5f
        const val BITMAP_HEADROOM_DIVISOR = 8L
        const val BYTES_PER_PIXEL = 4L
        const val MINIMUM_PAGE_PIXELS = 16_384L
        const val MAX_OCR_JPEG_BYTES = 2 * 1024 * 1024
        const val MIN_JPEG_QUALITY = 48
        const val JPEG_QUALITY_STEP = 10
        const val OUTPUT_HEADROOM_DIVISOR = 8L
        const val MINIMUM_OUTPUT_BUDGET_BYTES = 16L * 1024L
    }
}
