package com.deadshot.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.deadshot.ai.core.skills.CreatorThumbnailImageRenderer
import com.deadshot.ai.core.skills.CreatorThumbnailVariant
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class CreatorThumbnailImageRendererInstrumentedTest {
    @Test
    fun createsThreeDistinctValid1280x720JpegsFromTheSameFrame() {
        val source = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(source)
            canvas.drawColor(Color.rgb(16, 42, 72))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(70, 155, 210) }
            canvas.drawCircle(680f, 230f, 170f, paint)
            val hashes = mutableSetOf<String>()
            CreatorThumbnailVariant.values().forEach { variant ->
                val image = CreatorThumbnailImageRenderer.render(
                    source, "বাংলা প্রযুক্তি প্রতিবেদন", variant
                )
                try {
                    assertEquals(CreatorThumbnailImageRenderer.WIDTH, image.width)
                    assertEquals(CreatorThumbnailImageRenderer.HEIGHT, image.height)
                    val bytes = ByteArrayOutputStream().use { output ->
                        assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 90, output))
                        output.toByteArray()
                    }
                    assertTrue(bytes.size > 2_048)
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    assertEquals(1_280, decoded.width)
                    assertEquals(720, decoded.height)
                    decoded.recycle()
                    hashes += MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString("") { "%02x".format(it) }
                } finally {
                    image.recycle()
                }
            }
            assertEquals(3, hashes.size)
            assertNotEquals(
                CreatorThumbnailVariant.CINEMATIC.id,
                CreatorThumbnailVariant.EDITORIAL.id
            )
        } finally {
            source.recycle()
        }
    }
}
