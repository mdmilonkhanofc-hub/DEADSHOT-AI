package com.deadshot.ai.core.media

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class WikimediaCommonsAssetSourceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun importsLicensedImageWithoutAFixedApplicationByteCeiling() {
        val assetsRoot = File(temporary.root, "project/assets")
        val source = WikimediaCommonsAssetSource(
            getJson = { response("CC BY-SA 4.0", "image/png", "observatory.png") },
            download = { _, destination ->
                RandomAccessFile(destination, "rw").use { file ->
                    file.write(PNG_SIGNATURE)
                    file.setLength(25L * 1024L * 1024L + 1L)
                }
            }
        )
        val imported = source.searchAndImport("ancient observatory", "commons-project01", assetsRoot)
        assertEquals(1, imported.size)
        val record = imported.single().asset
        assertEquals(CreatorAssetRights.UNREVIEWED, record.rights)
        assertTrue(record.byteCount > 25L * 1024L * 1024L)
        assertTrue(CreatorTrustedAssetLibrary(assetsRoot).resolve(record.id).isFile)
    }

    @Test
    fun importsCommonsVideoAndRetainsUnreviewedRights() {
        val assetsRoot = File(temporary.root, "video-project/assets")
        val source = WikimediaCommonsAssetSource(
            getJson = { response("CC BY 4.0", "video/webm", "example.webm") },
            download = { _, destination ->
                destination.writeBytes(byteArrayOf(0x1a.toByte(), 0x45.toByte(), 0xdf.toByte(), 0xa3.toByte(), 1, 2, 3))
            }
        )
        val imported = source.searchAndImportVideos("space exploration", assetsRoot, limit = 2)
        assertEquals(1, imported.size)
        assertEquals("video/webm", imported.single().asset.mimeType)
        assertEquals(CreatorAssetRights.UNREVIEWED, imported.single().asset.rights)
        assertTrue(CreatorTrustedAssetLibrary(assetsRoot).resolve(imported.single().asset.id).isFile)
    }

    @Test
    fun rejectsNonCommercialLicencesBeforeDownloading() {
        val source = WikimediaCommonsAssetSource(
            getJson = { response("CC BY-NC 4.0", "image/png", "restricted.png") },
            download = { _, _ -> throw AssertionError("A non-commercial candidate must not be downloaded.") }
        )
        assertTrue(source.searchAndImport("historical observatory", "commons-project02",
            File(temporary.root, "restricted/assets")).isEmpty())
    }

    private fun response(license: String, mime: String, filename: String): JSONObject {
        val metadata = JSONObject()
            .put("LicenseShortName", JSONObject().put("value", license))
            .put("LicenseUrl", JSONObject().put("value", "https://creativecommons.org/licenses/by-sa/4.0/"))
            .put("Artist", JSONObject().put("value", "Example archive"))
            .put("Credit", JSONObject().put("value", "Open media archive"))
            .put("UsageTerms", JSONObject().put("value", "Attribution required"))
        val mediaUrl = "https://upload.wikimedia.org/wikipedia/commons/a/a0/$filename"
        val media = JSONObject().put("url", mediaUrl).put("mime", mime).put("extmetadata", metadata)
        val page = JSONObject()
            .put("title", "File:$filename")
            .put("canonicalurl", "https://commons.wikimedia.org/wiki/File:$filename")
            .put("imageinfo", JSONArray().put(media))
        return JSONObject().put("query", JSONObject().put("pages", JSONObject().put("42", page)))
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    }
}
