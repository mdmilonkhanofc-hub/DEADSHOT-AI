package com.deadshot.ai.core.skills

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ProviderMode
import com.deadshot.ai.core.media.CreatorAndroidAssetFrameProvider
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import com.deadshot.ai.core.media.CreatorTimelineCanvasRenderer
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorTrustedAssetLibrary
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException

/** Renders a real thumbnail JPEG from a validated project frame, with a bounded title treatment. */
class CreatorThumbnailMetadataSkill(
    private val profile: ProfessionalSkillProfile,
    private val projectsRoot: File,
    private val timelineStore: CreatorTimelineProjectStore,
    private val generate: suspend (ModelRequest) -> Result<com.deadshot.ai.core.brain.ModelResponse>
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match thumbnail rendering engine." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_TASK_CHARS)
        val projectId = WORKFLOW_ID.find(task.instruction)?.groupValues?.get(1)
            ?: PROJECT_ID.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("WORKFLOW or PROJECT_ID is required.")
        val project = timelineStore.load(projectId)
            ?: throw IllegalStateException("The editable Creator timeline does not exist.")
        require(project.durationFrames > 0L) { "The timeline has no renderable frames." }
        val frameIndex = (FRAME_INDEX.find(task.instruction)?.groupValues?.get(1)?.toLongOrNull()
            ?: project.durationFrames / 2L).coerceIn(0L, project.durationFrames - 1L)
        val title = TITLE.find(task.instruction)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() }?.take(MAX_TITLE_CHARS) ?: project.title.take(MAX_TITLE_CHARS)

        val root = projectsRoot.canonicalFile
        val outputDirectory = File(root, "$projectId/thumbnails").canonicalFile
        require(outputDirectory.path.startsWith(root.path + File.separator)) {
            "Thumbnail output escaped the private Creator project root."
        }
        if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the private thumbnail output directory.")
        }
        val destination = File(outputDirectory, "thumbnail-$frameIndex-${System.currentTimeMillis()}.jpg")
        val temporary = File(outputDirectory, destination.name + ".part")

        val assets = CreatorTrustedAssetLibrary(File(root, "$projectId/assets"))
        val trust = CreatorResearchEvidenceLedger(File(root, projectId)).timelineTrustContext(assets)
        val provider = CreatorAndroidAssetFrameProvider(assets)
        val rendered = try {
            CreatorTimelineCanvasRenderer(provider).renderFrame(project, frameIndex, trust)
        } finally {
            provider.close()
        }
        val image = try {
            renderThumbnail(rendered.bitmap, title)
        } finally {
            rendered.close()
        }
        try {
            FileOutputStream(temporary).use { output ->
                check(image.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    "Android failed to encode the generated thumbnail."
                }
                output.flush()
                output.fd.sync()
            }
            require(temporary.length() in MIN_THUMBNAIL_BYTES..MAX_THUMBNAIL_BYTES) {
                "Thumbnail is empty or exceeds the bounded file size."
            }
            check(temporary.renameTo(destination)) { "Could not atomically commit the thumbnail." }
        } finally {
            image.recycle()
            temporary.delete()
        }

        val hash = sha256(destination)
        val metadata = try {
            generate(
                ModelRequest(
                    prompt = "Create factual Bengali-first YouTube metadata suggestions for project '${project.title}'. " +
                        "Return alternative titles, an accurate description and non-misleading tags. " +
                        "Do not invent claims or metrics. Do not upload or publish. Owner request: " +
                        task.instruction.take(2_000),
                    sensitivity = DataSensitivity.PERSONAL,
                    providerMode = ProviderMode.LOCAL_ONLY
                )
            ).getOrThrow().text.trim().take(MAX_METADATA_CHARS)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ""
        }

        if (metadata.isBlank()) {
            // Do not leave a partial image behind and report the combined thumbnail/
            // metadata task as successful when the required local metadata engine is absent.
            destination.delete()
            throw IllegalStateException(
                "Thumbnail pixels were rendered, but local metadata generation was unavailable. " +
                    "The combined thumbnail/metadata task is incomplete."
            )
        }

        Result.success(buildString {
            appendLine("[REAL THUMBNAIL IMAGE GENERATED]")
            appendLine("Project: $projectId")
            appendLine("Frame: $frameIndex / ${project.durationFrames - 1L}")
            appendLine("File: ${destination.canonicalPath}")
            appendLine("Dimensions: ${THUMBNAIL_WIDTH}x${THUMBNAIL_HEIGHT} JPEG")
            appendLine("Bytes: ${destination.length()}")
            appendLine("SHA-256: $hash")
            appendLine("Overlay title: $title")
            appendLine("Metadata: ${if (metadata.isBlank()) "not generated (local model unavailable)" else "generated by local model"}")
            if (metadata.isNotBlank()) appendLine(metadata)
            appendLine("This creates a local image file; publishing remains a separate high-risk action.")
        })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    /**
     * Reopens the committed JPEG from private storage, decodes its actual image header,
     * checks 1280x720 dimensions and re-hashes the bytes before issuing a receipt.
     * Metadata generation is not part of image verification or publishing approval.
     */
    override suspend fun verifyExecution(
        task: BrainTask,
        output: String
    ): SkillVerificationReceipt? {
        require(task.skillId == id) { "Thumbnail verification task skill ID mismatch." }
        val projectId = OUTPUT_PROJECT.find(output)?.groupValues?.get(1) ?: return null
        val rawPath = OUTPUT_PATH.find(output)?.groupValues?.get(1)?.trim() ?: return null
        val expectedHash = OUTPUT_SHA.find(output)?.groupValues?.get(1)?.lowercase() ?: return null
        val expectedBytes = OUTPUT_BYTES.find(output)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val root = projectsRoot.canonicalFile
        val file = File(rawPath).canonicalFile
        require(file.path.startsWith(File(root, "$projectId/thumbnails").canonicalPath + File.separator) ||
            file.parentFile == File(root, "$projectId/thumbnails").canonicalFile) {
            "Thumbnail verification path escaped its project directory."
        }
        require(file.isFile && file.canRead() && file.length() == expectedBytes &&
            file.length() in MIN_THUMBNAIL_BYTES..MAX_THUMBNAIL_BYTES) {
            "Generated thumbnail is missing, changed or outside the allowed size."
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        require(bounds.outWidth == THUMBNAIL_WIDTH && bounds.outHeight == THUMBNAIL_HEIGHT &&
            bounds.outMimeType.equals("image/jpeg", ignoreCase = true)) {
            "Generated thumbnail bytes do not decode as the expected 1280x720 JPEG."
        }
        val actualHash = sha256(file)
        require(actualHash.equals(expectedHash, ignoreCase = true)) {
            "Generated thumbnail checksum changed after the renderer reported success."
        }
        return SkillVerificationReceipt.create(
            task = task,
            output = output,
            verifierId = "creator.thumbnail-filesystem-readback",
            verifierVersion = "1.0.0",
            artifactId = "$projectId:${file.name}",
            artifactSha256 = actualHash,
            evidenceReference = "thumbnail-jpeg-readback:$projectId:${file.name}:$actualHash"
        )
    }

    private fun renderThumbnail(source: Bitmap, title: String): Bitmap {
        require(!source.isRecycled && source.width > 0 && source.height > 0)
        val output = Bitmap.createBitmap(THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val targetAspect = THUMBNAIL_WIDTH.toFloat() / THUMBNAIL_HEIGHT
        val sourceAspect = source.width.toFloat() / source.height
        val src = if (sourceAspect > targetAspect) {
            val width = (source.height * targetAspect).toInt().coerceIn(1, source.width)
            val left = (source.width - width) / 2
            Rect(left, 0, left + width, source.height)
        } else {
            val height = (source.width / targetAspect).toInt().coerceIn(1, source.height)
            val top = (source.height - height) / 2
            Rect(0, top, source.width, top + height)
        }
        canvas.drawBitmap(source, src, RectF(0f, 0f, THUMBNAIL_WIDTH.toFloat(), THUMBNAIL_HEIGHT.toFloat()),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 300f, 0f, 720f,
                intArrayOf(Color.TRANSPARENT, Color.argb(235, 2, 7, 18)), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 300f, 1280f, 720f, shade)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setShadowLayer(5f, 0f, 2f, Color.BLACK)
        }
        val lines = wrap(title, paint, 1_160f).take(2)
        val baseline = 648f - (lines.size - 1) * 64f
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, 58f, baseline + index * 64f, paint)
        }
        return output
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { word ->
            val candidate = if (current.isBlank()) word else "$current $word"
            if (current.isNotBlank() && paint.measureText(candidate) > maxWidth) {
                lines += current
                current = word
            } else current = candidate
        }
        if (current.isNotBlank()) lines += current
        return lines
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val THUMBNAIL_WIDTH = 1_280
        const val THUMBNAIL_HEIGHT = 720
        const val JPEG_QUALITY = 90
        const val MAX_TITLE_CHARS = 100
        const val MAX_TASK_CHARS = 8_000
        const val MAX_METADATA_CHARS = 4_000
        const val MIN_THUMBNAIL_BYTES = 2_048L
        const val MAX_THUMBNAIL_BYTES = 8L * 1024L * 1024L
        val WORKFLOW_ID = Regex("(?m)^WORKFLOW:\\s*([A-Za-z0-9._-]{4,64})\\s*$")
        val PROJECT_ID = Regex("(?im)^PROJECT_ID:\\s*([A-Za-z0-9._-]{4,64})\\s*$")
        val FRAME_INDEX = Regex("(?im)^FRAME_INDEX:\\s*(\\d{1,12})\\s*$")
        val TITLE = Regex("(?im)^THUMBNAIL_TITLE:\\s*(.{1,200})$")
        val OUTPUT_PROJECT = Regex("(?m)^Project: ([A-Za-z0-9._-]{4,64})$")
        val OUTPUT_PATH = Regex("(?m)^File: (.+\\.jpg)$")
        val OUTPUT_BYTES = Regex("(?m)^Bytes: (\\d+)$")
        val OUTPUT_SHA = Regex("(?m)^SHA-256: ([a-fA-F0-9]{64})$")
    }
}
