package com.deadshot.ai.core.media

/**
 * Version-one, typed source-of-truth contract for Motion Studio timelines.
 *
 * This is deliberately a data/validation layer, not a renderer. A timeline that
 * passes these checks is structurally safe to hand to a renderer; it is not a
 * claim that the scene has already been rendered or visually approved.
 */
enum class CreatorTimelineTrack {
    FOOTAGE, GRAPHICS, TYPOGRAPHY, OVERLAYS, NARRATION, MUSIC, AMBIENCE, SOUND_EFFECTS,
    SOURCE_CARDS, END_CREDITS;

    val isVisual: Boolean
        get() = this in setOf(
            FOOTAGE, GRAPHICS, TYPOGRAPHY, OVERLAYS, SOURCE_CARDS, END_CREDITS
        )

    val isAudio: Boolean
        get() = this in setOf(NARRATION, MUSIC, AMBIENCE, SOUND_EFFECTS)
}

enum class CreatorVisualTreatment {
    STATIC_IMAGE,
    MOVING_FOOTAGE,
    ANIMATED_GRAPHIC,
    ANIMATED_CHART,
    ANIMATED_MAP,
    SCIENTIFIC_SIMULATION,
    KINETIC_TYPOGRAPHY,
    SPLIT_SCREEN_COMPARISON
}

enum class CreatorNarrationRole { PRIMARY, ATTRIBUTED_EXPERT_QUOTE, DIALOGUE }

data class CreatorTimelineCanvas(
    val width: Int,
    val height: Int,
    val frameRateNumerator: Int = 30,
    val frameRateDenominator: Int = 1,
    val safeTopPx: Int = 0,
    val safeRightPx: Int = 0,
    val safeBottomPx: Int = 0,
    val safeLeftPx: Int = 0
)

data class CreatorNarrationBeat(
    val id: String,
    val startFrame: Long,
    val durationFrames: Long,
    val claimIds: List<String> = emptyList()
)

data class CreatorTimelineAsset(
    val id: String,
    val sha256: String,
    val sourceReference: String
)

data class CreatorChartPoint(
    val id: String,
    val label: String,
    val value: Double,
    val claimId: String
)

data class CreatorChartData(
    val title: String,
    val unitLabel: String = "",
    val xAxisTitle: String = "",
    val yAxisTitle: String = "",
    val points: List<CreatorChartPoint>
)

data class CreatorMapPoint(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val claimId: String
)

data class CreatorMapData(
    val title: String,
    val points: List<CreatorMapPoint>
)

data class CreatorTimelineClip(
    val id: String,
    val track: CreatorTimelineTrack,
    val startFrame: Long,
    val durationFrames: Long,
    val beatIds: List<String> = emptyList(),
    val claimIds: List<String> = emptyList(),
    val assetIds: List<String> = emptyList(),
    val visualTreatment: CreatorVisualTreatment? = null,
    val motionDescription: String? = null,
    val voiceProfileId: String? = null,
    val narrationRole: CreatorNarrationRole? = null,
    val attribution: String? = null,
    /** Visible on-canvas copy; never inferred from internal claim or asset IDs. */
    val headlineText: String? = null,
    val supportingText: String? = null,
    val chartData: CreatorChartData? = null,
    val mapData: CreatorMapData? = null,
    /** Validated declarative Motion Code JSON; never executable source code. */
    val motionCode: String? = null
)

data class CreatorTimelineProject(
    val id: String,
    val title: String,
    val canvas: CreatorTimelineCanvas,
    val durationFrames: Long,
    val primaryNarratorId: String,
    val narrationBeats: List<CreatorNarrationBeat>,
    val assets: List<CreatorTimelineAsset>,
    val clips: List<CreatorTimelineClip>
)

/**
 * These IDs must come from trusted host-side stores, never from model output.
 * A declared asset/claim is not cleared merely because a model marked it so.
 */
data class CreatorTimelineTrustContext(
    val commerciallyClearedAssetIds: Set<String> = emptySet(),
    val verifiedClaimIds: Set<String> = emptySet()
)

enum class CreatorTimelineIssueSeverity { BLOCKER, WARNING }

data class CreatorTimelineIssue(
    val code: String,
    val severity: CreatorTimelineIssueSeverity,
    val subjectId: String,
    val message: String
)

data class CreatorTimelineValidationReport(
    val issues: List<CreatorTimelineIssue>
) {
    val blockers: List<CreatorTimelineIssue>
        get() = issues.filter { it.severity == CreatorTimelineIssueSeverity.BLOCKER }

    val warnings: List<CreatorTimelineIssue>
        get() = issues.filter { it.severity == CreatorTimelineIssueSeverity.WARNING }

    val mayRenderPreview: Boolean get() = blockers.isEmpty()
    val mayRenderFinal: Boolean get() = blockers.isEmpty() && warnings.isEmpty()
}

object CreatorTimelineValidator {
    private const val MAX_LONG_EDGE = 2_560
    private const val MAX_SHORT_EDGE = 1_440
    private const val MAX_FRAME_RATE = 60.0
    private val SHA256_PATTERN = Regex("^[a-fA-F0-9]{64}$")
    private val NON_STATIC_VISUALS = CreatorVisualTreatment.values().filter {
        it != CreatorVisualTreatment.STATIC_IMAGE
    }.toSet()

    fun validate(
        project: CreatorTimelineProject,
        trust: CreatorTimelineTrustContext
    ): CreatorTimelineValidationReport {
        val issues = mutableListOf<CreatorTimelineIssue>()
        fun blocker(code: String, id: String, message: String) {
            issues += CreatorTimelineIssue(code, CreatorTimelineIssueSeverity.BLOCKER, id, message)
        }
        fun warning(code: String, id: String, message: String) {
            issues += CreatorTimelineIssue(code, CreatorTimelineIssueSeverity.WARNING, id, message)
        }

        if (project.id.isBlank()) blocker("PROJECT_ID_MISSING", project.id, "Project ID is required.")
        if (project.title.isBlank()) blocker("PROJECT_TITLE_MISSING", project.id, "Project title is required.")
        if (project.primaryNarratorId.isBlank()) {
            blocker("PRIMARY_NARRATOR_MISSING", project.id, "A stable primary narrator profile is required.")
        }
        if (project.durationFrames <= 0L) {
            blocker("PROJECT_DURATION_INVALID", project.id, "Project duration must be positive.")
        }

        val canvas = project.canvas
        val longEdge = maxOf(canvas.width, canvas.height)
        val shortEdge = minOf(canvas.width, canvas.height)
        if (canvas.width <= 0 || canvas.height <= 0 ||
            longEdge > MAX_LONG_EDGE || shortEdge > MAX_SHORT_EDGE
        ) {
            blocker(
                "CANVAS_OUTSIDE_2K_LIMIT", project.id,
                "Canvas must fit the 2K ceiling: at most 2560×1440 landscape or 1440×2560 portrait."
            )
        }
        val fps = if (canvas.frameRateDenominator > 0) {
            canvas.frameRateNumerator.toDouble() / canvas.frameRateDenominator.toDouble()
        } else 0.0
        if (canvas.frameRateNumerator <= 0 || canvas.frameRateDenominator <= 0 ||
            fps <= 0.0 || fps > MAX_FRAME_RATE
        ) {
            blocker("FRAME_RATE_INVALID", project.id, "Frame rate must be a positive rational value no greater than 60 fps.")
        }
        val margins = listOf(canvas.safeTopPx, canvas.safeRightPx, canvas.safeBottomPx, canvas.safeLeftPx)
        if (margins.any { it < 0 } ||
            canvas.safeLeftPx.toLong() + canvas.safeRightPx.toLong() >= canvas.width.toLong() ||
            canvas.safeTopPx.toLong() + canvas.safeBottomPx.toLong() >= canvas.height.toLong()
        ) {
            blocker("SAFE_AREA_INVALID", project.id, "Safe-area margins must be non-negative and leave a usable canvas.")
        }

        val beatIds = project.narrationBeats.map { it.id }
        if (beatIds.any { it.isBlank() } || beatIds.distinct().size != beatIds.size) {
            blocker("NARRATION_BEAT_IDS_INVALID", project.id, "Narration beat IDs must be non-empty and unique.")
        }
        val beatsById = project.narrationBeats.associateBy { it.id }
        project.narrationBeats.forEach { beat ->
            val end = safeEnd(beat.startFrame, beat.durationFrames)
            if (beat.startFrame < 0L || beat.durationFrames <= 0L ||
                end == null || end > project.durationFrames
            ) {
                blocker("NARRATION_BEAT_RANGE_INVALID", beat.id, "Narration beat must fit inside the project frame range.")
            }
            (beat.claimIds - trust.verifiedClaimIds).forEach { claimId ->
                warning(
                    "NARRATION_CLAIM_UNVERIFIED",
                    beat.id,
                    "Claim '$claimId' has no host-verified evidence; it may appear in an owner-review preview but must block final export."
                )
            }
        }

        val assetIds = project.assets.map { it.id }
        if (assetIds.any { it.isBlank() } || assetIds.distinct().size != assetIds.size) {
            blocker("ASSET_IDS_INVALID", project.id, "Asset IDs must be non-empty and unique.")
        }
        project.assets.forEach { asset ->
            if (!SHA256_PATTERN.matches(asset.sha256)) {
                blocker("ASSET_HASH_INVALID", asset.id, "Asset must carry a valid SHA-256 checksum.")
            }
            if (asset.sourceReference.isBlank()) {
                blocker("ASSET_SOURCE_MISSING", asset.id, "Asset provenance reference is required.")
            }
        }
        val knownAssets = assetIds.toSet()

        val clipIds = project.clips.map { it.id }
        if (clipIds.any { it.isBlank() } || clipIds.distinct().size != clipIds.size) {
            blocker("CLIP_IDS_INVALID", project.id, "Clip IDs must be non-empty and unique.")
        }

        project.clips.forEach { clip ->
            if ((clip.headlineText?.length ?: 0) > 160) {
                blocker("CLIP_HEADLINE_TOO_LONG", clip.id, "Visible clip headlines must be at most 160 characters.")
            }
            if ((clip.supportingText?.length ?: 0) > 600) {
                blocker("CLIP_SUPPORTING_TEXT_TOO_LONG", clip.id, "Visible supporting text must be at most 600 characters.")
            }
            val end = safeEnd(clip.startFrame, clip.durationFrames)
            if (clip.startFrame < 0L || clip.durationFrames <= 0L ||
                end == null || end > project.durationFrames
            ) {
                blocker("CLIP_RANGE_INVALID", clip.id, "Clip must fit inside the project frame range.")
            }
            (clip.beatIds - beatsById.keys).forEach {
                blocker("CLIP_BEAT_UNKNOWN", clip.id, "Clip references unknown narration beat '$it'.")
            }
            (clip.assetIds - knownAssets).forEach {
                blocker("CLIP_ASSET_UNKNOWN", clip.id, "Clip references undeclared asset '$it'.")
            }
            (clip.assetIds - trust.commerciallyClearedAssetIds).forEach {
                warning(
                    "CLIP_ASSET_RIGHTS_NOT_CLEARED",
                    clip.id,
                    "Asset '$it' has not been cleared for the intended commercial use; it may appear in an owner-review preview but must block final export."
                )
            }
            (clip.claimIds - trust.verifiedClaimIds).forEach {
                warning(
                    "CLIP_CLAIM_UNVERIFIED",
                    clip.id,
                    "Clip presents claim '$it' without host-verified evidence; it may appear in an owner-review preview but must block final export."
                )
            }
            if (clip.track.isVisual) {
                if (!clip.motionCode.isNullOrBlank()) {
                    runCatching { CreatorMotionCodeCompiler.decode(clip.motionCode) }
                        .onFailure { blocker("MOTION_CODE_INVALID", clip.id, "Motion Code failed validation: ${it.message ?: "invalid command"}") }
                }
                if (clip.visualTreatment == null) {
                    blocker("VISUAL_TREATMENT_MISSING", clip.id, "Visual clips require an explicit visual treatment.")
                }
                if (clip.visualTreatment != CreatorVisualTreatment.STATIC_IMAGE &&
                    clip.motionDescription.isNullOrBlank()
                ) {
                    blocker("MOTION_DESCRIPTION_MISSING", clip.id, "Moving visuals require an explicit motion direction.")
                }
                when (clip.visualTreatment) {
                    CreatorVisualTreatment.ANIMATED_CHART -> {
                        val chart = clip.chartData
                        if (chart == null) blocker("CHART_DATA_MISSING", clip.id, "Animated charts require structured chart data.")
                        if (clip.mapData != null) blocker("CHART_HAS_MAP_DATA", clip.id, "A chart clip cannot also carry map data.")
                        if (chart != null) {
                            if (chart.title.isBlank() || chart.title.length > 120 ||
                                chart.unitLabel.length > 32 || chart.xAxisTitle.length > 48 ||
                                chart.yAxisTitle.length > 48
                            ) blocker("CHART_LABELS_INVALID", clip.id, "Chart title and axis labels must be bounded.")
                            if (chart.points.size !in 2..12) blocker("CHART_POINT_COUNT_INVALID", clip.id, "Animated charts require 2–12 data points.")
                            val ids = chart.points.map { it.id }
                            val labels = chart.points.map { it.label }
                            if (ids.any { !it.matches(Regex("[A-Za-z0-9._-]{1,40}")) } ||
                                ids.distinct().size != ids.size || labels.any { it.isBlank() || it.length > 48 } ||
                                labels.distinct().size != labels.size
                            ) blocker("CHART_POINTS_INVALID", clip.id, "Chart point IDs and labels must be unique, non-empty and bounded.")
                            chart.points.forEach { point ->
                                if (!point.value.isFinite() || kotlin.math.abs(point.value) > 1.0e12) blocker("CHART_VALUE_INVALID", point.id, "Chart values must be finite and bounded.")
                                if (point.claimId.isBlank() || point.claimId !in clip.claimIds) blocker("CHART_POINT_EVIDENCE_LINK_MISSING", point.id, "Every chart value must link to a claim attached to its clip.")
                            }
                        }
                    }
                    CreatorVisualTreatment.ANIMATED_MAP -> {
                        val map = clip.mapData
                        if (map == null) blocker("MAP_DATA_MISSING", clip.id, "Animated maps require structured coordinates.")
                        if (clip.chartData != null) blocker("MAP_HAS_CHART_DATA", clip.id, "A map clip cannot also carry chart data.")
                        if (map != null) {
                            if (map.title.isBlank() || map.title.length > 120) blocker("MAP_TITLE_INVALID", clip.id, "Map title must contain 1–120 characters.")
                            if (map.points.size !in 2..24) blocker("MAP_POINT_COUNT_INVALID", clip.id, "Coordinate plots require 2–24 points.")
                            if (map.points.map { it.latitude to it.longitude }.distinct().size < 2) {
                                blocker("MAP_COORDINATES_NOT_DISTINCT", clip.id, "A route requires at least two distinct coordinates.")
                            }
                            val longitudeSpan = map.points.maxOfOrNull { it.longitude }!! -
                                map.points.minOfOrNull { it.longitude }!!
                            if (longitudeSpan > 180.0) {
                                blocker("MAP_DATELINE_SPAN_UNSUPPORTED", clip.id, "Routes crossing the antimeridian require an explicit split and cannot be plotted as one straight coordinate path.")
                            }
                            val ids = map.points.map { it.id }
                            if (ids.any { !it.matches(Regex("[A-Za-z0-9._-]{1,40}")) } || ids.distinct().size != ids.size ||
                                map.points.any { it.label.isBlank() || it.label.length > 48 }
                            ) blocker("MAP_POINTS_INVALID", clip.id, "Map point IDs and labels must be unique, non-empty and bounded.")
                            map.points.forEach { point ->
                                if (!point.latitude.isFinite() || point.latitude !in -90.0..90.0 ||
                                    !point.longitude.isFinite() || point.longitude !in -180.0..180.0
                                ) blocker("MAP_COORDINATE_INVALID", point.id, "Coordinates must be finite WGS84 latitude/longitude values.")
                                if (point.claimId.isBlank() || point.claimId !in clip.claimIds) blocker("MAP_POINT_EVIDENCE_LINK_MISSING", point.id, "Every coordinate must link to a claim attached to its clip.")
                            }
                        }
                    }
                    else -> if (clip.chartData != null || clip.mapData != null) {
                        blocker("UNEXPECTED_STRUCTURED_VISUAL_DATA", clip.id, "Chart/map data is only valid for its matching visual treatment.")
                    }
                }
            } else if (clip.visualTreatment != null || !clip.motionDescription.isNullOrBlank() ||
                clip.chartData != null || clip.mapData != null || !clip.motionCode.isNullOrBlank()
            ) {
                blocker("AUDIO_CLIP_HAS_VISUAL_FIELDS", clip.id, "Audio-only tracks cannot contain visual treatment fields.")
            }

            if (clip.track == CreatorTimelineTrack.NARRATION) {
                if (clip.voiceProfileId.isNullOrBlank()) {
                    blocker("NARRATION_VOICE_MISSING", clip.id, "Narration clips require a voice profile.")
                } else if (clip.narrationRole == CreatorNarrationRole.PRIMARY &&
                    clip.voiceProfileId != project.primaryNarratorId
                ) {
                    blocker("PRIMARY_VOICE_CHANGED", clip.id, "Primary narration must use the project's consistent narrator.")
                } else if ((clip.narrationRole == CreatorNarrationRole.ATTRIBUTED_EXPERT_QUOTE ||
                    clip.narrationRole == CreatorNarrationRole.DIALOGUE) && clip.attribution.isNullOrBlank()
                ) {
                    blocker("SECONDARY_VOICE_UNATTRIBUTED", clip.id, "A secondary quote or dialogue voice requires an explicit attribution.")
                } else if ((clip.narrationRole == CreatorNarrationRole.ATTRIBUTED_EXPERT_QUOTE ||
                    clip.narrationRole == CreatorNarrationRole.DIALOGUE) &&
                    clip.voiceProfileId == project.primaryNarratorId
                ) {
                    warning("SECONDARY_VOICE_NOT_DISTINCT", clip.id, "This is labelled as a secondary voice but uses the primary narrator profile.")
                } else if (clip.narrationRole == null) {
                    blocker("NARRATION_ROLE_MISSING", clip.id, "Narration clips must declare their role.")
                }
            } else if (clip.voiceProfileId != null || clip.narrationRole != null || clip.attribution != null) {
                blocker("VOICE_FIELDS_ON_NON_NARRATION", clip.id, "Voice metadata is only valid on narration clips.")
            }
        }

        // Each narration beat must be covered by both real narration and meaningful
        // moving visuals. A still image alone can never satisfy documentary coverage.
        project.narrationBeats.forEach { beat ->
            if (beat.claimIds.isEmpty()) {
                warning(
                    "NARRATION_BEAT_EVIDENCE_NOT_LINKED",
                    beat.id,
                    "No host-verified research claim is linked to this narration beat; final release must wait for evidence mapping."
                )
            }
            val beatEnd = safeEnd(beat.startFrame, beat.durationFrames) ?: return@forEach
            val narrationIntervals = project.clips
                .filter { it.track == CreatorTimelineTrack.NARRATION && beat.id in it.beatIds }
                .mapNotNull { clip -> safeInterval(clip.startFrame, clip.durationFrames) }
            if (!covers(narrationIntervals, beat.startFrame, beatEnd)) {
                blocker("NARRATION_COVERAGE_GAP", beat.id, "Narration audio does not cover the full script beat.")
            }

            val visualIntervals = project.clips
                .filter {
                    it.track.isVisual && beat.id in it.beatIds &&
                        it.visualTreatment != null && it.visualTreatment != CreatorVisualTreatment.STATIC_IMAGE &&
                        !it.motionDescription.isNullOrBlank()
                }
                .mapNotNull { clip -> safeInterval(clip.startFrame, clip.durationFrames) }
            if (!covers(visualIntervals, beat.startFrame, beatEnd)) {
                blocker(
                    "MEANINGFUL_VISUAL_COVERAGE_GAP", beat.id,
                    "Every narration beat needs continuous matching motion/visual treatment; a static image alone is insufficient."
                )
            }
            val linkedVisualClaims = project.clips
                .filter { it.track.isVisual && beat.id in it.beatIds }
                .flatMap { it.claimIds }
                .toSet()
            (beat.claimIds - linkedVisualClaims).forEach { claimId ->
                blocker("VISUAL_CLAIM_LINK_MISSING", beat.id, "Narration claim '$claimId' is not linked to a visual clip.")
            }
        }

        if (project.clips.isEmpty()) warning("TIMELINE_EMPTY", project.id, "No timeline clips are defined.")
        return CreatorTimelineValidationReport(issues)
    }

    private fun safeEnd(start: Long, duration: Long): Long? =
        if (start < 0L || duration <= 0L || Long.MAX_VALUE - start < duration) null else start + duration

    private fun safeInterval(start: Long, duration: Long): LongRange? {
        val end = safeEnd(start, duration) ?: return null
        return start until end
    }

    /** Checks gap-free coverage using half-open frame intervals [start, end). */
    private fun covers(intervals: List<LongRange>, requiredStart: Long, requiredEnd: Long): Boolean {
        if (requiredStart >= requiredEnd) return false
        var cursor = requiredStart
        intervals.sortedBy { it.first }.forEach { interval ->
            val intervalStart = interval.first
            val intervalEndExclusive = interval.last + 1L
            if (intervalEndExclusive <= cursor) return@forEach
            if (intervalStart > cursor) return false
            cursor = maxOf(cursor, intervalEndExclusive)
            if (cursor >= requiredEnd) return true
        }
        return cursor >= requiredEnd
    }
}

/**
 * Applies an owner's research mapping to one narration beat and every visual clip
 * that represents that beat. Only IDs already present in the host-verified set are accepted.
 */
object CreatorTimelineClaimMapper {
    fun mapVerifiedClaims(
        project: CreatorTimelineProject,
        beatId: String,
        claimIds: List<String>,
        verifiedClaimIds: Set<String>
    ): CreatorTimelineProject {
        require(project.narrationBeats.any { it.id == beatId }) { "Narration beat does not exist." }
        val normalized = claimIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        require(normalized.all { it in verifiedClaimIds }) {
            "Only host-verified research claim IDs can be mapped to a narration beat."
        }
        return project.copy(
            narrationBeats = project.narrationBeats.map { beat ->
                if (beat.id == beatId) beat.copy(claimIds = normalized) else beat
            },
            clips = project.clips.map { clip ->
                if (clip.track.isVisual && beatId in clip.beatIds) {
                    clip.copy(claimIds = normalized)
                } else clip
            }
        )
    }
}
