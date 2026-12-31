package com.deadshot.ai.core.media

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Safe, versioned scene language used by code-directed video generation.
 * The model may describe drawing primitives and entrance animation only. This
 * parser never compiles or executes model-authored Kotlin, JavaScript or shaders.
 */
data class CreatorMotionCodeCommand(
    val op: String, val x: Float, val y: Float, val width: Float, val height: Float,
    val radius: Float, val size: Float, val color: String, val strokeColor: String?,
    val strokeWidth: Float, val text: String?, val align: String,
    val startFraction: Float, val durationFraction: Float, val enter: String, val easing: String
)

object CreatorMotionCodeCompiler {
    const val SCHEMA_VERSION = 1
    const val MAX_SOURCE_CHARS = 2_000
    const val MAX_COMMANDS = 8
    private val COLOR = Regex("^#[0-9A-Fa-f]{6}$")
    private val ROOT_KEYS = setOf("schema_version", "commands")
    private val COMMAND_KEYS = setOf(
        "op", "x", "y", "width", "height", "radius", "size", "color",
        "stroke_color", "stroke_width", "text", "align", "start_fraction",
        "duration_fraction", "enter", "easing"
    )

    fun compile(source: String, spokenUnit: String): String {
        require(spokenUnit.isNotBlank()) { "A spoken narration unit is required for Motion Code validation." }
        val commands = decodeInternal(source)
        commands.filter { it.op == "text" }.forEach { command ->
            require(spokenUnit.contains(command.text.orEmpty(), ignoreCase = true)) {
                "Motion Code text must be a verbatim substring of its own narration unit."
            }
        }
        val array = JSONArray()
        commands.forEach { command ->
            array.put(JSONObject()
                .put("op", command.op).put("x", command.x.toDouble()).put("y", command.y.toDouble())
                .put("width", command.width.toDouble()).put("height", command.height.toDouble())
                .put("radius", command.radius.toDouble()).put("size", command.size.toDouble())
                .put("color", command.color).put("stroke_color", command.strokeColor ?: JSONObject.NULL)
                .put("stroke_width", command.strokeWidth.toDouble()).put("text", command.text ?: JSONObject.NULL)
                .put("align", command.align).put("start_fraction", command.startFraction.toDouble())
                .put("duration_fraction", command.durationFraction.toDouble())
                .put("enter", command.enter).put("easing", command.easing))
        }
        return JSONObject().put("schema_version", SCHEMA_VERSION).put("commands", array).toString()
            .also { require(it.length <= MAX_SOURCE_CHARS) { "Canonical Motion Code exceeds its size limit." } }
    }

    fun decode(source: String): List<CreatorMotionCodeCommand> = decodeInternal(source)

    private fun decodeInternal(source: String): List<CreatorMotionCodeCommand> {
        require(source.isNotBlank() && source.length <= MAX_SOURCE_CHARS) {
            "Motion Code is empty or exceeds its 2 KB scene limit."
        }
        val root = JSONObject(source)
        val rootKeys = root.keys().asSequence().toSet()
        require(rootKeys == ROOT_KEYS) { "Motion Code root must contain only schema_version and commands." }
        require(root.getInt("schema_version") == SCHEMA_VERSION) { "Unsupported Motion Code schema version." }
        val commands = root.getJSONArray("commands")
        require(commands.length() in 1..MAX_COMMANDS) { "Each scene must contain 1-$MAX_COMMANDS drawing commands." }
        return (0 until commands.length()).map { index ->
            val item = commands.getJSONObject(index)
            require(item.keys().asSequence().all { it in COMMAND_KEYS }) {
                "Motion Code command ${index + 1} contains an unsupported field."
            }
            val op = item.getString("op")
            require(op in setOf("rect", "circle", "line", "text")) {
                "Motion Code command ${index + 1} uses an unsupported drawing operation."
            }
            fun number(key: String, default: Double? = null): Float {
                require(item.has(key) || default != null) { "Motion Code command ${index + 1} is missing $key." }
                val value = if (item.has(key)) item.getDouble(key) else default!!
                require(value.isFinite()) { "Motion Code field $key must be finite." }
                return value.toFloat()
            }
            val x = number("x")
            val y = number("y")
            val width = number("width", 0.0)
            val height = number("height", 0.0)
            val radius = number("radius", 0.0)
            val size = number("size", 0.055)
            val color = item.getString("color")
            require(COLOR.matches(color)) { "Motion Code colors must be six-digit #RRGGBB values." }
            val strokeColor = if (item.has("stroke_color") && !item.isNull("stroke_color")) {
                item.getString("stroke_color").also {
                    require(COLOR.matches(it)) { "Motion Code stroke_color must be a six-digit #RRGGBB value." }
                }
            } else null
            val strokeWidth = number("stroke_width", 0.0)
            val text = if (item.has("text") && !item.isNull("text")) item.getString("text") else null
            val align = item.optString("align", "left")
            val start = number("start_fraction", 0.0)
            val duration = number("duration_fraction", 1.0)
            val enter = item.optString("enter", "fade")
            val easing = item.optString("easing", "ease_out")
            require(x in 0f..1f && y in 0f..1f) { "Motion Code x/y coordinates must be normalized to 0..1." }
            require(strokeWidth in 0f..0.05f) { "Motion Code stroke_width is outside the safe range." }
            require(start >= 0f && duration > 0f && start + duration <= 1.00001f) {
                "Motion Code timing fractions must fit inside their scene."
            }
            require(enter in setOf("none", "fade", "scale", "slide_up", "slide_left")) {
                "Unsupported Motion Code entrance animation."
            }
            require(easing in setOf("linear", "ease_out", "ease_in_out")) {
                "Unsupported Motion Code easing curve."
            }
            when (op) {
                "rect" -> require(width > 0f && height > 0f && width <= 1f && height <= 1f &&
                    x + width <= 1.00001f && y + height <= 1.00001f) {
                    "Motion Code rectangle must stay inside the normalized canvas."
                }
                "circle" -> require(radius in 0.002f..0.48f && x - radius >= 0f &&
                    x + radius <= 1f && y - radius >= 0f && y + radius <= 1f) {
                    "Motion Code circle must stay inside the normalized canvas."
                }
                "line" -> require((width != 0f || height != 0f) &&
                    x + width in 0f..1f && y + height in 0f..1f) {
                    "Motion Code line endpoints must stay inside the normalized canvas."
                }
                "text" -> {
                    require(!text.isNullOrBlank() && text.length <= 160) {
                        "Motion Code text must contain 1-160 characters."
                    }
                    require(text.none { it.isISOControl() && it != '\n' && it != '\t' }) {
                        "Motion Code text contains a control character."
                    }
                    require(size in 0.008f..0.20f && align in setOf("left", "center", "right")) {
                        "Motion Code text size or alignment is outside the supported range."
                    }
                }
            }
            CreatorMotionCodeCommand(
                op, x, y, width, height, radius, size, color, strokeColor, strokeWidth,
                text, align, start, duration, enter, easing
            )
        }
    }
}

/** Deterministic Canvas interpreter for the validated drawing-command allowlist. */
class CreatorMotionCodeRenderer {
    private val commandCache = object : LinkedHashMap<String, List<CreatorMotionCodeCommand>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CreatorMotionCodeCommand>>?): Boolean =
            size > 128
    }

    fun draw(canvas: Canvas, clip: CreatorTimelineClip, frameIndex: Long) {
        val source = clip.motionCode ?: return
        val commands = synchronized(commandCache) {
            commandCache[source] ?: CreatorMotionCodeCompiler.decode(source).also { commandCache[source] = it }
        }
        val progress = ((frameIndex - clip.startFrame).toDouble() / clip.durationFrames.toDouble())
            .toFloat().coerceIn(0f, 1f)
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val unit = min(width, height)
        commands.forEach { command ->
            if (progress + 0.000001f < command.startFraction) return@forEach
            val phase = ((progress - command.startFraction) / command.durationFraction).coerceIn(0f, 1f)
            val eased = when (command.easing) {
                "linear" -> phase
                "ease_in_out" -> phase * phase * (3f - 2f * phase)
                else -> 1f - (1f - phase) * (1f - phase)
            }
            val alpha = if (command.enter == "fade") (255f * eased).toInt().coerceIn(0, 255) else 255
            val scale = if (command.enter == "scale") 0.68f + 0.32f * eased else 1f
            val shift = when (command.enter) {
                "slide_up" -> unit * 0.055f * (1f - eased)
                "slide_left" -> -unit * 0.055f * (1f - eased)
                else -> 0f
            }
            val px = command.x * width
            val py = command.y * height
            val anchorX = when (command.op) {
                "rect" -> px + command.width * width / 2f
                "line" -> px + command.width * width / 2f
                else -> px
            }
            val anchorY = when (command.op) {
                "rect" -> py + command.height * height / 2f
                "line" -> py + command.height * height / 2f
                else -> py
            }
            canvas.save()
            if (command.enter == "slide_up") canvas.translate(0f, shift)
            if (command.enter == "slide_left") canvas.translate(shift, 0f)
            if (scale != 1f) canvas.scale(scale, scale, anchorX, anchorY)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor(command.color)
                this.alpha = alpha
            }
            when (command.op) {
                "rect" -> {
                    canvas.drawRect(px, py, px + command.width * width, py + command.height * height, paint)
                    command.strokeColor?.let { color ->
                        paint.color = Color.parseColor(color)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = max(1.5f, command.strokeWidth * unit)
                        canvas.drawRect(px, py, px + command.width * width, py + command.height * height, paint)
                    }
                }
                "circle" -> {
                    canvas.drawCircle(px, py, command.radius * unit, paint)
                    command.strokeColor?.let { color ->
                        paint.color = Color.parseColor(color)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = max(1.5f, command.strokeWidth * unit)
                        canvas.drawCircle(px, py, command.radius * unit, paint)
                    }
                }
                "line" -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = max(1.5f, command.strokeWidth * unit)
                    canvas.drawLine(px, py, px + command.width * width, py + command.height * height, paint)
                }
                "text" -> {
                    paint.textSize = command.size * unit
                    paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    paint.textAlign = when (command.align) {
                        "center" -> Paint.Align.CENTER
                        "right" -> Paint.Align.RIGHT
                        else -> Paint.Align.LEFT
                    }
                    command.text.orEmpty().split('\n').take(3).forEachIndexed { index, line ->
                        canvas.drawText(line, px, py + index.toFloat() * paint.textSize * 1.18f, paint)
                    }
                }
            }
            canvas.restore()
        }
    }
}
