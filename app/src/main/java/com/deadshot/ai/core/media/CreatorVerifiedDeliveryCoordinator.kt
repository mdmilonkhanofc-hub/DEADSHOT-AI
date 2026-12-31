package com.deadshot.ai.core.media

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CreatorVerifiedDeliveryResult(
    val finalExport: CreatorFinalExportArtifact,
    val documentaryQa: CreatorIndependentMediaQaReceipt,
    val shortsQa: List<CreatorIndependentMediaQaReceipt>,
    val packageReceipt: CreatorDeliveryPackageReceipt
)

/**
 * Composes the previously separate final-render, independent-QA, immutable-export
 * persistence and delivery-ZIP stages into one storage-backed production operation.
 *
 * It never creates an owner approval. The exact preview must already have a valid,
 * encrypted approval receipt saved by an explicit owner interaction before this runs.
 * Shorts and thumbnail files must already be staged inside this project's private folder.
 */
class CreatorVerifiedDeliveryCoordinator(
    projectsRootDirectory: File,
    private val timelineStore: CreatorTimelineProjectStore,
    private val approvalStore: CreatorPreviewApprovalStore,
    private val exportArtifactStore: CreatorPreviewArtifactStore,
    private val verifiedExport: CreatorVerifiedExportCoordinator = CreatorVerifiedExportCoordinator(),
    private val independentQa: CreatorIndependentMediaQa = CreatorIndependentMediaQa(),
    private val packager: CreatorDeliveryPackager = CreatorDeliveryPackager()
) {
    private val projectsRoot = projectsRootDirectory.canonicalFile

    suspend fun createDeliveryPackage(
        projectId: String,
        audioTracks: List<CreatorAudioMixTrack>,
        shorts: List<File>,
        metadataText: String,
        thumbnailOptions: List<File>,
        onProgress: ((stage: String, completed: Long, total: Long) -> Unit)? = null
    ): CreatorVerifiedDeliveryResult = withContext(Dispatchers.IO) {
        require(projectId.matches(PROJECT_ID)) { "Creator project ID is invalid." }
        require(shorts.size == 3) { "Exactly three completed Shorts MP4 files are required." }
        require(thumbnailOptions.size == 3 || thumbnailOptions.size == 5) {
            "Provide exactly three or five final thumbnail options."
        }
        require(metadataText.isNotBlank()) { "Final metadata and references are required." }

        val projectDirectory = File(projectsRoot, projectId).canonicalFile
        require(projectDirectory.parentFile == projectsRoot) { "Creator project directory escaped private storage." }
        require(projectDirectory.isDirectory) { "Creator project storage does not exist." }
        fun requireProjectFile(file: File, label: String): File {
            val canonical = file.canonicalFile
            require(canonical.toPath().startsWith(projectDirectory.toPath()) && canonical.isFile && canonical.canRead()) {
                "$label must be a readable file staged inside this Creator project."
            }
            return canonical
        }
        val stagedShorts = shorts.mapIndexed { index, file ->
            requireProjectFile(file, "Short ${index + 1}")
        }
        val stagedThumbnails = thumbnailOptions.mapIndexed { index, file ->
            requireProjectFile(file, "Thumbnail ${index + 1}")
        }
        val allInputs = stagedShorts + stagedThumbnails
        require(allInputs.map { it.canonicalPath }.distinct().size == allInputs.size) {
            "Shorts and thumbnail inputs must be distinct files."
        }

        val project = requireNotNull(timelineStore.load(projectId)) {
            "The encrypted Creator timeline does not exist."
        }
        val approval = requireNotNull(approvalStore.load(projectId)) {
            "Final export is locked: the owner has not approved the current preview."
        }
        require(approval.ownerConfirmed) { "An owner-confirmed preview receipt is required." }
        val timeline = CreatorTimelineProjectCodec.encode(project)
        val timelineSha = sha256(timeline)
        require(approval.timelineSha256.equals(timelineSha, ignoreCase = true)) {
            "The timeline changed after preview approval. Generate and approve the new preview."
        }

        val assets = CreatorTrustedAssetLibrary(File(projectDirectory, "assets"))
        val trust = CreatorResearchEvidenceLedger(projectDirectory).timelineTrustContext(assets)
        val renderDirectory = File(projectDirectory, "render")
        if (!renderDirectory.exists() && !renderDirectory.mkdirs()) {
            throw IOException("Could not create final-render storage.")
        }
        require(renderDirectory.isDirectory && renderDirectory.canWrite()) {
            "Final-render storage is not writable."
        }
        val finalPath = File(
            renderDirectory,
            "final-${timelineSha.take(16)}-${approval.previewSha256.take(16)}.mp4"
        )
        require(finalPath.canonicalFile.parentFile == renderDirectory.canonicalFile) {
            "Final export path escaped the project render directory."
        }

        val frameProvider = CreatorAndroidAssetFrameProvider(assets)
        val verified = try {
            verifiedExport.exportAndInspect(
                project = project,
                trust = trust,
                audioTracks = audioTracks,
                approval = approval,
                destination = finalPath,
                assetFrameProvider = frameProvider,
                onProgress = onProgress
            )
        } finally {
            frameProvider.close()
        }

        val persistedFinal = exportArtifactStore.saveFinal(
            projectId = projectId,
            timelineSha256 = timelineSha,
            previewSha256 = approval.previewSha256,
            qa = verified.qa
        )
        val shortReceipts = stagedShorts.map { independentQa.inspectStandalone(it) }
        require(shortReceipts.all { it.passed && it.issues.isEmpty() }) {
            "One or more Shorts failed independent media QA: " +
                shortReceipts.flatMap { it.issues }.joinToString { "${it.code}: ${it.message}" }
        }

        val packageDirectory = File(projectDirectory, "delivery")
        if (!packageDirectory.exists() && !packageDirectory.mkdirs()) {
            throw IOException("Could not create final-delivery storage.")
        }
        val packagePath = File(packageDirectory, "delivery-${persistedFinal.sha256.take(16)}.zip")
        val receipt = packager.packageFinal(
            CreatorDeliveryPackageRequest(
                finalDocumentary = persistedFinal.file,
                shorts = stagedShorts,
                metadataText = metadataText,
                thumbnailOptions = stagedThumbnails,
                videoQaReceipts = listOf(verified.qa) + shortReceipts
            ),
            packagePath
        )
        CreatorVerifiedDeliveryResult(
            finalExport = persistedFinal,
            documentaryQa = verified.qa,
            shortsQa = shortReceipts,
            packageReceipt = receipt
        )
    }

    private fun sha256(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        val PROJECT_ID = Regex("[A-Za-z0-9._-]{4,64}")
    }
}
