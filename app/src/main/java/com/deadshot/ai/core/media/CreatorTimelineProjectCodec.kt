package com.deadshot.ai.core.media

import org.json.JSONArray
import org.json.JSONObject

/**
 * Stable, bounded JSON representation of an editable timeline.
 * It contains IDs and timing, never arbitrary file paths or executable content.
 */
object CreatorTimelineProjectCodec {
    const val SCHEMA_VERSION = 2
    const val MAX_JSON_CHARS = 240_000
    private const val MAX_BEATS = 20_000
    private const val MAX_ASSETS = 10_000
    private const val MAX_CLIPS = 50_000

    fun encode(project: CreatorTimelineProject): String {
        require(project.id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Timeline project ID is invalid." }
        require(project.narrationBeats.size <= MAX_BEATS) { "Timeline contains too many narration beats." }
        require(project.assets.size <= MAX_ASSETS) { "Timeline contains too many assets." }
        require(project.clips.size <= MAX_CLIPS) { "Timeline contains too many clips." }

        val canvas = JSONObject()
            .put("width", project.canvas.width)
            .put("height", project.canvas.height)
            .put("fps_numerator", project.canvas.frameRateNumerator)
            .put("fps_denominator", project.canvas.frameRateDenominator)
            .put("safe_top_px", project.canvas.safeTopPx)
            .put("safe_right_px", project.canvas.safeRightPx)
            .put("safe_bottom_px", project.canvas.safeBottomPx)
            .put("safe_left_px", project.canvas.safeLeftPx)

        val beats = JSONArray()
        project.narrationBeats.forEach { beat ->
            beats.put(JSONObject()
                .put("id", beat.id)
                .put("start_frame", beat.startFrame)
                .put("duration_frames", beat.durationFrames)
                .put("claim_ids", strings(beat.claimIds)))
        }

        val assets = JSONArray()
        project.assets.forEach { asset ->
            assets.put(JSONObject()
                .put("id", asset.id)
                .put("sha256", asset.sha256)
                .put("source_reference", asset.sourceReference))
        }

        val clips = JSONArray()
        project.clips.forEach { clip ->
            clip.chartData?.let { chart ->
                require(chart.points.size in 2..12) { "Chart payload must contain 2–12 points." }
                require(chart.title.length <= 120 && chart.unitLabel.length <= 32 &&
                    chart.xAxisTitle.length <= 48 && chart.yAxisTitle.length <= 48
                ) { "Chart labels exceed the timeline schema limits." }
            }
            clip.mapData?.let { map ->
                require(map.points.size in 2..24) { "Map payload must contain 2–24 coordinate points." }
                require(map.title.length <= 120) { "Map title exceeds the timeline schema limit." }
            }
            clips.put(JSONObject()
                .put("id", clip.id)
                .put("track", clip.track.name)
                .put("start_frame", clip.startFrame)
                .put("duration_frames", clip.durationFrames)
                .put("beat_ids", strings(clip.beatIds))
                .put("claim_ids", strings(clip.claimIds))
                .put("asset_ids", strings(clip.assetIds))
                .put("visual_treatment", clip.visualTreatment?.name ?: JSONObject.NULL)
                .put("motion_description", clip.motionDescription ?: JSONObject.NULL)
                .put("voice_profile_id", clip.voiceProfileId ?: JSONObject.NULL)
                .put("narration_role", clip.narrationRole?.name ?: JSONObject.NULL)
                .put("attribution", clip.attribution ?: JSONObject.NULL)
                .put("headline_text", clip.headlineText ?: JSONObject.NULL)
                .put("supporting_text", clip.supportingText ?: JSONObject.NULL)
                .put("motion_code", clip.motionCode ?: JSONObject.NULL)
                .put("chart_data", clip.chartData?.let { chart ->
                    JSONObject()
                        .put("title", chart.title)
                        .put("unit_label", chart.unitLabel)
                        .put("x_axis_title", chart.xAxisTitle)
                        .put("y_axis_title", chart.yAxisTitle)
                        .put("points", JSONArray().also { points ->
                            chart.points.forEach { point ->
                                points.put(JSONObject().put("id", point.id).put("label", point.label)
                                    .put("value", point.value).put("claim_id", point.claimId))
                            }
                        })
                } ?: JSONObject.NULL)
                .put("map_data", clip.mapData?.let { map ->
                    JSONObject()
                        .put("title", map.title)
                        .put("points", JSONArray().also { points ->
                            map.points.forEach { point ->
                                points.put(JSONObject().put("id", point.id).put("label", point.label)
                                    .put("latitude", point.latitude).put("longitude", point.longitude)
                                    .put("claim_id", point.claimId))
                            }
                        })
                } ?: JSONObject.NULL))
        }

        val json = JSONObject()
            .put("schema_version", SCHEMA_VERSION)
            .put("id", project.id)
            .put("title", project.title)
            .put("canvas", canvas)
            .put("duration_frames", project.durationFrames)
            .put("primary_narrator_id", project.primaryNarratorId)
            .put("narration_beats", beats)
            .put("assets", assets)
            .put("clips", clips)
            .toString()

        require(json.length <= MAX_JSON_CHARS && json.toByteArray(Charsets.UTF_8).size <= MAX_JSON_CHARS) {
            "Timeline JSON exceeds the encrypted 240 KB project limit."
        }
        return json
    }

    fun decode(source: String): CreatorTimelineProject {
        require(source.isNotBlank() && source.length <= MAX_JSON_CHARS &&
            source.toByteArray(Charsets.UTF_8).size <= MAX_JSON_CHARS) {
            "Timeline JSON is empty or exceeds the encrypted 240 KB project limit."
        }
        val root = JSONObject(source)
        val schemaVersion = root.getInt("schema_version")
        require(schemaVersion in 1..SCHEMA_VERSION) {
            "Unsupported timeline schema version."
        }

        val canvasJson = root.getJSONObject("canvas")
        val canvas = CreatorTimelineCanvas(
            width = canvasJson.getInt("width"),
            height = canvasJson.getInt("height"),
            frameRateNumerator = canvasJson.getInt("fps_numerator"),
            frameRateDenominator = canvasJson.getInt("fps_denominator"),
            safeTopPx = canvasJson.getInt("safe_top_px"),
            safeRightPx = canvasJson.getInt("safe_right_px"),
            safeBottomPx = canvasJson.getInt("safe_bottom_px"),
            safeLeftPx = canvasJson.getInt("safe_left_px")
        )

        val beatJson = root.getJSONArray("narration_beats")
        require(beatJson.length() <= MAX_BEATS) { "Timeline contains too many narration beats." }
        val beats = (0 until beatJson.length()).map { index ->
            val item = beatJson.getJSONObject(index)
            CreatorNarrationBeat(
                id = item.getString("id"),
                startFrame = item.getLong("start_frame"),
                durationFrames = item.getLong("duration_frames"),
                claimIds = readStrings(item.getJSONArray("claim_ids"))
            )
        }

        val assetJson = root.getJSONArray("assets")
        require(assetJson.length() <= MAX_ASSETS) { "Timeline contains too many assets." }
        val assets = (0 until assetJson.length()).map { index ->
            val item = assetJson.getJSONObject(index)
            CreatorTimelineAsset(
                id = item.getString("id"),
                sha256 = item.getString("sha256"),
                sourceReference = item.getString("source_reference")
            )
        }

        val clipJson = root.getJSONArray("clips")
        require(clipJson.length() <= MAX_CLIPS) { "Timeline contains too many clips." }
        val clips = (0 until clipJson.length()).map { index ->
            val item = clipJson.getJSONObject(index)
            CreatorTimelineClip(
                id = item.getString("id"),
                track = enumValueOf<CreatorTimelineTrack>(item.getString("track")),
                startFrame = item.getLong("start_frame"),
                durationFrames = item.getLong("duration_frames"),
                beatIds = readStrings(item.getJSONArray("beat_ids")),
                claimIds = readStrings(item.getJSONArray("claim_ids")),
                assetIds = readStrings(item.getJSONArray("asset_ids")),
                visualTreatment = item.nullableString("visual_treatment")
                    ?.let { enumValueOf<CreatorVisualTreatment>(it) },
                motionDescription = item.nullableString("motion_description"),
                voiceProfileId = item.nullableString("voice_profile_id"),
                narrationRole = item.nullableString("narration_role")
                    ?.let { enumValueOf<CreatorNarrationRole>(it) },
                attribution = item.nullableString("attribution"),
                headlineText = item.nullableString("headline_text"),
                supportingText = item.nullableString("supporting_text"),
                motionCode = if (schemaVersion >= 2) item.nullableString("motion_code") else null,
                chartData = item.optJSONObject("chart_data")?.let { chart ->
                    val pointJson = chart.getJSONArray("points")
                    require(pointJson.length() in 2..12) { "Stored chart payload is outside the 2–12 point limit." }
                    CreatorChartData(
                        title = chart.getString("title"),
                        unitLabel = chart.optString("unit_label", ""),
                        xAxisTitle = chart.optString("x_axis_title", ""),
                        yAxisTitle = chart.optString("y_axis_title", ""),
                        points = (0 until pointJson.length()).map { pointIndex ->
                            val point = pointJson.getJSONObject(pointIndex)
                            CreatorChartPoint(point.getString("id"), point.getString("label"),
                                point.getDouble("value"), point.getString("claim_id"))
                        }
                    )
                },
                mapData = item.optJSONObject("map_data")?.let { map ->
                    val pointJson = map.getJSONArray("points")
                    require(pointJson.length() in 2..24) { "Stored map payload is outside the 2–24 point limit." }
                    CreatorMapData(
                        title = map.getString("title"),
                        points = (0 until pointJson.length()).map { pointIndex ->
                            val point = pointJson.getJSONObject(pointIndex)
                            CreatorMapPoint(point.getString("id"), point.getString("label"),
                                point.getDouble("latitude"), point.getDouble("longitude"),
                                point.getString("claim_id"))
                        }
                    )
                }
            )
        }

        return CreatorTimelineProject(
            id = root.getString("id"),
            title = root.getString("title"),
            canvas = canvas,
            durationFrames = root.getLong("duration_frames"),
            primaryNarratorId = root.getString("primary_narrator_id"),
            narrationBeats = beats,
            assets = assets,
            clips = clips
        )
    }

    private fun strings(values: List<String>): JSONArray = JSONArray().also { array ->
        values.forEach(array::put)
    }

    private fun readStrings(array: JSONArray): List<String> =
        (0 until array.length()).map(array::getString)

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)
}
