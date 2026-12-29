package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.media.CreatorAssetRights
import com.deadshot.ai.core.media.CreatorTrustedAssetLibrary
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException

/** Performs a real hash/provenance/owner-license-evidence audit on imported private assets. */
class CreatorRightsAuditSkill(
    private val profile: ProfessionalSkillProfile,
    private val projectsRoot: File
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the rights-audit engine." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_TASK_CHARS)
        val projectId = PROJECT_ID.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("PROJECT_ID is required for an asset-rights audit.")
        require(PROJECT_ID_VALUE.matches(projectId)) { "Project ID is invalid." }

        val projectRoot = projectsRoot.canonicalFile
        val assetDirectory = File(projectRoot, "$projectId/assets").canonicalFile
        require(assetDirectory.path.startsWith(projectRoot.path + File.separator)) {
            "Asset library path escaped the private Creator project directory."
        }
        val library = CreatorTrustedAssetLibrary(assetDirectory)
        val records = library.listRecords()
        val cleared = mutableListOf<String>()
        val unresolved = mutableListOf<String>()
        val rejected = mutableListOf<String>()

        records.forEach { record ->
            val resolved = runCatching { library.resolve(record.id) }.getOrNull()
            val integrityOkay = resolved != null && resolved.isFile && resolved.length() == record.byteCount
            when {
                !integrityOkay -> unresolved += "${record.id}: missing file or SHA-256 mismatch"
                record.rights == CreatorAssetRights.REJECTED ->
                    rejected += "${record.id}: owner explicitly rejected this asset"
                record.rights == CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE &&
                    !record.licenseEvidence.isNullOrBlank() &&
                    record.sourceReference.isNotBlank() ->
                    cleared += "${record.id}: hash verified; owner-recorded rights evidence present (${record.licenseEvidence.take(180)})"
                else ->
                    unresolved += "${record.id}: ${record.rights}; source=${record.sourceReference.take(140)}; licence evidence missing or not cleared"
            }
        }
        val allClear = records.isNotEmpty() && rejected.isEmpty() && unresolved.isEmpty()
        val reportText = buildString {
            appendLine("[CREATOR ASSET RIGHTS & INTEGRITY AUDIT]")
            appendLine("Project: $projectId")
            appendLine("Assets inspected: ${records.size}")
            if (records.isEmpty()) appendLine("No imported assets were found; clearance cannot be inferred from an empty library.")
            appendLine("Owner-cleared and hash-verified: ${cleared.size}")
            appendLine("Unresolved: ${unresolved.size}")
            appendLine("Rejected: ${rejected.size}")
            if (cleared.isNotEmpty()) {
                appendLine()
                appendLine("RECORDED CLEARANCE EVIDENCE (not a legal opinion):")
                cleared.forEach { appendLine("RECORDED · $it") }
            }
            if (unresolved.isNotEmpty()) {
                appendLine()
                appendLine("BLOCKING / UNRESOLVED:")
                unresolved.forEach { appendLine("HOLD · $it") }
            }
            if (rejected.isNotEmpty()) {
                appendLine()
                appendLine("REJECTED ASSETS:")
                rejected.forEach { appendLine("REJECTED · $it") }
            }
            appendLine()
            appendLine(if (allClear) "RESULT: PASS — all imported assets have a valid file hash and owner-recorded clearance evidence."
                else "RESULT: HOLD — no assets or unresolved/rejected assets; do not infer rights clearance for a commercial/final export.")
            append("This engine verifies stored provenance, byte integrity and recorded owner evidence; it does not independently determine copyright ownership or the legal validity of a licence.")
        }

        val outputDirectory = File(projectRoot, "$projectId/rights-audits").canonicalFile
        require(outputDirectory.path.startsWith(projectRoot.path + File.separator)) {
            "Rights audit output escaped the private Creator project directory."
        }
        if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the private rights-audit directory.")
        }
        val reportFile = File(outputDirectory, "rights-audit-${System.currentTimeMillis()}.txt")
        reportFile.writeText(reportText, Charsets.UTF_8)
        val hash = FileInputStreamCompat.sha256(reportFile)
        Result.success(
            reportText + "\nReport artifact: ${reportFile.canonicalPath}\nReport SHA-256: $hash"
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        const val MAX_TASK_CHARS = 4_000
        val PROJECT_ID = Regex("(?im)^PROJECT_ID:\\s*([A-Za-z0-9._-]{4,64})\\s*$")
        val PROJECT_ID_VALUE = Regex("^[A-Za-z0-9._-]{4,64}$")
    }
}

private object FileInputStreamCompat {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
