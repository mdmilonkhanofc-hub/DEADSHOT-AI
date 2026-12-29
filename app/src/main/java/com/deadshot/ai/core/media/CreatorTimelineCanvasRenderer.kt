package com.deadshot.ai.core.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Supplies a decoded image or the exact decoded video frame for the requested timeline frame.
 *
 * Implementations must resolve IDs through the owner's private asset store and verify provenance
 * and hashes there. Model-provided paths must never be opened directly. For MOVING_FOOTAGE, this
 * provider must return the decoded source-video frame at the clip-local frame index, not a repeated still.
 */
fun interface CreatorTimelineAssetFrameProvider {
    fun frameFor(asset: CreatorTimelineAsset, timelineFrame: Long): Bitmap?
}

/**
 * A single deterministic Android Canvas frame. The caller owns bitmap lifecycle and must close
 * the result when it is no longer displayed or encoded.
 */
class CreatorRenderedFrame(
    val bitmap: Bitmap,
    val frameIndex: Long,
    val activeClipIds: List<String>,
    val validationWarnings: List<String>,
    val renderWarnings: List<String>,
    val rendererVersion: String = CreatorTimelineCanvasRenderer.VERSION
) : AutoCloseable {
    override fun close() {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

/**
 * First local Motion Studio renderer slice: one project frame at a time, bounded to a 2K bitmap.
 *
 * This renders actual Canvas pixels for kinetic typography and deterministic motion-graphic
 * treatments. Video footage and still-image layers require an owner-backed asset frame provider.
 * Chart and map clips require bounded structured data linked to host-issued claim IDs; map output
 * is an annotated coordinate plot, not a street map or basemap. This class does not encode MP4.
 */
class CreatorTimelineCanvasRenderer(
    private val assetFrameProvider: CreatorTimelineAssetFrameProvider? = null
) {
    fun renderFrame(
        project: CreatorTimelineProject,
        frameIndex: Long,
        trust: CreatorTimelineTrustContext
    ): CreatorRenderedFrame {
        require(frameIndex >= 0L && frameIndex < project.durationFrames) {
            "Preview frame is outside the project duration."
        }

        val report = CreatorTimelineValidator.validate(project, trust)
        require(report.blockers.isEmpty()) {
            "Timeline is blocked from preview: " +
                report.blockers.joinToString { "${it.code} (${it.subjectId})" }
        }

        val active = CreatorFrameMath.activeVisuals(project, frameIndex)

        val canvasSpec = project.canvas
        val pixelCount = canvasSpec.width.toLong() * canvasSpec.height.toLong()
        require(pixelCount > 0L && pixelCount <= MAX_PREVIEW_PIXELS) {
            "Frame exceeds the bounded 2K preview memory budget."
        }
        require(canvasSpec.width <= MAX_LONG_EDGE && canvasSpec.height <= MAX_LONG_EDGE &&
            min(canvasSpec.width, canvasSpec.height) <= MAX_SHORT_EDGE) {
            "Canvas dimensions exceed the supported 2K frame size."
        }

        val bitmap = Bitmap.createBitmap(
            canvasSpec.width,
            canvasSpec.height,
            Bitmap.Config.ARGB_8888
        )
        val warnings = mutableListOf<String>()
        try {
            val canvas = Canvas(bitmap)
            drawBackground(canvas, project)
            active.forEach { state ->
                drawVisualClip(canvas, project, state, frameIndex, warnings)
            }
            return CreatorRenderedFrame(
                bitmap = bitmap,
                frameIndex = frameIndex,
                activeClipIds = active.map { it.clip.id },
                validationWarnings = report.warnings.map { "${it.code}: ${it.message}" },
                renderWarnings = warnings.toList()
            )
        } catch (error: Exception) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw error
        }
    }

    private fun drawVisualClip(
        canvas: Canvas,
        project: CreatorTimelineProject,
        state: CreatorVisualFrameState,
        frameIndex: Long,
        warnings: MutableList<String>
    ) {
        val clip = state.clip
        val progress = state.easedProgress
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()

        when (clip.visualTreatment) {
            CreatorVisualTreatment.STATIC_IMAGE -> {
                drawAssetFrame(canvas, project, clip, frameIndex, progress, moving = false)
            }
            CreatorVisualTreatment.MOVING_FOOTAGE -> {
                drawAssetFrame(canvas, project, clip, frameIndex, progress, moving = true)
            }
            CreatorVisualTreatment.ANIMATED_GRAPHIC -> {
                drawAnimatedGraphic(canvas, progress)
                drawClipCopy(canvas, project, clip, progress)
            }
            CreatorVisualTreatment.ANIMATED_CHART -> {
                drawAnimatedChart(canvas, requireNotNull(clip.chartData), progress)
                drawClipCopy(canvas, project, clip, progress)
            }
            CreatorVisualTreatment.ANIMATED_MAP -> {
                drawAnimatedMap(canvas, requireNotNull(clip.mapData), progress)
                drawClipCopy(canvas, project, clip, progress)
            }
            CreatorVisualTreatment.SCIENTIFIC_SIMULATION -> {
                drawScientificOrbit(canvas, progress)
                drawIllustrativeLabel(canvas)
                drawClipCopy(canvas, project, clip, progress)
            }
            CreatorVisualTreatment.KINETIC_TYPOGRAPHY -> {
                drawKineticTypography(canvas, project, clip, progress)
            }
            CreatorVisualTreatment.SPLIT_SCREEN_COMPARISON -> {
                drawSplitScreen(canvas, project, clip, progress)
            }
            null -> error("Validated visual clip has no visual treatment.")
        }
    }

    private fun drawBackground(canvas: Canvas, project: CreatorTimelineProject) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width, height,
                intArrayOf(Color.rgb(4, 9, 20), Color.rgb(9, 25, 45), Color.rgb(8, 12, 28)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width, height, paint)

        // Stable project-seeded particles: the same project and frame always produce the same field.
        val random = Random(project.id.hashCode())
        val stars = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 85 }
        repeat(72) {
            val x = random.nextFloat() * width
            val y = random.nextFloat() * height
            val radius = 0.7f + random.nextFloat() * 1.8f
            canvas.drawCircle(x, y, radius, stars)
        }
    }

    private fun drawAssetFrame(
        canvas: Canvas,
        project: CreatorTimelineProject,
        clip: CreatorTimelineClip,
        frameIndex: Long,
        progress: Float,
        moving: Boolean
    ) {
        require(clip.assetIds.size == 1) {
            "Clip ${clip.id}: this renderer slice requires exactly one resolved media asset per footage/image clip."
        }
        val asset = project.assets.firstOrNull { it.id == clip.assetIds.single() }
            ?: error("Clip ${clip.id}: declared media asset is missing from the project.")
        val provider = assetFrameProvider
            ?: error("Clip ${clip.id}: media provider is not connected; the renderer will not invent footage.")
        val source = provider.frameFor(asset, (frameIndex - clip.startFrame).coerceAtLeast(0L))
            ?: error("Clip ${clip.id}: no decoded media frame was available from the trusted asset store.")
        require(!source.isRecycled && source.width > 0 && source.height > 0) {
            "Clip ${clip.id}: the asset provider returned an invalid bitmap."
        }

        val destination = RectF(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())
        val sourceRect = if (moving) movingCrop(source, progress) else centerCrop(source, destination)
        canvas.drawBitmap(
            source,
            sourceRect,
            destination,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        drawBottomShade(canvas)
    }

    private fun centerCrop(source: Bitmap, destination: RectF): Rect {
        val targetAspect = destination.width() / destination.height()
        val sourceAspect = source.width.toFloat() / source.height.toFloat()
        return if (sourceAspect > targetAspect) {
            val cropWidth = (source.height * targetAspect).toInt().coerceIn(1, source.width)
            val left = (source.width - cropWidth) / 2
            Rect(left, 0, left + cropWidth, source.height)
        } else {
            val cropHeight = (source.width / targetAspect).toInt().coerceIn(1, source.height)
            val top = (source.height - cropHeight) / 2
            Rect(0, top, source.width, top + cropHeight)
        }
    }

    private fun movingCrop(source: Bitmap, progress: Float): Rect {
        // A restrained pan window is applied on top of the source video's decoded frame.
        val cropWidth = (source.width * 0.92f).toInt().coerceIn(1, source.width)
        val cropHeight = (source.height * 0.92f).toInt().coerceIn(1, source.height)
        val maxLeft = source.width - cropWidth
        val maxTop = source.height - cropHeight
        val left = (maxLeft * progress.coerceIn(0f, 1f)).toInt().coerceIn(0, maxLeft)
        val top = (maxTop * (1f - progress.coerceIn(0f, 1f))).toInt().coerceIn(0, maxTop)
        return Rect(left, top, left + cropWidth, top + cropHeight)
    }

    private fun drawBottomShade(canvas: Canvas) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, height * 0.48f, 0f, height,
                intArrayOf(Color.TRANSPARENT, Color.argb(205, 2, 7, 18)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, height * 0.48f, width, height, paint)
    }

    private fun drawAnimatedGraphic(canvas: Canvas, progress: Float) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val cx = width * 0.68f
        val cy = height * 0.48f
        val radius = min(width, height) * 0.22f
        val p = progress.coerceIn(0f, 1f)
        val scale = min(width, height)

        // Soft luminous core and concentric technical rings.
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(38, 113, 205)
            alpha = (24 + 46 * p).toInt()
            setShadowLayer(radius * 0.65f, 0f, 0f, ACCENT)
        }
        canvas.drawCircle(cx, cy, radius * (0.62f + 0.08f * p), halo)
        halo.clearShadowLayer()
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            style = Paint.Style.STROKE
            strokeWidth = max(2f, scale * 0.0025f)
            alpha = 175
        }
        canvas.drawCircle(cx, cy, radius, ring)
        ring.alpha = 78
        canvas.drawCircle(cx, cy, radius * 1.32f, ring)
        canvas.drawCircle(cx, cy, radius * 1.52f, ring)

        // Sequential radial ticks create a clear build/reveal rather than a static emblem.
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(125, 198, 255)
            strokeWidth = max(1.5f, scale * 0.002f)
            alpha = 185
        }
        repeat(36) { index ->
            if (index / 36f <= p) {
                val angle = Math.toRadians(index * 10.0 - 90.0)
                val inner = radius * 1.39f
                val outer = radius * if (index % 3 == 0) 1.58f else 1.49f
                val x1 = cx + kotlin.math.cos(angle).toFloat() * inner
                val y1 = cy + kotlin.math.sin(angle).toFloat() * inner
                val x2 = cx + kotlin.math.cos(angle).toFloat() * outer
                val y2 = cy + kotlin.math.sin(angle).toFloat() * outer
                canvas.drawLine(x1, y1, x2, y2, tick)
            }
        }

        // Orbiting tracer and animated sweep communicate motion and progression.
        val orbit = RectF(cx - radius * 1.22f, cy - radius * 0.58f, cx + radius * 1.22f, cy + radius * 0.58f)
        val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(91, 173, 244)
            style = Paint.Style.STROKE
            strokeWidth = max(2f, scale * 0.002f)
            alpha = 125
        }
        canvas.drawOval(orbit, orbitPaint)
        val arc = RectF(cx - radius * 1.22f, cy - radius * 1.22f, cx + radius * 1.22f, cy + radius * 1.22f)
        ring.alpha = 245
        ring.strokeWidth = max(3f, scale * 0.004f)
        canvas.drawArc(arc, -90f + 360f * p, 300f * p, false, ring)

        val angle = Math.toRadians(-90.0 + 360.0 * p)
        val tracerX = cx + kotlin.math.cos(angle).toFloat() * radius * 1.22f
        val tracerY = cy + kotlin.math.sin(angle).toFloat() * radius * 1.22f
        val tracer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(radius * 0.18f, 0f, 0f, ACCENT)
        }
        canvas.drawCircle(tracerX, tracerY, max(3f, scale * 0.008f), tracer)
        tracer.clearShadowLayer()

        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(105, 190, 255)
            setShadowLayer(radius * 0.22f, 0f, 0f, ACCENT)
        }
        canvas.drawCircle(cx, cy, radius * (0.08f + 0.07f * p), core)
        core.clearShadowLayer()
    }

    private fun drawScientificOrbit(canvas: Canvas, progress: Float) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val cx = width * 0.69f
        val cy = height * 0.48f
        val orbitRadius = min(width, height) * 0.28f
        val p = progress.coerceIn(0f, 1f)
        val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 115, 190, 255)
            style = Paint.Style.STROKE
            strokeWidth = max(2f, min(width, height) * 0.002f)
        }
        canvas.drawOval(
            RectF(cx - orbitRadius, cy - orbitRadius * 0.54f, cx + orbitRadius, cy + orbitRadius * 0.54f),
            orbit
        )
        canvas.drawOval(
            RectF(cx - orbitRadius * 0.78f, cy - orbitRadius * 0.78f, cx + orbitRadius * 0.78f, cy + orbitRadius * 0.78f),
            orbit
        )

        // Shaded planetary body with a moving atmospheric limb.
        val planetRadius = orbitRadius * 0.29f
        val planet = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                cx - planetRadius * 0.34f, cy - planetRadius * 0.38f, planetRadius * 1.42f,
                intArrayOf(Color.rgb(255, 220, 166), Color.rgb(196, 111, 62), Color.rgb(64, 42, 68)),
                floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP
            )
            setShadowLayer(planetRadius * 0.22f, 0f, 0f, Color.rgb(205, 111, 66))
        }
        canvas.drawCircle(cx, cy, planetRadius, planet)
        planet.clearShadowLayer()
        val atmosphere = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 255, 190, 130)
            style = Paint.Style.STROKE
            strokeWidth = max(2f, planetRadius * 0.075f)
        }
        canvas.drawArc(
            RectF(cx - planetRadius * 1.12f, cy - planetRadius * 1.12f, cx + planetRadius * 1.12f, cy + planetRadius * 1.12f),
            -35f + 120f * p, 145f, false, atmosphere
        )

        val angle = p * 6.2831853f
        val px = cx + kotlin.math.cos(angle) * orbitRadius
        val py = cy + kotlin.math.sin(angle) * orbitRadius * 0.54f
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(103, 188, 255)
            setShadowLayer(orbitRadius * 0.08f, 0f, 0f, Color.rgb(77, 161, 239))
        }
        canvas.drawCircle(px, py, orbitRadius * 0.065f, moon)
        moon.clearShadowLayer()
    }

    private fun drawIllustrativeLabel(canvas: Canvas) {
        val paint = textPaint(min(canvas.width, canvas.height) * 0.018f, Color.rgb(202, 216, 232), bold = true)
        paint.alpha = 180
        canvas.drawText("ILLUSTRATIVE MODEL", canvas.width * 0.06f, canvas.height * 0.90f, paint)
    }

    private fun drawAnimatedChart(canvas: Canvas, chart: CreatorChartData, progress: Float) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val p = progress.coerceIn(0f, 1f)
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(188, 3, 10, 24) }
        canvas.drawRoundRect(RectF(width * 0.055f, height * 0.105f, width * 0.945f, height * 0.895f),
            min(width, height) * 0.028f, min(width, height) * 0.028f, panel)
        val titlePaint = textPaint(min(width, height) * 0.038f, Color.WHITE, bold = true)
        drawWrappedText(canvas, chart.title, titlePaint, width * 0.10f, height * 0.19f,
            width * 0.78f, min(width, height) * 0.05f, 2)
        if (chart.yAxisTitle.isNotBlank()) {
            val axisPaint = textPaint(min(width, height) * 0.018f, Color.rgb(170, 194, 220))
            canvas.drawText(chart.yAxisTitle.take(40), width * 0.095f, height * 0.26f, axisPaint)
        }
        val left = width * 0.13f
        val right = width * 0.88f
        val top = height * 0.31f
        val bottom = height * 0.70f
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(54, 145, 190, 235)
            strokeWidth = max(1f, min(width, height) * 0.0012f)
        }
        for (step in 0..4) {
            val y = top + (bottom - top) * step / 4f
            canvas.drawLine(left, y, right, y, grid)
        }
        val minimum = minOf(0.0, chart.points.minOf { it.value })
        val maximum = maxOf(0.0, chart.points.maxOf { it.value })
        val range = (maximum - minimum).takeIf { it > 0.0 } ?: 1.0
        val baseline = bottom - ((0.0 - minimum) / range).toFloat() * (bottom - top)
        val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 188, 207, 230)
            strokeWidth = max(1.5f, min(width, height) * 0.0018f)
        }
        canvas.drawLine(left, baseline, right, baseline, axis)
        val slot = (right - left) / chart.points.size
        val barWidth = slot * 0.58f
        val valuePaint = textPaint(min(width, height) * 0.021f, Color.WHITE, bold = true)
        val labelPaint = textPaint(min(width, height) * 0.018f, Color.rgb(194, 211, 231))
        chart.points.forEachIndexed { index, point ->
            val target = bottom - ((point.value - minimum) / range).toFloat() * (bottom - top)
            val animated = baseline + (target - baseline) * p
            val centerX = left + slot * (index + 0.5f)
            val bar = RectF(centerX - barWidth / 2f, min(baseline, animated),
                centerX + barWidth / 2f, max(baseline, animated))
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(63, 163, 235) }
            canvas.drawRoundRect(bar, min(width, height) * 0.006f, min(width, height) * 0.006f, fill)
            if (p > 0.35f) {
                val number = if (point.value == point.value.toLong().toDouble()) point.value.toLong().toString()
                    else String.format(java.util.Locale.US, "%.2f", point.value)
                val value = (number + chart.unitLabel.take(12)).take(22)
                val textWidth = valuePaint.measureText(value)
                canvas.drawText(value, centerX - textWidth / 2f,
                    (min(baseline, animated) - min(width, height) * 0.018f).coerceAtLeast(top), valuePaint)
            }
            val labelWidth = slot * 0.94f
            drawWrappedText(canvas, point.label, labelPaint, centerX - labelWidth / 2f,
                height * 0.755f, labelWidth, min(width, height) * 0.026f, 2)
        }
        if (chart.xAxisTitle.isNotBlank()) {
            val axisPaint = textPaint(min(width, height) * 0.018f, Color.rgb(170, 194, 220))
            val text = chart.xAxisTitle.take(48)
            canvas.drawText(text, (width - axisPaint.measureText(text)) / 2f, height * 0.86f, axisPaint)
        }
    }

    /** This is an equirectangular coordinate plot, not an invented street map. */
    private fun drawAnimatedMap(canvas: Canvas, map: CreatorMapData, progress: Float) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val p = progress.coerceIn(0f, 1f)
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(188, 3, 10, 24) }
        canvas.drawRoundRect(RectF(width * 0.055f, height * 0.08f, width * 0.945f, height * 0.92f),
            min(width, height) * 0.028f, min(width, height) * 0.028f, panel)
        val titlePaint = textPaint(min(width, height) * 0.036f, Color.WHITE, bold = true)
        drawWrappedText(canvas, map.title, titlePaint, width * 0.10f, height * 0.16f,
            width * 0.80f, min(width, height) * 0.05f, 2)
        val plot = RectF(width * 0.13f, height * 0.24f, width * 0.87f, height * 0.78f)
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 140, 184, 225)
            strokeWidth = max(1f, min(width, height) * 0.0012f)
        }
        for (step in 0..6) {
            val x = plot.left + plot.width() * step / 6f
            canvas.drawLine(x, plot.top, x, plot.bottom, grid)
        }
        for (step in 0..4) {
            val y = plot.top + plot.height() * step / 4f
            canvas.drawLine(plot.left, y, plot.right, y, grid)
        }
        val minLat = map.points.minOf { it.latitude }
        val maxLat = map.points.maxOf { it.latitude }
        val minLon = map.points.minOf { it.longitude }
        val maxLon = map.points.maxOf { it.longitude }
        val latSpan = (maxLat - minLat).coerceAtLeast(0.000001)
        val lonSpan = (maxLon - minLon).coerceAtLeast(0.000001)
        val midLatitude = Math.toRadians((minLat + maxLat) / 2.0)
        val adjustedLonSpan = (lonSpan * kotlin.math.cos(midLatitude).coerceAtLeast(0.01)).coerceAtLeast(0.000001)
        val worldAspect = adjustedLonSpan / latSpan
        val plotAspect = plot.width() / plot.height()
        val scaleX = if (worldAspect > plotAspect) 1f else (worldAspect / plotAspect).toFloat()
        val scaleY = if (worldAspect > plotAspect) (plotAspect / worldAspect).toFloat() else 1f
        val innerWidth = plot.width() * 0.86f * scaleX
        val innerHeight = plot.height() * 0.86f * scaleY
        val originX = plot.centerX() - innerWidth / 2f
        val originY = plot.centerY() - innerHeight / 2f
        val points = map.points.map { point ->
            val x = ((point.longitude - minLon) / lonSpan).toFloat()
            val y = ((maxLat - point.latitude) / latSpan).toFloat()
            Offset(originX + x * innerWidth, originY + y * innerHeight)
        }
        val route = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(81, 193, 255)
            strokeWidth = max(3f, min(width, height) * 0.004f)
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val segmentProgress = p * (points.size - 1)
        points.zipWithNext().forEachIndexed { index, pair ->
            val local = (segmentProgress - index).coerceIn(0f, 1f)
            if (local > 0f) {
                val a = pair.first
                val b = pair.second
                canvas.drawLine(a.x, a.y, a.x + (b.x - a.x) * local, a.y + (b.y - a.y) * local, route)
            }
        }
        val visiblePoints = (kotlin.math.floor(segmentProgress).toInt() + 1).coerceIn(1, points.size)
        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(min(width, height) * 0.012f, 0f, 0f, Color.rgb(81, 193, 255))
        }
        val labelPaint = textPaint(min(width, height) * 0.019f, Color.WHITE, bold = true)
        for (index in 0 until visiblePoints) {
            val point = points[index]
            canvas.drawCircle(point.x, point.y, max(5f, min(width, height) * 0.009f), marker)
            val label = map.points[index].label.take(32)
            val labelX = (point.x + min(width, height) * 0.014f).coerceAtMost(plot.right - labelPaint.measureText(label))
            val labelY = (point.y - min(width, height) * 0.016f).coerceAtLeast(plot.top + min(width, height) * 0.02f)
            canvas.drawText(label, labelX, labelY, labelPaint)
        }
        marker.clearShadowLayer()
        val notePaint = textPaint(min(width, height) * 0.017f, Color.rgb(168, 192, 219))
        canvas.drawText("COORDINATE PLOT · NOT A STREET MAP", width * 0.14f, height * 0.86f, notePaint)
    }

    private fun drawDataRequiredPanel(canvas: Canvas, message: String) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(35, 145, 190, 235)
            strokeWidth = 1f
        }
        for (i in 1..5) {
            val y = height * i / 6f
            canvas.drawLine(width * 0.12f, y, width * 0.88f, y, grid)
        }
        for (i in 1..7) {
            val x = width * i / 8f
            canvas.drawLine(x, height * 0.18f, x, height * 0.78f, grid)
        }
        val paint = textPaint(min(width, height) * 0.035f, Color.rgb(255, 209, 130), bold = true)
        canvas.drawText(message, width * 0.08f, height * 0.48f, paint)
    }

    private fun drawKineticTypography(
        canvas: Canvas,
        project: CreatorTimelineProject,
        clip: CreatorTimelineClip,
        progress: Float
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val p = progress.coerceIn(0f, 1f)
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(165, 3, 9, 22) }
        val panelRect = RectF(width * 0.055f, height * 0.18f, width * 0.945f, height * 0.82f)
        canvas.drawRoundRect(panelRect, height * 0.035f, height * 0.035f, panel)

        // Word-by-word reveal with staggered opacity and a moving accent rule.
        val headline = clip.headlineText?.takeIf { it.isNotBlank() } ?: project.title
        val paint = textPaint(min(width, height) * 0.073f, Color.WHITE, bold = true)
        val maxTextWidth = width * 0.79f
        val lineHeight = min(width, height) * 0.105f
        val words = headline.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val lines = mutableListOf<MutableList<String>>()
        var line = mutableListOf<String>()
        var lineWidth = 0f
        words.forEach { word ->
            val measured = paint.measureText(word)
            val extra = if (line.isEmpty()) measured else paint.measureText(" $word")
            if (line.isNotEmpty() && lineWidth + extra > maxTextWidth && lines.size < 2) {
                lines += line; line = mutableListOf(); lineWidth = 0f
            }
            line += word
            lineWidth += if (line.size == 1) measured else paint.measureText(" $word")
        }
        if (line.isNotEmpty()) lines += line
        val allWords = lines.flatten()
        val visibleCount = kotlin.math.ceil(allWords.size * p).toInt().coerceIn(0, allWords.size)
        var wordIndex = 0
        lines.take(3).forEachIndexed { lineIndex, row ->
            var x = width * 0.105f
            val baseline = height * 0.39f + lineIndex * lineHeight
            row.forEachIndexed { index, word ->
                val local = (p * allWords.size - wordIndex).coerceIn(0f, 1f)
                if (wordIndex < visibleCount) {
                    paint.alpha = (255f * CreatorFrameMath.easeOutCubic(local)).toInt().coerceIn(0, 255)
                    canvas.drawText(word, x, baseline, paint)
                }
                x += paint.measureText(word) + paint.measureText(" ")
                wordIndex += 1
            }
        }

        val ruleY = height * 0.59f
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT; strokeWidth = max(3f, min(width, height) * 0.006f)
            strokeCap = Paint.Cap.ROUND; alpha = 225
        }
        canvas.drawLine(width * 0.105f, ruleY, width * (0.105f + 0.79f * p), ruleY, rule)

        val support = clip.supportingText
        if (!support.isNullOrBlank()) {
            val body = textPaint(min(width, height) * 0.029f, Color.rgb(194, 211, 231), bold = false)
            body.alpha = (220f * CreatorFrameMath.easeOutCubic(((p - 0.42f) / 0.58f).coerceIn(0f, 1f))).toInt().coerceIn(0, 220)
            drawWrappedText(canvas, support, body, width * 0.11f, height * 0.69f, width * 0.77f, min(width, height) * 0.045f, 3)
        }
    }

    private fun drawClipCopy(
        canvas: Canvas,
        project: CreatorTimelineProject,
        clip: CreatorTimelineClip,
        progress: Float
    ) {
        val text = clip.headlineText?.takeIf { it.isNotBlank() } ?: project.title
        val paint = textPaint(min(canvas.width, canvas.height) * 0.046f, Color.WHITE, bold = true)
        paint.alpha = (235f * progress).toInt().coerceIn(0, 235)
        drawWrappedText(
            canvas, text, paint,
            canvas.width * 0.07f, canvas.height * 0.78f,
            canvas.width * 0.84f, min(canvas.width, canvas.height) * 0.06f, 2
        )
        if (!clip.supportingText.isNullOrBlank()) {
            val supporting = textPaint(min(canvas.width, canvas.height) * 0.024f, Color.rgb(190, 208, 228))
            supporting.alpha = 225
            drawWrappedText(
                canvas, clip.supportingText, supporting,
                canvas.width * 0.07f, canvas.height * 0.88f,
                canvas.width * 0.84f, min(canvas.width, canvas.height) * 0.035f, 2
            )
        }
    }

    private fun drawSplitScreen(
        canvas: Canvas,
        project: CreatorTimelineProject,
        clip: CreatorTimelineClip,
        progress: Float
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 100, 175, 245) }
        val left = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(85, 62, 124, 196) }
        val right = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(85, 197, 133, 69) }
        canvas.drawRect(0f, 0f, width * 0.5f, height, left)
        canvas.drawRect(width * 0.5f, 0f, width, height, right)
        canvas.drawRect(width * 0.5f - 1f, 0f, width * 0.5f + 1f, height, divider)
        val labelPaint = textPaint(min(width, height) * 0.045f, Color.WHITE, bold = true)
        canvas.drawText("A", width * 0.22f, height * 0.43f, labelPaint)
        canvas.drawText("B", width * 0.72f, height * 0.43f, labelPaint)
        val headline = clip.headlineText?.takeIf { it.isNotBlank() } ?: project.title
        val titlePaint = textPaint(min(width, height) * 0.04f, Color.WHITE, bold = true)
        titlePaint.alpha = (245f * progress).toInt().coerceIn(0, 245)
        drawWrappedText(
            canvas, headline, titlePaint,
            width * 0.06f, height * 0.68f, width * 0.88f,
            min(width, height) * 0.052f, 2
        )
        if (!clip.supportingText.isNullOrBlank()) {
            val supportPaint = textPaint(min(width, height) * 0.024f, Color.rgb(225, 233, 244))
            drawWrappedText(
                canvas, clip.supportingText, supportPaint,
                width * 0.06f, height * 0.82f, width * 0.88f,
                min(width, height) * 0.034f, 2
            )
        }
    }


    private fun textPaint(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size.coerceAtLeast(12f)
            typeface = Typeface.create(
                "sans-serif",
                if (bold) Typeface.BOLD else Typeface.NORMAL
            )
        }

    private fun drawWrappedText(
        canvas: Canvas,
        rawText: String,
        paint: Paint,
        x: Float,
        firstBaseline: Float,
        maxWidth: Float,
        lineHeight: Float,
        maxLines: Int
    ) {
        val words = rawText.replace('\n', ' ').trim().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (current.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                lines += current
                current = word
                if (lines.size >= maxLines) break
            } else {
                current = candidate
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) lines += current
        lines.take(maxLines).forEachIndexed { index, line ->
            canvas.drawText(line, x, firstBaseline + lineHeight * index, paint)
        }
    }

    companion object {
        const val VERSION = "0.2.0-orbital-motion"
        private const val MAX_LONG_EDGE = 2_560
        private const val MAX_SHORT_EDGE = 1_440
        private const val MAX_PREVIEW_PIXELS = 3_686_400L
        private val ACCENT: Int = Color.rgb(73, 171, 255)
    }
}
