package com.deadshot.ai.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import com.deadshot.ai.di.AppContainer

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.media.CreatorAudioRole
import com.deadshot.ai.core.media.CreatorPcmWavReader
import com.deadshot.ai.core.media.CreatorSoundtrackManifestLoader
import com.deadshot.ai.core.skills.CreatorSoundDesignerSkill
import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.roundToLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.deadshot.ai.core.media.CreatorAudioMixTrack
import com.deadshot.ai.core.media.CreatorAndroidAssetFrameProvider
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import com.deadshot.ai.core.media.CreatorResearchEvidence
import com.deadshot.ai.core.media.CreatorClaimReviewStatus
import com.deadshot.ai.core.media.CreatorTrustedAssetLibrary
import com.deadshot.ai.core.media.CreatorTrustedAssetRecord
import com.deadshot.ai.core.media.CreatorAssetRights
import com.deadshot.ai.core.media.CreatorVerifiedExportCoordinator
import com.deadshot.ai.core.media.CreatorIndependentMediaQa
import com.deadshot.ai.core.media.CreatorMp4PreviewPipeline
import com.deadshot.ai.core.media.CreatorNarrationManifestLoader
import com.deadshot.ai.core.media.CreatorPreviewApproval
import com.deadshot.ai.core.media.CreatorPreviewApprovalStore
import com.deadshot.ai.core.media.CreatorPreviewArtifactStore
import com.deadshot.ai.core.media.CreatorPreviewArtifact
import com.deadshot.ai.core.media.CreatorFinalExportArtifact
import com.deadshot.ai.core.media.CreatorTimelineProject
import com.deadshot.ai.core.media.CreatorTimelineClaimMapper
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorTimelineTrustContext
import com.deadshot.ai.core.media.CreatorTimelineValidator
import com.deadshot.ai.core.workflow.AndroidKeystoreCreatorProjectDataProtector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Streams owner-selected Creator delivery inputs into a project-private directory.
 * No arbitrary byte ceiling is imposed; the copy stops only when device storage is
 * insufficient or the Android/provider stream fails.
 */
private suspend fun stageCreatorDeliveryMedia(
    context: Context,
    projectRoot: File,
    uri: Uri,
    slot: String,
    index: Int,
    allowedMimeTypes: Set<String>
): File = withContext(Dispatchers.IO) {
    require(slot in setOf("shorts", "thumbnails") && index in 1..5) {
        "Creator delivery input slot is invalid."
    }
    val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
    require(mime != null && mime in allowedMimeTypes) {
        "Unsupported delivery input type: ${mime ?: "unknown"}."
    }
    val extension = when (mime) {
        "video/mp4" -> "mp4"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> throw IllegalArgumentException("Unsupported delivery media type.")
    }
    val root = projectRoot.canonicalFile
    if (!root.exists() && !root.mkdirs()) throw IOException("Could not create private Creator project storage.")
    require(root.isDirectory && root.canWrite()) { "Creator project storage is not writable." }
    val directory = File(root, "delivery-input/$slot").canonicalFile
    require(directory.toPath().startsWith(root.toPath())) { "Delivery input directory escaped its project." }
    if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create delivery input storage.")
    val suffix = UUID.randomUUID().toString().replace("-", "").take(12)
    val destination = File(directory, "$slot-$index-$suffix.$extension")
    val partial = File(directory, ".${destination.name}.part")
    try {
        val source = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Android could not open the selected delivery input.")
        source.use { input ->
            FileOutputStream(partial).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(android.os.StatFs(directory.absolutePath).availableBytes >= count.toLong()) {
                        "Device storage is exhausted; the incomplete delivery input was discarded."
                    }
                    output.write(buffer, 0, count)
                }
                output.flush()
                output.fd.sync()
            }
        }
        require(partial.isFile && partial.length() > 0L) { "The selected delivery input is empty." }
        Files.move(
            partial.toPath(),
            destination.toPath(),
            StandardCopyOption.ATOMIC_MOVE
        )
        destination
    } catch (failure: Exception) {
        partial.delete()
        destination.delete()
        throw failure
    }
}

private data class LoadedCreatorPreviewState(
    val project: CreatorTimelineProject?,
    val narration: com.deadshot.ai.core.media.CreatorNarrationManifest?,
    val artifact: CreatorPreviewArtifact?,
    val finalExport: CreatorFinalExportArtifact?,
    val approval: CreatorPreviewApproval?,
    val trust: CreatorTimelineTrustContext,
    val evidence: List<CreatorResearchEvidence>
)

private fun creatorFileSha256(file: File): String {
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

private fun creatorTimelineSha256(project: CreatorTimelineProject): String =
    java.security.MessageDigest.getInstance("SHA-256")
        .digest(com.deadshot.ai.core.media.CreatorTimelineProjectCodec.encode(project).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

/**
 * Project-bound Creator preview and final-export surface.
 *
 * This screen loads only previously persisted structured timeline data. It will not translate
 * storyboard prose into clips or invent trusted evidence, licensed assets, decoded footage or audio.
 */
@Composable
fun CreatorStudioScreen(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<CreatorTimelineProject>>(emptyList()) }
    var selectedProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Loading saved Motion Studio projects…") }

    fun refreshProjects() {
        scope.launch {
            loading = true
            try {
                projects = withContext(Dispatchers.IO) {
                    container.creatorTimelineProjectStore.listProjectIds().mapNotNull { id ->
                        runCatching { container.creatorTimelineProjectStore.load(id) }.getOrNull()
                    }
                }
                status = if (projects.isEmpty()) {
                    "No saved structured timeline was found. Ask DEADSHOT to create a Motion Studio project, then refresh this list."
                } else {
                    "${projects.size} saved timeline project(s)."
                }
            } catch (failure: Exception) {
                status = failure.message ?: "The saved project list could not be loaded."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(container) { refreshProjects() }

    val selected = selectedProjectId
    if (selected != null) {
        CreatorTimelinePreviewScreen(
            projectId = selected,
            container = container,
            modifier = modifier,
            onBack = {
                selectedProjectId = null
                refreshProjects()
            }
        )
    } else {
        Column(
            modifier = modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("CREATOR STUDIO", style = MaterialTheme.typography.titleLarge, color = DeadshotDesignTokens.CreatorPreviewColors.text)
                OutlinedButton(onClick = ::refreshProjects, enabled = !loading) {
                    Text(if (loading) "LOADING…" else "REFRESH")
                }
            }
            Text(
                "Saved encrypted timelines · local preview · owner approval · independent final-media QA.",
                color = DeadshotDesignTokens.CreatorPreviewColors.muted,
                fontSize = 11.sp
            )
            Text(status, color = DeadshotDesignTokens.CreatorPreviewColors.muted, fontSize = 11.sp)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(projects, key = { it.id }) { project ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.panel)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(project.title, color = DeadshotDesignTokens.CreatorPreviewColors.text, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${project.id} · ${project.clips.size} clip(s) · ${project.canvas.width}×${project.canvas.height}",
                                color = DeadshotDesignTokens.CreatorPreviewColors.muted,
                                fontSize = 10.sp
                            )
                            OutlinedButton(
                                onClick = { selectedProjectId = project.id },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("OPEN MOTION STUDIO") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CreatorTimelinePreviewScreen(
    projectId: String,
    container: AppContainer,
    modifier: Modifier = Modifier,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    // Reuse the exact encrypted stores and Keystore alias configured by AppContainer.
    // Reconstructing them with a default alias would make existing project data unreadable.
    val timelineStore = container.creatorTimelineProjectStore
    val approvalStore = container.creatorPreviewApprovalStore
    val previewArtifactStore = container.creatorPreviewArtifactStore
    val projectsRoot = container.creatorProjectsRoot
    val previewPipeline = remember { CreatorMp4PreviewPipeline() }
    val assetLibrary = remember(projectId) { CreatorTrustedAssetLibrary(File(projectsRoot, "$projectId/assets")) }
    val evidenceLedger = remember(projectId) { CreatorResearchEvidenceLedger(File(projectsRoot, projectId)) }
    val verifiedExportCoordinator = remember { CreatorVerifiedExportCoordinator() }
    val soundDesigner = remember(context) {
        CreatorSoundDesignerSkill(
            profile = ProfessionalSkillCatalog.runtimeProfiles().single { it.id == "sound_designer" },
            projectsRootDirectory = projectsRoot
        )
    }
    val scope = rememberCoroutineScope()
    val videoView = remember(context) { VideoView(context) }

    var project by remember(projectId) { mutableStateOf<CreatorTimelineProject?>(null) }
    var narrationTracks by remember(projectId) { mutableStateOf<List<CreatorAudioMixTrack>>(emptyList()) }
    var narrationVoice by remember(projectId) { mutableStateOf("") }
    var artifact by remember(projectId) { mutableStateOf<CreatorPreviewArtifact?>(null) }
    var approval by remember(projectId) { mutableStateOf<CreatorPreviewApproval?>(null) }
    var trust by remember(projectId) { mutableStateOf(CreatorTimelineTrustContext()) }
    var evidenceRecords by remember(projectId) { mutableStateOf<List<CreatorResearchEvidence>>(emptyList()) }
    var claimMappingDrafts by remember(projectId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var assetRecords by remember(projectId) { mutableStateOf<List<CreatorTrustedAssetRecord>>(emptyList()) }
    var licenseEvidenceText by remember(projectId) { mutableStateOf("") }
    var assetDescriptionText by remember(projectId) { mutableStateOf("") }
    var soundtrackRole by remember(projectId) { mutableStateOf("MUSIC") }
    var soundtrackRightsReference by remember(projectId) { mutableStateOf("") }
    var soundtrackGain by remember(projectId) { mutableStateOf("0.25") }
    var soundtrackOwnerApproved by remember(projectId) { mutableStateOf(false) }
    var soundtrackStemCount by remember(projectId) { mutableStateOf(0) }
    var soundDesignSummary by remember(projectId) { mutableStateOf("No sound-design master generated for this project yet.") }
    var clipTimingDrafts by remember(projectId) { mutableStateOf<Map<String, Pair<String, String>>>(emptyMap()) }
    var finalFile by remember(projectId) { mutableStateOf<File?>(null) }
    var busy by remember(projectId) { mutableStateOf(false) }
    var reviewed by remember(projectId) { mutableStateOf(false) }
    var stage by remember(projectId) { mutableStateOf("Loading saved timeline…") }
    var progress by remember(projectId) { mutableStateOf(0f) }
    var errorMessage by remember(projectId) { mutableStateOf("") }
    var renderJob by remember(projectId) { mutableStateOf<Job?>(null) }
    var stagedShorts by remember(projectId) { mutableStateOf<List<File>>(emptyList()) }
    var stagedThumbnails by remember(projectId) { mutableStateOf<List<File>>(emptyList()) }
    var packageMetadataText by remember(projectId) { mutableStateOf("") }
    var deliveryArchive by remember(projectId) { mutableStateOf<File?>(null) }
    var deliveryArchiveSha256 by remember(projectId) { mutableStateOf("") }
    val deliveryShortsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.size != 3) {
            errorMessage = "Select exactly three completed MP4 Shorts."
        } else if (!busy) {
            renderJob = scope.launch {
                busy = true
                errorMessage = ""
                try {
                    val staged = uris.mapIndexed { index, uri ->
                        stageCreatorDeliveryMedia(
                            context, File(projectsRoot, projectId), uri, "shorts", index + 1,
                            setOf("video/mp4")
                        )
                    }
                    stagedShorts = staged
                    deliveryArchive = null
                    stage = "Three Shorts imported to private project storage. Independent media QA runs during package creation."
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Shorts import failed."
                } finally {
                    busy = false
                }
            }
        }
    }
    val deliveryThumbnailsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.size != 3 && uris.size != 5) {
            errorMessage = "Select exactly three or five thumbnail images."
        } else if (!busy) {
            renderJob = scope.launch {
                busy = true
                errorMessage = ""
                try {
                    val staged = uris.mapIndexed { index, uri ->
                        stageCreatorDeliveryMedia(
                            context, File(projectsRoot, projectId), uri, "thumbnails", index + 1,
                            setOf("image/jpeg", "image/png", "image/webp")
                        )
                    }
                    stagedThumbnails = staged
                    deliveryArchive = null
                    stage = "${staged.size} thumbnail option(s) imported to private project storage."
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Thumbnail import failed."
                } finally {
                    busy = false
                }
            }
        }
    }
    val deliveryExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val selectedArchive = deliveryArchive
        if (uri != null && selectedArchive?.isFile == true) {
            renderJob = scope.launch {
                busy = true
                errorMessage = ""
                try {
                    withContext(Dispatchers.IO) {
                        val target = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("The selected ZIP destination could not be opened.")
                        target.use { output ->
                            selectedArchive.inputStream().buffered(64 * 1024).use { input ->
                                input.copyTo(output, 64 * 1024)
                                output.flush()
                            }
                        }
                    }
                    stage = "Verified delivery ZIP copied to the selected device location."
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Could not export the delivery ZIP."
                } finally {
                    busy = false
                }
            }
        }
    }
    val finalExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        val selectedFile = finalFile
        if (uri != null && selectedFile?.isFile == true) {
            renderJob = scope.launch {
                busy = true
                errorMessage = ""
                try {
                    withContext(Dispatchers.IO) {
                        val target = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("The selected export destination could not be opened.")
                        target.use { output ->
                            selectedFile.inputStream().buffered(64 * 1024).use { input ->
                                input.copyTo(output, 64 * 1024)
                                output.flush()
                            }
                        }
                    }
                    stage = "Final MP4 copied to the selected device location."
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Could not export the final MP4."
                } finally {
                    busy = false
                }
            }
        }
    }


    LaunchedEffect(projectId) {
        val loaded = withContext(Dispatchers.IO) {
            val saved = timelineStore.load(projectId)
            val narration = CreatorNarrationManifestLoader.loadLatest(File(context.filesDir, "creator-projects"), projectId)
            val savedArtifact = saved?.let {
                runCatching { previewArtifactStore.load(projectId, creatorTimelineSha256(it)) }.getOrNull()
            }
            val storedApproval = runCatching { approvalStore.load(projectId) }.getOrNull()
            val savedApproval = storedApproval?.takeIf {
                savedArtifact != null &&
                    it.previewSha256.equals(savedArtifact.sha256, ignoreCase = true) &&
                    it.timelineSha256.equals(savedArtifact.timelineSha256, ignoreCase = true)
            }
            val trustSnapshot = evidenceLedger.timelineTrustContext(assetLibrary)
            val savedFinal = savedArtifact?.let {
                if (saved != null && CreatorTimelineValidator.validate(saved, trustSnapshot).mayRenderFinal) {
                    runCatching { previewArtifactStore.loadFinal(projectId, it.timelineSha256, it.sha256) }.getOrNull()
                } else null
            }
            val evidence = evidenceLedger.listRecords()
            assetRecords = assetLibrary.listRecords()
            val soundtrackLoad = runCatching {
                CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(
                    File(context.filesDir, "creator-projects"), projectId
                )
            }
            val soundtrackStems = soundtrackLoad.getOrDefault(emptyList())
            soundtrackStemCount = soundtrackStems.size
            val master = File(projectsRoot, "$projectId/generated/audio/narration-master.wav")
            soundDesignSummary = when {
                soundtrackLoad.isFailure -> "Soundtrack manifest blocked: ${soundtrackLoad.exceptionOrNull()?.message ?: "invalid manifest"}"
                master.isFile -> "Sound-design master available · ${master.length() / 1024L} KB · ${soundtrackStems.size} owner-approved stem(s)."
                else -> "No sound-design master generated yet · ${soundtrackStems.size} owner-approved stem(s) available."
            }
            LoadedCreatorPreviewState(saved, narration, savedArtifact, savedFinal, savedApproval, trustSnapshot, evidence)
        }
        val narrationManifest = loaded.narration
        project = loaded.project
        narrationTracks = narrationManifest?.chunks.orEmpty()
        narrationVoice = narrationManifest?.voiceName.orEmpty()
        artifact = loaded.artifact
        finalFile = loaded.finalExport?.file
        approval = loaded.approval
        trust = loaded.trust
        evidenceRecords = loaded.evidence
        stage = when {
            loaded.project == null -> "No structured timeline has been saved for this project."
            narrationManifest == null -> "Timeline loaded, but no verified offline narration WAV manifest exists yet."
            loaded.finalExport != null -> "A saved final MP4 with independent QA is available for this exact timeline and preview."
            loaded.artifact != null -> "A saved editor-generated review preview is ready. Watch it before approving."
            else -> "Timeline and offline narration loaded. Generate a review preview."
        }
        narrationManifest?.let { manifest ->
            val duration = manifest.totalOutputFrames * 1_000L / 48_000L
            stage += " Narration: ${manifest.chunks.size} WAV chunks · ${duration / 60_000L}m ${duration / 1_000L % 60L}s."
        }
    }

    suspend fun activePreviewAudioTracks(): List<CreatorAudioMixTrack> = withContext(Dispatchers.IO) {
        val projectsRoot = File(context.filesDir, "creator-projects").canonicalFile
        val master = File(projectsRoot, "$projectId/generated/audio/narration-master.wav").canonicalFile
        require(master.toPath().startsWith(projectsRoot.toPath())) {
            "Sound-design master escaped private project storage."
        }
        if (!master.isFile) {
            if (soundtrackStemCount > 0) {
                throw IllegalStateException("Owner-approved soundtrack stems exist but have not been mixed. Run LOCAL SOUND DESIGN / MIX before rendering.")
            }
            return@withContext narrationTracks
        }
        val format = CreatorPcmWavReader.inspect(master)
        require(format.sampleRate == 48_000 && format.channels == 2 && format.bitsPerSample == 16) {
            "Sound-design master must be 48 kHz stereo 16-bit PCM."
        }
        listOf(CreatorAudioMixTrack(master, CreatorAudioRole.NARRATION))
    }

    fun runSoundDesign() {
        if (busy || narrationTracks.isEmpty()) return
        busy = true
        errorMessage = ""
        stage = "Verifying narration and soundtrack stems, then mixing PCM audio…"
        renderJob = scope.launch {
            try {
                val stems = withContext(Dispatchers.IO) {
                    CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(
                        File(context.filesDir, "creator-projects"), projectId
                    )
                }
                val result = withContext(Dispatchers.IO) {
                    soundDesigner.execute(
                        BrainTask(
                            id = "sound-design-${UUID.randomUUID()}",
                            instruction = "WORKFLOW: $projectId\\nCURRENT STEP: sound_design",
                            skillId = "sound_designer"
                        )
                    ).getOrThrow()
                }
                soundtrackStemCount = stems.size
                soundDesignSummary = result.lines().filter {
                    it.startsWith("Format:") || it.startsWith("Duration:") ||
                        it.startsWith("Owner-approved soundtrack") || it.startsWith("Music / ambience / SFX:") ||
                        it.startsWith("Measured peak:") || it.startsWith("SHA-256:")
                }.joinToString("\\n")
                stage = "PCM soundtrack mix and peak master generated. Review the measured metrics before preview."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Sound-design mix failed."
                stage = "Sound-design mix blocked or failed."
            } finally {
                busy = false
            }
        }
    }

    val projectValue = project
    val validator = remember(projectValue) {
        projectValue?.let { com.deadshot.ai.core.media.CreatorTimelineValidator.validate(it, trust) }
    }
    val canPreview = projectValue != null && narrationTracks.isNotEmpty() &&
        validator?.mayRenderPreview == true && !busy
    val canFinalRender = projectValue != null && narrationTracks.isNotEmpty() &&
        approval?.ownerConfirmed == true && validator?.mayRenderFinal == true && !busy

    fun runPreview() {
        val selected = project ?: return
        errorMessage = ""
        busy = true
        reviewed = false
        approval = null
        finalFile = null
        stage = "Preparing proxy preview…"
        progress = 0f
        videoView.stopPlayback()
        renderJob?.cancel()
        renderJob = scope.launch {
            try {
                val previewDirectory = File(
                    context.filesDir,
                    "creator-projects/preview-approvals/$projectId/previews"
                )
                if (!previewDirectory.exists() && !previewDirectory.mkdirs()) {
                    throw IllegalStateException("Could not create the private preview directory.")
                }
                val destination = File(previewDirectory, "review-preview.mp4")
                val frameProvider = CreatorAndroidAssetFrameProvider(assetLibrary)
                val generated = try {
                    previewPipeline.renderPreview(
                        project = selected,
                        trust = trust,
                        audioTracks = activePreviewAudioTracks(),
                        destination = destination,
                        assetFrameProvider = frameProvider,
                        onProgress = { label, completed, total ->
                            scope.launch(Dispatchers.Main.immediate) {
                                stage = label
                                progress = if (total > 0L) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f
                            }
                        }
                    )
                } finally {
                    frameProvider.close()
                }
                withContext(Dispatchers.IO) { previewArtifactStore.save(generated) }
                artifact = generated
                stage = "Preview ready. Watch it before approving."
                progress = 1f
            } catch (cancelled: CancellationException) {
                stage = "Preview generation cancelled."
                throw cancelled
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Preview generation failed."
                stage = "Preview blocked or failed."
            } finally {
                busy = false
            }
        }
    }

    val assetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            renderJob = scope.launch {
                busy = true
                try {
                    val imported = withContext(Dispatchers.IO) {
                        val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
                        val extension = when (mime) {
                            "image/jpeg" -> "jpg"
                            "image/png" -> "png"
                            "image/webp" -> "webp"
                            "video/mp4" -> "mp4"
                            "video/webm" -> "webm"
                            else -> throw IllegalArgumentException("Unsupported media type: ${mime ?: "unknown"}")
                        }
                        val temporary = File.createTempFile("deadshot-import-", ".$extension", context.cacheDir)
                        try {
                            val input = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Selected media could not be opened.")
                            input.use { source -> FileOutputStream(temporary).use { target -> source.copyTo(target); target.fd.sync() } }
                            assetLibrary.importAsset(
                                source = temporary,
                                id = "asset-${System.currentTimeMillis()}",
                                sourceReference = "${assetDescriptionText.trim()} | selected source URI: $uri"
                            )
                        } finally { temporary.delete() }
                    }
                    assetRecords = withContext(Dispatchers.IO) { assetLibrary.listRecords() }
                    assetDescriptionText = ""
                    stage = "Imported ${imported.id}. AI matching uses your description; rights remain UNREVIEWED until you provide license evidence."
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Asset import failed."
                } finally { busy = false }
            }
        }
    }

    val soundtrackStemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            renderJob = scope.launch {
                busy = true
                errorMessage = ""
                try {
                    val imported = withContext(Dispatchers.IO) {
                        require(soundtrackOwnerApproved) {
                            "Confirm that you own this stem or have permission to use it in this project."
                        }
                        val rightsReference = soundtrackRightsReference.trim()
                        require(Regex("^(https?://\\S{8,450}|owner-created:[A-Za-z0-9._:/-]{3,450}|public-domain:[A-Za-z0-9._:/-]{3,450}|licensed-purchase:[A-Za-z0-9._:/-]{3,450})$").matches(rightsReference)) {
                            "Provide a source URL or owner-created/public-domain/licensed-purchase provenance reference."
                        }
                        val gain = soundtrackGain.toFloatOrNull()
                        require(gain != null && gain.isFinite() && gain in 0f..4f) {
                            "Stem gain must be between 0 and 4."
                        }
                        require(soundtrackRole in setOf("MUSIC", "AMBIENCE", "SOUND_EFFECT")) {
                            "Select a valid soundtrack role."
                        }
                        val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
                        require(mime in setOf("audio/wav", "audio/x-wav", "audio/wave")) {
                            "Select an uncompressed PCM WAV soundtrack file."
                        }
                        val projectsRoot = File(context.filesDir, "creator-projects").canonicalFile
                        val projectRoot = File(projectsRoot, projectId).canonicalFile
                        require(projectRoot.toPath().startsWith(projectsRoot.toPath()) && projectRoot != projectsRoot) {
                            "Soundtrack project path escaped private storage."
                        }
                        val audioDirectory = File(projectRoot, "generated/audio").canonicalFile
                        require(audioDirectory.toPath().startsWith(projectRoot.toPath())) {
                            "Soundtrack audio path escaped the project."
                        }
                        val stemDirectory = File(audioDirectory, "audio-stems").canonicalFile
                        require(stemDirectory.toPath().startsWith(audioDirectory.toPath())) {
                            "Soundtrack stem path escaped the project."
                        }
                        if (!stemDirectory.exists() && !stemDirectory.mkdirs()) {
                            throw IllegalStateException("Could not create the private soundtrack stem directory.")
                        }

                        val manifestFile = File(audioDirectory, "soundtrack-manifest.json")
                        val manifest = if (manifestFile.isFile) {
                            require(manifestFile.length() in 1..(256 * 1024L)) { "Existing soundtrack manifest is oversized." }
                            org.json.JSONObject(manifestFile.readText(Charsets.UTF_8)).also {
                                require(it.getInt("schema_version") == 1 && it.getString("project_id") == projectId)
                            }
                        } else {
                            org.json.JSONObject().put("schema_version", 1).put("project_id", projectId)
                        }
                        val stems = manifest.optJSONArray("stems") ?: org.json.JSONArray()
                        require(stems.length() < 24) { "This project already has the maximum of 24 soundtrack stems." }
                        val stemId = "stem-" + UUID.randomUUID().toString().replace("-", "").take(20)
                        val fileName = "$stemId.wav"
                        val partial = File.createTempFile(".$stemId-", ".part", stemDirectory)
                        val destination = File(stemDirectory, fileName)
                        val manifestTemp = File(audioDirectory, ".soundtrack-manifest.tmp")
                        var finalStem: File? = null
                        try {
                            val expectedLength = runCatching {
                                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                            }.getOrDefault(-1L)
                            if (expectedLength > 0L && stemDirectory.usableSpace < expectedLength) {
                                throw IOException(
                                    "Not enough free storage for this soundtrack stem. Required $expectedLength bytes; " +
                                        "available ${stemDirectory.usableSpace} bytes."
                                )
                            }

                            val input = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Selected audio could not be opened.")
                            var importedBytes = 0L
                            input.use { source ->
                                FileOutputStream(partial).use { target ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        val count = source.read(buffer)
                                        if (count < 0) break
                                        importedBytes = try {
                                            Math.addExact(importedBytes, count.toLong())
                                        } catch (overflow: ArithmeticException) {
                                            throw IOException("Soundtrack byte count exceeded the supported file-system range.", overflow)
                                        }
                                        if (expectedLength > 0L && importedBytes > expectedLength) {
                                            throw IOException("Soundtrack source grew beyond its reported size during import.")
                                        }
                                        val availableBytes = stemDirectory.usableSpace
                                        if (availableBytes < count.toLong()) {
                                            throw IOException(
                                                "Soundtrack import stopped because available storage was exhausted. " +
                                                    "Remaining $availableBytes bytes; next chunk $count bytes."
                                            )
                                        }
                                        target.write(buffer, 0, count)
                                    }
                                    target.flush()
                                    target.fd.sync()
                                }
                            }
                            if (expectedLength > 0L && importedBytes != expectedLength) {
                                throw IOException("Soundtrack source changed while it was being imported.")
                            }
                            require(importedBytes > 0L) { "Selected soundtrack file is empty." }
                            CreatorPcmWavReader.inspect(partial)
                            val stemSha256 = creatorFileSha256(partial)
                            java.nio.file.Files.move(
                                partial.toPath(), destination.toPath(),
                                java.nio.file.StandardCopyOption.ATOMIC_MOVE
                            )
                            finalStem = destination

                            stems.put(
                                org.json.JSONObject()
                                    .put("id", stemId)
                                    .put("path", "generated/audio/audio-stems/$fileName")
                                    .put("role", soundtrackRole)
                                    .put("size_bytes", destination.length())
                                    .put("sha256", stemSha256)
                                    .put("owner_approved", true)
                                    .put("rights_reference", rightsReference)
                                    .put("start_frame", 0)
                                    .put("gain", gain.toDouble())
                            )
                            manifest.put("stems", stems)
                            FileOutputStream(manifestTemp).use { output ->
                                output.write(manifest.toString().toByteArray(Charsets.UTF_8))
                                output.fd.sync()
                            }
                            val committed = File(audioDirectory, "soundtrack-manifest.json")
                            try {
                                java.nio.file.Files.move(
                                    manifestTemp.toPath(), committed.toPath(),
                                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                                )
                            } catch (_: Exception) {
                                java.nio.file.Files.move(
                                    manifestTemp.toPath(), committed.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                                )
                            }
                            File(audioDirectory, "narration-master.wav").delete()
                            File(audioDirectory, "narration-mix.wav").delete()
                            stemId to destination.length()
                        } catch (failure: Exception) {
                            manifestTemp.delete()
                            finalStem?.delete()
                            throw failure
                        } finally {
                            partial.delete()
                        }
                    }
                    soundtrackStemCount = withContext(Dispatchers.IO) {
                        CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(
                            File(context.filesDir, "creator-projects"), projectId
                        ).size
                    }
                    soundDesignSummary = "Imported ${imported.first} (${imported.second / 1024L} KB) WAV stem; run SOUND DESIGN MIX before rendering."
                    stage = "Soundtrack WAV saved privately with SHA-256. Source provenance is recorded; legal clearance is still a separate review."
                    soundtrackOwnerApproved = false
                    soundtrackRightsReference = ""
                } catch (failure: Exception) {
                    errorMessage = failure.message ?: "Soundtrack import failed."
                } finally {
                    busy = false
                }
            }
        }
    }

    fun clearAssetRights(assetId: String) {
        val evidence = licenseEvidenceText.trim()
        if (evidence.isBlank() || busy) return
        renderJob = scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    assetLibrary.setRights(assetId, CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE, evidence)
                }
                assetRecords = withContext(Dispatchers.IO) { assetLibrary.listRecords() }
                trust = withContext(Dispatchers.IO) { evidenceLedger.timelineTrustContext(assetLibrary) }
                licenseEvidenceText = ""
                stage = "Commercial rights evidence saved for $assetId; timeline trust recalculated."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Asset rights review failed."
            } finally { busy = false }
        }
    }

    fun reviewEvidence(claimId: String, status: CreatorClaimReviewStatus) {
        if (busy) return
        busy = true
        renderJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    evidenceLedger.review(claimId, status, "Project owner", System.currentTimeMillis())
                }
                evidenceRecords = withContext(Dispatchers.IO) { evidenceLedger.listRecords() }
                val updatedTrust = withContext(Dispatchers.IO) { evidenceLedger.timelineTrustContext(assetLibrary) }
                trust = updatedTrust
                if (project?.let { CreatorTimelineValidator.validate(it, updatedTrust).mayRenderFinal } != true) {
                    finalFile = null
                }
                stage = "Evidence review saved. Timeline trust has been recalculated."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Evidence review failed."
            } finally {
                busy = false
            }
        }
    }

    fun saveBeatClaimMapping(beatId: String, rawIds: String) {
        val selected = project ?: return
        val verifiedIds = evidenceRecords
            .filter { it.status == CreatorClaimReviewStatus.VERIFIED }
            .map { it.claimId }
            .toSet()
        val requestedIds = rawIds.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val unknown = requestedIds.filter { it !in verifiedIds }
        if (unknown.isNotEmpty()) {
            errorMessage = "Only owner-verified claim IDs can be linked: ${unknown.joinToString()}"
            return
        }
        val updated = try {
            CreatorTimelineClaimMapper.mapVerifiedClaims(
                project = selected,
                beatId = beatId,
                claimIds = requestedIds,
                verifiedClaimIds = verifiedIds
            )
        } catch (failure: IllegalArgumentException) {
            errorMessage = failure.message ?: "Research mapping is invalid."
            return
        }
        busy = true
        errorMessage = ""
        renderJob = scope.launch {
            try {
                withContext(Dispatchers.IO) { timelineStore.save(updated) }
                project = updated
                artifact = null
                approval = null
                finalFile = null
                reviewed = false
                stage = "Research mapping saved. The previous preview approval was invalidated; generate and review a new preview."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Could not save research claim mapping."
            } finally {
                busy = false
            }
        }
    }

    fun saveClipTiming(clipId: String, startSecondsText: String, durationSecondsText: String) {
        val selected = project ?: return
        if (busy) return
        val clip = selected.clips.firstOrNull { it.id == clipId } ?: run {
            errorMessage = "The selected timeline clip no longer exists."
            return
        }
        if (!clip.track.isVisual) {
            errorMessage = "Only visual clips can be edited here. Narration remains aligned to its verified audio manifest."
            return
        }
        val fps = selected.canvas.frameRateNumerator.toDouble() / selected.canvas.frameRateDenominator.toDouble()
        val startSeconds = startSecondsText.toDoubleOrNull()
        val durationSeconds = durationSecondsText.toDoubleOrNull()
        if (startSeconds == null || durationSeconds == null ||
            !startSeconds.isFinite() || !durationSeconds.isFinite() ||
            startSeconds < 0.0 || durationSeconds <= 0.0
        ) {
            errorMessage = "Enter valid non-negative start seconds and a positive duration."
            return
        }
        val startFrame = (startSeconds * fps).roundToLong()
        val durationFrames = (durationSeconds * fps).roundToLong()
        val endFrame = runCatching { Math.addExact(startFrame, durationFrames) }.getOrNull()
        if (durationFrames < 1L || endFrame == null || endFrame > selected.durationFrames) {
            errorMessage = "Clip timing must fit inside the project duration."
            return
        }
        val relatedBeats = selected.narrationBeats.filter { it.id in clip.beatIds }
        if (relatedBeats.isNotEmpty()) {
            val beatStart = relatedBeats.minOf { it.startFrame }
            val beatEnd = relatedBeats.maxOf { Math.addExact(it.startFrame, it.durationFrames) }
            if (startFrame < beatStart || endFrame > beatEnd) {
                errorMessage = "Keep the clip inside its linked narration beat range ($beatStart–$beatEnd frames)."
                return
            }
        }
        val updated = selected.copy(
            clips = selected.clips.map { old ->
                if (old.id == clipId) old.copy(startFrame = startFrame, durationFrames = durationFrames) else old
            }
        )
        busy = true
        errorMessage = ""
        renderJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    timelineStore.save(updated)
                    approvalStore.revoke(projectId)
                }
                project = updated
                artifact = null
                approval = null
                finalFile = null
                reviewed = false
                clipTimingDrafts = clipTimingDrafts - clipId
                stage = "Clip timing saved as a new encrypted timeline revision. Previous preview approval revoked; render a new preview."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Could not save the timeline revision."
            } finally {
                busy = false
            }
        }
    }

    fun approvePreview() {
        val generated = artifact ?: return
        if (!reviewed || busy) return
        busy = true
        errorMessage = ""
        renderJob = scope.launch {
            try {
                val receipt = generated.approveByOwner()
                withContext(Dispatchers.IO) { approvalStore.save(receipt) }
                approval = receipt
                stage = "Owner approval saved. Final 2K render is unlocked."
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Could not save preview approval."
            } finally {
                busy = false
            }
        }
    }

    fun renderFinal() {
        val selected = project ?: return
        val receipt = approval ?: return
        errorMessage = ""
        busy = true
        stage = "Preparing final documentary export…"
        progress = 0f
        renderJob?.cancel()
        renderJob = scope.launch {
            try {
                val outputDirectory = File(context.filesDir, "creator-projects/$projectId/render")
                if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
                    throw IllegalStateException("Could not create the final-render directory.")
                }
                val timelineHash = creatorTimelineSha256(selected)
                val destination = File(
                    outputDirectory,
                    "final-documentary-${timelineHash.take(12)}-${receipt.previewSha256.take(12)}.mp4"
                )
                val frameProvider = CreatorAndroidAssetFrameProvider(assetLibrary)
                val verified = try {
                    verifiedExportCoordinator.exportAndInspect(
                        project = selected,
                        trust = trust,
                        audioTracks = activePreviewAudioTracks(),
                        approval = receipt,
                        destination = destination,
                        assetFrameProvider = frameProvider,
                        onProgress = { label, completed, total ->
                            scope.launch(Dispatchers.Main.immediate) {
                                stage = label
                                progress = if (total > 0L) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f
                            }
                        }
                    )
                } finally {
                    frameProvider.close()
                }
                val savedFinal = withContext(Dispatchers.IO) {
                    previewArtifactStore.saveFinal(
                        projectId = projectId,
                        timelineSha256 = timelineHash,
                        previewSha256 = receipt.previewSha256,
                        qa = verified.qa
                    )
                }
                finalFile = savedFinal.file
                stage = "Final MP4 passed independent media QA · ${savedFinal.qaChecks.size} checks · SHA-256 ${savedFinal.sha256.take(16)}…"
                progress = 1f
            } catch (cancelled: CancellationException) {
                stage = "Final render cancelled."
                throw cancelled
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Final MP4 export failed."
                stage = "Final export blocked or failed."
            } finally {
                busy = false
            }
        }
    }

    fun buildVerifiedDeliveryPackage() {
        val selectedProject = project ?: return
        val selectedShorts = stagedShorts
        val selectedThumbnails = stagedThumbnails
        val metadata = packageMetadataText
        val requiredSections = listOf("MAIN DOCUMENTARY", "SHORT 1", "SHORT 2", "SHORT 3", "REFERENCES")
        if (approval?.ownerConfirmed != true || validator?.mayRenderFinal != true) {
            errorMessage = "Watch and explicitly approve the current preview, and clear every timeline blocker before building delivery."
            return
        }
        if (selectedShorts.size != 3 || selectedThumbnails.size !in setOf(3, 5) ||
            requiredSections.any { !metadata.contains(it, ignoreCase = true) }
        ) {
            errorMessage = "Provide exactly three Shorts, three or five thumbnails, and all required metadata sections."
            return
        }
        busy = true
        errorMessage = ""
        deliveryArchive = null
        stage = "Rendering final documentary, independently checking four videos and packaging the delivery ZIP…"
        progress = 0f
        renderJob?.cancel()
        renderJob = scope.launch {
            try {
                val audio = activePreviewAudioTracks()
                val result = container.creatorVerifiedDeliveryCoordinator.createDeliveryPackage(
                    projectId = selectedProject.id,
                    audioTracks = audio,
                    shorts = selectedShorts,
                    metadataText = metadata,
                    thumbnailOptions = selectedThumbnails,
                    onProgress = { label, completed, total ->
                        scope.launch(Dispatchers.Main.immediate) {
                            stage = label
                            progress = if (total > 0L) {
                                (completed.toFloat() / total).coerceIn(0f, 1f)
                            } else 0f
                        }
                    }
                )
                finalFile = result.finalExport.file
                deliveryArchive = result.packageReceipt.archive
                deliveryArchiveSha256 = result.packageReceipt.sha256
                stage = "Verified delivery ZIP ready · ${result.packageReceipt.byteCount / (1024L * 1024L)} MiB · SHA-256 ${result.packageReceipt.sha256.take(16)}…"
                progress = 1f
            } catch (cancelled: CancellationException) {
                stage = "Delivery package creation cancelled."
                throw cancelled
            } catch (failure: Exception) {
                errorMessage = failure.message ?: "Verified delivery package creation failed."
                stage = "Delivery package blocked or failed."
            } finally {
                busy = false
            }
        }
    }

    androidx.compose.runtime.DisposableEffect(videoView) {
        onDispose {
            renderJob?.cancel()
            videoView.stopPlayback()
        }
    }

    Column(
        modifier.fillMaxSize()
            .background(DeadshotDesignTokens.CreatorPreviewColors.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MOTION STUDIO · PREVIEW", color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 16.sp)
                Text("Project $projectId", color = DeadshotDesignTokens.CreatorPreviewColors.muted, fontSize = 10.sp)
            }
            TextButtonCompat(onClick = onBack, label = "BACK")
        }

        if (projectValue == null) {
            StatusPanel(
                title = "STRUCTURED TIMELINE NOT FOUND",
                body = "This project currently has workflow text/checkpoints only. Save an editable CreatorTimelineProject from the storyboard/scene-planning stage before video preview can run.",
                warning = true
            )
        } else {
            StatusPanel(
                title = projectValue.title,
                body = "${projectValue.canvas.width}×${projectValue.canvas.height} · ${projectValue.canvas.frameRateNumerator}/${projectValue.canvas.frameRateDenominator} fps · ${projectValue.durationFrames} frames",
                warning = false
            )
            StatusPanel(
                title = "TRUSTED VISUAL ASSETS · ${assetRecords.size}",
                body = if (assetRecords.isEmpty()) "No described video footage has been imported into this project's private asset library." else assetRecords.joinToString("\\n") { "${it.id} · ${it.mimeType} · ${it.rights} · ${it.byteCount / 1024L} KB · ${it.sourceReference.take(100)}" },
                warning = assetRecords.any { it.rights != CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE }
            )
            OutlinedTextField(
                value = assetDescriptionText,
                onValueChange = { assetDescriptionText = it },
                label = { Text("What does this video show? Add source/provenance details") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                supportingText = { Text("This description helps the scene planner match the right footage. Do not enter passwords or private data.") }
            )
            OutlinedButton(
                onClick = { assetPicker.launch(arrayOf("video/mp4", "video/webm")) },
                enabled = !busy && assetDescriptionText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("IMPORT DESCRIBED VIDEO ASSET")
            }
            StatusPanel(
                title = "MULTITRACK SOUND DESIGN · $soundtrackStemCount STEMS",
                body = soundDesignSummary + "\\nOwner-supplied WAV stems are kept inside this project. The provenance reference is not a legal licence clearance; final export still passes the separate rights audit.",
                warning = soundtrackStemCount == 0 || !File(context.filesDir, "creator-projects/$projectId/generated/audio/narration-master.wav").isFile
            )
            Text(
                "Add music, ambience or sound effects. Accepted: 16-bit PCM mono/stereo WAV. Import streams in chunks and is limited by available device storage and runtime resources; no soundtrack is downloaded automatically.",
                color = DeadshotDesignTokens.CreatorPreviewColors.muted,
                fontSize = 10.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("MUSIC", "AMBIENCE", "SOUND_EFFECT").forEach { role ->
                    OutlinedButton(
                        onClick = { soundtrackRole = role },
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (soundtrackRole == role) DeadshotDesignTokens.CreatorPreviewColors.accent else DeadshotDesignTokens.CreatorPreviewColors.text
                        )
                    ) { Text(if (role == "SOUND_EFFECT") "SFX" else role.replace("_", " ")) }
                }
            }
            OutlinedTextField(
                value = soundtrackRightsReference,
                onValueChange = { soundtrackRightsReference = it },
                label = { Text("Source / rights reference") },
                supportingText = { Text("Example: owner-created:my-original-score or the actual licence/source URL.") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                singleLine = true
            )
            OutlinedTextField(
                value = soundtrackGain,
                onValueChange = { soundtrackGain = it },
                label = { Text("Track gain (0–4)") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = soundtrackOwnerApproved,
                    onCheckedChange = { soundtrackOwnerApproved = it },
                    enabled = !busy
                )
                Text(
                    "I own this audio or have permission to use it in this project.",
                    color = DeadshotDesignTokens.CreatorPreviewColors.text,
                    fontSize = 10.sp
                )
            }
            OutlinedButton(
                onClick = { soundtrackStemPicker.launch(arrayOf("audio/wav", "audio/x-wav", "audio/wave")) },
                enabled = !busy && soundtrackOwnerApproved && soundtrackRightsReference.isNotBlank() &&
                    soundtrackGain.toFloatOrNull()?.let { it.isFinite() && it in 0f..4f } == true,
                modifier = Modifier.fillMaxWidth()
            ) { Text("IMPORT $soundtrackRole WAV STEM") }
            Button(
                onClick = ::runSoundDesign,
                enabled = !busy && narrationTracks.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "MIXING…" else "RUN LOCAL SOUND DESIGN / MIX") }

            if (assetRecords.any { it.rights != CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE }) {
                OutlinedTextField(
                    value = licenseEvidenceText,
                    onValueChange = { licenseEvidenceText = it },
                    label = { Text("License / commercial-use evidence") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                )
                assetRecords.filter { it.rights != CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE }.forEach { asset ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(asset.id, color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { clearAssetRights(asset.id) }, enabled = !busy && licenseEvidenceText.isNotBlank()) { Text("CLEAR RIGHTS") }
                    }
                }
            }
            StatusPanel(
                title = "RESEARCH EVIDENCE REVIEW · ${evidenceRecords.size} CLAIMS",
                body = if (evidenceRecords.isEmpty()) "No source-backed claims have been saved to this project's evidence ledger yet." else evidenceRecords.joinToString("\n\n") { "${it.claimId} · ${it.status}\n${it.claimText}\nSource: ${it.sourceTitle} · ${it.sourceUrl}\nEvidence: ${it.supportingExcerpt}" },
                warning = evidenceRecords.any { it.status != CreatorClaimReviewStatus.VERIFIED }
            )
            evidenceRecords.filter { it.status == CreatorClaimReviewStatus.PENDING || it.status == CreatorClaimReviewStatus.NEEDS_MORE_SOURCES }.forEach { claim ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { reviewEvidence(claim.claimId, CreatorClaimReviewStatus.VERIFIED) }, enabled = !busy) { Text("VERIFY") }
                    OutlinedButton(onClick = { reviewEvidence(claim.claimId, CreatorClaimReviewStatus.NEEDS_MORE_SOURCES) }, enabled = !busy) { Text("MORE SOURCES") }
                    OutlinedButton(onClick = { reviewEvidence(claim.claimId, CreatorClaimReviewStatus.REJECTED) }, enabled = !busy) { Text("REJECT") }
                }
            }
            val verifiedClaims = evidenceRecords.filter { it.status == CreatorClaimReviewStatus.VERIFIED }
            if (projectValue != null) {
                StatusPanel(
                    title = "MAP VERIFIED CLAIMS TO NARRATION BEATS",
                    body = if (verifiedClaims.isEmpty()) {
                        "No verified claims are available. Review source evidence first; unverified claims cannot be mapped."
                    } else {
                        "Enter one or more verified claim IDs, separated by commas, for each narration beat. Mapping changes invalidate the old preview and require a new review."
                    },
                    warning = verifiedClaims.isEmpty()
                )
                if (verifiedClaims.isNotEmpty()) {
                    Text(
                        "VERIFIED CLAIM IDS: ${verifiedClaims.joinToString { it.claimId }}",
                        color = DeadshotDesignTokens.CreatorPreviewColors.muted,
                        fontSize = 9.sp
                    )
                    projectValue.narrationBeats.forEach { beat ->
                        val draft = claimMappingDrafts[beat.id] ?: beat.claimIds.joinToString(", ")
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.panel)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(beat.id, color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 10.sp)
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { value ->
                                        claimMappingDrafts = claimMappingDrafts + (beat.id to value)
                                    },
                                    label = { Text("Verified claim IDs, comma separated") },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !busy
                                )
                                OutlinedButton(
                                    onClick = { saveBeatClaimMapping(beat.id, draft) },
                                    enabled = !busy
                                ) { Text("SAVE CLAIM MAPPING") }
                            }
                        }
                    }
                }
            }

            StatusPanel(
                title = "EDITABLE MULTITRACK TIMELINE · ${projectValue.clips.size} CLIPS",
                body = "Visual clips are stored in encrypted project revisions. Adjust start and duration in seconds; edits stay inside their linked narration beat and invalidate any previous preview approval.",
                warning = false
            )
            projectValue.clips.filter { it.track.isVisual }.forEach { clip ->
                val fps = projectValue.canvas.frameRateNumerator.toDouble() /
                    projectValue.canvas.frameRateDenominator.toDouble()
                val currentDraft = clipTimingDrafts[clip.id]
                val startText = currentDraft?.first ?: String.format(Locale.ROOT, "%.2f", clip.startFrame / fps)
                val durationText = currentDraft?.second ?: String.format(Locale.ROOT, "%.2f", clip.durationFrames / fps)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.panel)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("${clip.id} · ${clip.track.name} · ${clip.visualTreatment}", color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 10.sp)
                        Text("Narration beat: ${clip.beatIds.joinToString().ifBlank { "none" }}", color = DeadshotDesignTokens.CreatorPreviewColors.muted, fontSize = 9.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = startText,
                                onValueChange = { value ->
                                    clipTimingDrafts = clipTimingDrafts + (clip.id to (value to durationText))
                                },
                                label = { Text("Start (seconds)") },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                            OutlinedTextField(
                                value = durationText,
                                onValueChange = { value ->
                                    clipTimingDrafts = clipTimingDrafts + (clip.id to (startText to value))
                                },
                                label = { Text("Duration (seconds)") },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                        }
                        OutlinedButton(
                            onClick = { saveClipTiming(clip.id, startText, durationText) },
                            enabled = !busy && (startText.toDoubleOrNull() != clip.startFrame / fps ||
                                durationText.toDoubleOrNull() != clip.durationFrames / fps),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("SAVE CLIP TIMING") }
                    }
                }
            }

            StatusPanel(
                title = "NARRATION INPUT",
                body = if (narrationTracks.isEmpty()) {
                    "No complete SHA-256 verified offline Android TTS WAV manifest was found for this project."
                } else {
                    "$narrationVoice · ${narrationTracks.size} verified narration WAV chunks · ${soundtrackStemCount} owner-approved soundtrack stem(s)."
                },
                warning = narrationTracks.isEmpty()
            )

            if (validator != null && validator.blockers.isNotEmpty()) {
                StatusPanel(
                    title = "PREVIEW BLOCKERS",
                    body = validator.blockers.take(8).joinToString("\n") { "${it.code}: ${it.message}" },
                    warning = true
                )
            }
            if (validator != null && validator.warnings.isNotEmpty()) {
                StatusPanel(
                    title = "FINAL EXPORT HOLD",
                    body = validator.warnings.take(8).joinToString("\n") { "${it.code}: ${it.message}" },
                    warning = true
                )
            }

            if (artifact != null) {
                StatusPanel(
                    title = "REVIEW PREVIEW · ${artifact!!.width}×${artifact!!.height}",
                    body = "${artifact!!.durationMillis / 1_000L}s · SHA-256 ${artifact!!.sha256.take(16)}…",
                    warning = false
                )
                AndroidView(
                    factory = { ctx ->
                        videoView.apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                        }
                    },
                    update = { view ->
                        val path = artifact!!.file.absolutePath
                        if (view.tag != path) {
                            view.tag = path
                            view.setVideoPath(path)
                            view.setOnPreparedListener { player: MediaPlayer -> player.isLooping = true }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { videoView.start() }, enabled = !busy) { Text("PLAY") }
                    OutlinedButton(onClick = { videoView.pause() }, enabled = !busy) { Text("PAUSE") }
                    OutlinedButton(onClick = { videoView.seekTo(0); videoView.start() }, enabled = !busy) { Text("REPLAY") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = reviewed, onCheckedChange = { reviewed = it }, enabled = !busy)
                    Text("I have watched and reviewed this preview.", color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 11.sp)
                }
                Button(
                    onClick = ::approvePreview,
                    enabled = reviewed && !busy && approval == null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.accent)
                ) {
                    Text(if (approval?.ownerConfirmed == true) "PREVIEW APPROVED" else "APPROVE PREVIEW")
                }
            }

            Button(
                onClick = ::runPreview,
                enabled = canPreview,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.accent)
            ) {
                Text(if (busy) "WORKING…" else "GENERATE 960P REVIEW PREVIEW")
            }
            Button(
                onClick = ::renderFinal,
                enabled = canFinalRender,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.success)
            ) {
                Text("RENDER FINAL ${projectValue.canvas.width}×${projectValue.canvas.height} MP4")
            }
        }

        if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(stage, color = DeadshotDesignTokens.CreatorPreviewColors.muted, fontSize = 11.sp)
        if (errorMessage.isNotBlank()) {
            StatusPanel(title = "BLOCKER / ERROR", body = errorMessage, warning = true)
        }
        StatusPanel(
            title = "VERIFIED DELIVERY PACKAGE",
            body = "Select three completed MP4 Shorts and three or five thumbnail images. Add the required metadata sections: MAIN DOCUMENTARY, SHORT 1, SHORT 2, SHORT 3 and REFERENCES. All four videos are independently checked before a ZIP is finalized.",
            warning = stagedShorts.size != 3 || stagedThumbnails.size !in setOf(3, 5)
        )
        OutlinedButton(
            onClick = { deliveryShortsPicker.launch(arrayOf("video/mp4")) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("SELECT EXACTLY THREE SHORTS (MP4)") }
        Text(
            "Staged Shorts: ${stagedShorts.size}/3",
            color = DeadshotDesignTokens.CreatorPreviewColors.muted,
            fontSize = 11.sp
        )
        OutlinedButton(
            onClick = { deliveryThumbnailsPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("SELECT THREE OR FIVE THUMBNAILS") }
        Text(
            "Staged thumbnails: ${stagedThumbnails.size}",
            color = DeadshotDesignTokens.CreatorPreviewColors.muted,
            fontSize = 11.sp
        )
        OutlinedTextField(
            value = packageMetadataText,
            onValueChange = { packageMetadataText = it },
            label = { Text("Metadata and references (include all five required headings)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 6,
            maxLines = 12
        )
        Button(
            onClick = ::buildVerifiedDeliveryPackage,
            enabled = !busy && approval?.ownerConfirmed == true && validator?.mayRenderFinal == true &&
                stagedShorts.size == 3 && stagedThumbnails.size in setOf(3, 5) &&
                listOf("MAIN DOCUMENTARY", "SHORT 1", "SHORT 2", "SHORT 3", "REFERENCES")
                    .all { packageMetadataText.contains(it, ignoreCase = true) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("BUILD AND VERIFY DELIVERY ZIP") }
        deliveryArchive?.let { archive ->
            StatusPanel(
                title = "DELIVERY ZIP PASSED PACKAGE VALIDATION",
                body = "${archive.name} · ${archive.length() / (1024L * 1024L)} MiB · SHA-256 ${deliveryArchiveSha256.take(16)}…",
                warning = false
            )
            OutlinedButton(
                onClick = { deliveryExportLauncher.launch("DEADSHOT-$projectId-delivery.zip") },
                enabled = !busy && archive.isFile,
                modifier = Modifier.fillMaxWidth()
            ) { Text("SAVE VERIFIED DELIVERY ZIP TO DEVICE") }
        }
        finalFile?.let { file ->
            StatusPanel(
                title = "FINAL DOCUMENTARY READY",
                body = "${file.name} · ${file.length() / (1024L * 1024L)} MiB · saved in app-private project storage.",
                warning = false
            )
            OutlinedButton(
                onClick = { finalExportLauncher.launch("DEADSHOT-$projectId-final.mp4") },
                enabled = !busy && file.isFile,
                modifier = Modifier.fillMaxWidth()
            ) { Text("SAVE FINAL MP4 TO DEVICE") }
        }
        StatusPanel(
            title = "YOUTUBE PUBLISHING · APPROVAL REQUIRED",
            body = if (finalFile?.isFile == true) {
                "Final documentary is ready locally and passed independent media QA. The delivery ZIP is still on hold until exactly three separately rendered Shorts, one metadata/references TXT and three or five thumbnail files are generated and validated. YouTube upload remains a separate owner-approved action."
            } else {
                "After final render and independent QA, the system must still generate and validate the three Shorts, metadata/references TXT and thumbnail options before the exact delivery ZIP can be built. Upload and publication must wait for your explicit approval."
            },
            warning = true
        )
        Text(
            "Rendering uses the saved timeline, validated Motion Code scenes and the sound-design master when available. Imported footage still needs trusted decoding and cleared rights; material claims need owner-verified evidence.",
            color = DeadshotDesignTokens.CreatorPreviewColors.muted,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun StatusPanel(title: String, body: String, warning: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DeadshotDesignTokens.CreatorPreviewColors.panel)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = if (warning) DeadshotDesignTokens.CreatorPreviewColors.warning else DeadshotDesignTokens.CreatorPreviewColors.accent, fontSize = 10.sp)
            Text(body, color = DeadshotDesignTokens.CreatorPreviewColors.text, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun TextButtonCompat(onClick: () -> Unit, label: String) {
    OutlinedButton(onClick = onClick) { Text(label) }
}
