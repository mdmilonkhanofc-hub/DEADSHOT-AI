package com.deadshot.ai.core.skills

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** Three deterministic, local layouts built from a validated project frame. */
enum class CreatorThumbnailVariant(val id: String) {
    CINEMATIC("cinematic"),
    EDITORIAL("editorial"),
    MINIMAL("minimal")
}

object CreatorThumbnailImageRenderer {
    const val WIDTH = 1_280
    const val HEIGHT = 720

    fun render(source: Bitmap, title: String, variant: CreatorThumbnailVariant): Bitmap {
        require(!source.isRecycled && source.width > 0 && source.height > 0) {
            "Thumbnail source frame is invalid."
        }
        require(title.isNotBlank() && title.length <= 100) {
            "Thumbnail title must contain 1–100 characters."
        }
        val output = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            val targetAspect = WIDTH.toFloat() / HEIGHT
            val sourceAspect = source.width.toFloat() / source.height
            val sourceRect = if (sourceAspect > targetAspect) {
                val width = (source.height * targetAspect).toInt().coerceIn(1, source.width)
                val left = (source.width - width) / 2
                Rect(left, 0, left + width, source.height)
            } else {
                val height = (source.width / targetAspect).toInt().coerceIn(1, source.height)
                val top = (source.height - height) / 2
                Rect(0, top, source.width, top + height)
            }
            canvas.drawBitmap(
                source,
                sourceRect,
                RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            drawComposition(canvas, title.trim().replace(Regex("\\s+"), " "), variant)
            return output
        } catch (failure: Exception) {
            output.recycle()
            throw failure
        }
    }

    private fun drawComposition(canvas: Canvas, title: String, variant: CreatorThumbnailVariant) {
        val accent = Color.rgb(81, 193, 255)
        val shade = Paint(Paint.ANTI_ALIAS_FLAG)
        when (variant) {
            CreatorThumbnailVariant.CINEMATIC -> {
                shade.shader = LinearGradient(
                    0f, 330f, 0f, HEIGHT.toFloat(),
                    intArrayOf(Color.TRANSPARENT, Color.argb(238, 2, 7, 18)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 330f, WIDTH.toFloat(), HEIGHT.toFloat(), shade)
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(58f, 526f, 228f, 536f), 5f, 5f, line)
                drawTitle(canvas, title, 58f, 602f, 1_164f, 56f, 64f)
            }
            CreatorThumbnailVariant.EDITORIAL -> {
                shade.shader = LinearGradient(
                    0f, 0f, 980f, 0f,
                    intArrayOf(Color.argb(242, 3, 9, 22), Color.argb(218, 5, 13, 28), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), shade)
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(62f, 120f, 75f, 585f), 6f, 6f, line)
                drawTitle(canvas, title, 112f, 360f, 690f, 62f, 72f)
            }
            CreatorThumbnailVariant.MINIMAL -> {
                shade.color = Color.argb(224, 3, 10, 24)
                canvas.drawRoundRect(RectF(48f, 484f, 1_232f, 674f), 24f, 24f, shade)
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(78f, 516f, 91f, 642f), 6f, 6f, line)
                drawTitle(canvas, title, 120f, 590f, 1_060f, 48f, 58f)
            }
        }
    }

    private fun drawTitle(
        canvas: Canvas,
        title: String,
        left: Float,
        firstBaseline: Float,
        maxWidth: Float,
        textSize: Float,
        lineHeight: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setShadowLayer(5f, 0f, 2f, Color.BLACK)
        }
        val allLines = wrap(title, paint, maxWidth)
        val lines = allLines.take(2).toMutableList()
        if (allLines.size > 2 && lines.isNotEmpty()) {
            var last = lines.last() + "…"
            while (last.isNotEmpty() && paint.measureText(last) > maxWidth) {
                last = last.dropLast(2) + "…"
            }
            lines[lines.lastIndex] = last
        }
        val baseline = firstBaseline - (lines.size - 1) * lineHeight
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, left, baseline + index * lineHeight, paint)
        }
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { word ->
            val candidate = if (current.isBlank()) word else "$current $word"
            if (current.isNotBlank() && paint.measureText(candidate) > maxWidth) {
                lines += current
                current = word
            } else {
                current = candidate
            }
        }
        if (current.isNotBlank()) lines += current
        return lines
    }
}
