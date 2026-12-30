package com.deadshot.ai.core.media

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class CreatorDeliveryPackageRequest(
    val finalDocumentary: File,
    val shorts: List<File>,
    val metadataText: String,
    val thumbnailOptions: List<File>,
    val videoQaReceipts: List<CreatorIndependentMediaQaReceipt>
)

data class CreatorDeliveryPackageReceipt(
    val archive: File,
    val entryNames: List<String>,
    val sha256: String,
    val byteCount: Long
)

/** Builds the exact owner-requested delivery ZIP; no project/intermediate files are included. */
class CreatorDeliveryPackager {
    fun packageFinal(request: CreatorDeliveryPackageRequest, destination: File): CreatorDeliveryPackageReceipt {
        require(request.finalDocumentary.isFile && request.finalDocumentary.canRead()) { "Final documentary video is missing." }
        require(request.shorts.size == 3 && request.shorts.all { it.isFile && it.canRead() }) { "Exactly three readable Shorts videos are required." }
        require(request.thumbnailOptions.size == 3 || request.thumbnailOptions.size == 5) { "Exactly three or five thumbnail options are required." }
        require(request.thumbnailOptions.all { it.isFile && it.canRead() }) { "One or more thumbnail files are missing." }
        val videoInputs = listOf(request.finalDocumentary) + request.shorts
        require(request.videoQaReceipts.size == 4 && request.videoQaReceipts.all { it.passed && it.issues.isEmpty() }) {
            "Independent media QA must pass for the documentary and all three Shorts before packaging."
        }
        val receiptsByPath = request.videoQaReceipts.associateBy { it.file.canonicalPath }
        require(receiptsByPath.size == 4 && videoInputs.all { input ->
            val receipt = receiptsByPath[input.canonicalPath]
            receipt != null && receipt.file.isFile && sha256(input).equals(receipt.sha256, ignoreCase = true)
        }) { "Every packaged video must have a matching independent QA receipt and unchanged SHA-256." }
        require(request.metadataText.isNotBlank()) { "A complete metadata/references TXT is required." }
        val requiredSections = listOf("MAIN DOCUMENTARY", "SHORT 1", "SHORT 2", "SHORT 3", "REFERENCES")
        require(requiredSections.all { request.metadataText.contains(it, ignoreCase = true) }) {
            "Metadata TXT must contain the main documentary, all three Shorts and references sections."
        }
        val inputs = listOf(request.finalDocumentary) + request.shorts + request.thumbnailOptions
        require(inputs.map { it.canonicalPath }.distinct().size == inputs.size) { "Duplicate input files are not allowed." }
        val parent = destination.canonicalFile.parentFile ?: error("Invalid destination path.")
        require(parent.exists() || parent.mkdirs()) { "Could not create delivery directory." }
        require(inputs.none { it.canonicalFile == destination.canonicalFile }) { "Archive cannot overwrite an input file." }
        if (parent.usableSpace <= 0L) throw IOException("Delivery storage is full.")
        val temp = File.createTempFile(".${destination.name}.", ".part", parent)
        val names = mutableListOf<String>()
        try {
            FileOutputStream(temp).use { fileOutput ->
                ZipOutputStream(fileOutput).use { zip ->
                    fun ensureStorageAvailable() {
                        if (parent.usableSpace <= 0L) {
                            throw IOException("Delivery packaging stopped because available storage was exhausted.")
                        }
                    }

                    fun add(file: File, entryName: String) {
                        require(entryName !in names) { "Duplicate package entry." }
                        zip.putNextEntry(ZipEntry(entryName).apply { time = 0L })
                        FileInputStream(file).use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                zip.write(buffer, 0, count)
                                ensureStorageAvailable()
                            }
                        }
                        zip.closeEntry()
                        names += entryName
                    }

                    add(request.finalDocumentary, "documentary/final-documentary.mp4")
                    request.shorts.forEachIndexed { index, file ->
                        add(file, "shorts/short-${index + 1}.mp4")
                    }

                    zip.putNextEntry(ZipEntry("metadata-and-references.txt").apply { time = 0L })
                    val metadataWriter = OutputStreamWriter(zip, Charsets.UTF_8)
                    metadataWriter.write(request.metadataText)
                    metadataWriter.flush()
                    ensureStorageAvailable()
                    zip.closeEntry()
                    names += "metadata-and-references.txt"

                    request.thumbnailOptions.forEachIndexed { index, file ->
                        val extension = file.extension.lowercase()
                            .takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "img"
                        add(file, "thumbnails/thumbnail-${index + 1}.$extension")
                    }

                    zip.finish()
                    zip.flush()
                    fileOutput.fd.sync()
                }
            }
            require(temp.isFile && temp.length() > 0L) { "Delivery archive is empty or incomplete." }
            val hash = sha256(temp)
            try {
                java.nio.file.Files.move(
                    temp.toPath(), destination.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            } catch (unsupported: java.nio.file.AtomicMoveNotSupportedException) {
                throw IOException("This filesystem does not support atomic delivery-package finalization.", unsupported)
            }
            return CreatorDeliveryPackageReceipt(destination.canonicalFile, names.toList(), hash, destination.length())
        } catch (error: Exception) {
            if (temp.exists()) temp.delete()
            throw error
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
