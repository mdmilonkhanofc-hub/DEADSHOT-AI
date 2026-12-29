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
        val assets = CreatorTrustedAssetLibrary(File(root, "$projectId/assets"))
        val trust = CreatorResearchEvidenceLedger(File(root, projectId)).timelineTrustContext(assets)
        val provider = CreatorAndroidAssetFrameProvider(assets)
        val rendered = try {
            CreatorTimelineCanvasRenderer(provider).renderFrame(project, frameIndex, trust)
        } finally {
            provider.close()
        }

        // The skill contract requires three distinct thumbnail directions. Render each
        // from the same validated project frame so every option is reproducible.
        val runId = "${System.currentTimeMillis()}-${java.util.UUID.randomUUID().toString().take(8)}"
        val artifacts = mutableListOf<Triple<CreatorThumbnailVariant, File, String>>()
        try {
            require(CreatorThumbnailVariant.values().size >= 3) {
                "At least three thumbnail variants are required by the skill contract."
            }
            CreatorThumbnailVariant.values().forEach { variant ->
                val destination = File(outputDirectory, "thumbnail-$frameIndex-${variant.id}-$runId.jpg")
                val temporary = File(outputDirectory, destination.name + ".part")
                val image = try {
                    CreatorThumbnailImageRenderer.render(rendered.bitmap, title, variant)
                } finally {
                    // The renderer owns its output bitmap; the source frame is closed below.
                }
                try {
                    FileOutputStream(temporary).use { output ->
                        check(image.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                            "Android failed to encode the ${variant.id} thumbnail."
                        }
                        output.flush()
                        output.fd.sync()
                    }
                    require(temporary.length() in MIN_THUMBNAIL_BYTES..MAX_THUMBNAIL_BYTES) {
                        "Thumbnail ${variant.id} is empty or exceeds the bounded file size."
                    }
                    check(temporary.renameTo(destination)) {
                        "Could not atomically commit the ${variant.id} thumbnail."
                    }
                    artifacts += Triple(variant, destination, sha256(destination))
                } finally {
                    image.recycle()
                    temporary.delete()
                }
            }
        } catch (failure: Exception) {
            artifacts.forEach { (_, file, _) -> file.delete() }
            throw failure
        } finally {
            rendered.close()
        }

        val metadata = try {
            generate(
                ModelRequest(
                    prompt = "Create factual Bengali-first YouTube packaging for project '${project.title}'. " +
                        "Return at least three distinct thumbnail/title directions, an accurate description and non-misleading tags. " +
                        "The three rendered image variants are cinematic, editorial and minimal; explain the trade-offs. " +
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
            artifacts.forEach { (_, file, _) -> file.delete() }
            throw IllegalStateException(
                "Three thumbnail variants were rendered, but local metadata generation was unavailable. " +
                    "The combined thumbnail/metadata task is incomplete."
            )
        }

        Result.success(buildString {
            appendLine("[REAL THUMBNAIL SET GENERATED]")
            appendLine("Project: $projectId")
            appendLine("Frame: $frameIndex / ${project.durationFrames - 1L}")
            appendLine("Dimensions: ${THUMBNAIL_WIDTH}x${THUMBNAIL_HEIGHT} JPEG")
            appendLine("Variant count: ${artifacts.size}")
            appendLine("Overlay title: $title")
            appendLine("Metadata: generated by local model")
            appendLine(metadata)
            appendLine("THUMBNAIL_ARTIFACTS_BEGIN")
            artifacts.forEach { (variant, file, hash) ->
                appendLine("Thumbnail Variant: ${variant.id}")
                appendLine("File: ${file.canonicalPath}")
                appendLine("Bytes: ${file.length()}")
                appendLine("SHA-256: $hash")
            }
            appendLine("THUMBNAIL_ARTIFACTS_END")
            appendLine("Three local image files were created. Publishing remains a separate high-risk action.")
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
        val root = projectsRoot.canonicalFile
        val outputDirectory = File(root, "$projectId/thumbnails").canonicalFile
        val begin = output.indexOf("THUMBNAIL_ARTIFACTS_BEGIN\\n")
        val end = output.indexOf("\\nTHUMBNAIL_ARTIFACTS_END", begin + 1)
        require(begin >= 0 && end > begin) { "Thumbnail artifact manifest is missing." }
        val manifest = output.substring(begin + "THUMBNAIL_ARTIFACTS_BEGIN\\n".length, end)
        val records = OUTPUT_VARIANT.findAll(manifest).map { match ->
            val variant = match.groupValues[1]
            val rawPath = match.groupValues[2].trim()
            val expectedBytes = match.groupValues[3].toLongOrNull()
                ?: throw IllegalArgumentException("Thumbnail byte count is invalid.")
            val expectedHash = match.groupValues[4].lowercase()
            val file = File(rawPath).canonicalFile
            require(file.parentFile == outputDirectory) {
                "Thumbnail verification path escaped its project directory."
            }
            require(file.isFile && file.canRead() && file.length() == expectedBytes &&
                file.length() in MIN_THUMBNAIL_BYTES..MAX_THUMBNAIL_BYTES) {
                "Generated thumbnail $variant is missing, changed or outside the allowed size."
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            require(bounds.outWidth == THUMBNAIL_WIDTH && bounds.outHeight == THUMBNAIL_HEIGHT &&
                bounds.outMimeType.equals("image/jpeg", ignoreCase = true)) {
                "Generated thumbnail $variant is not the expected 1280x720 JPEG."
            }
            val actualHash = sha256(file)
            require(actualHash.equals(expectedHash, ignoreCase = true)) {
                "Generated thumbnail $variant checksum changed after rendering."
            }
            Triple(variant, file, actualHash)
        }.toList()
        val expectedVariants = CreatorThumbnailVariant.values().map { it.id }.toSet()
        require(records.size == expectedVariants.size &&
            records.map { it.first }.toSet() == expectedVariants) {
            "Thumbnail set is incomplete or contains duplicate variants."
        }
        val aggregateManifest = records.sortedBy { it.first }.joinToString("\\n") {
            "${it.first}:${it.second.name}:${it.second.length()}:${it.third}"
        }
        val aggregateHash = sha256(aggregateManifest.toByteArray(Charsets.UTF_8))
        return SkillVerificationReceipt.create(
            task = task,
            output = output,
            verifierId = "creator.thumbnail-set-filesystem-readback",
            verifierVersion = "1.0.0",
            artifactId = "$projectId:thumbnail-set",
            artifactSha256 = aggregateHash,
            evidenceReference = "thumbnail-set-readback:$projectId:$aggregateHash"
        )
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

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
        val OUTPUT_VARIANT = Regex(
            """(?m)^Thumbnail Variant: ([a-z_]+)\\nFile: (.+)\\nBytes: (\\d+)\\nSHA-256: ([a-fA-F0-9]{64})$"""
        )
    }
}
