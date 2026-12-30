package com.deadshot.ai.core.media

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

enum class CreatorAssetRights { UNREVIEWED, CLEARED_FOR_COMMERCIAL_USE, REJECTED }

data class CreatorTrustedAssetRecord(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sha256: String,
    val byteCount: Long,
    val sourceReference: String,
    val rights: CreatorAssetRights,
    val licenseEvidence: String?
)

/**
 * App-private, streaming import and integrity-checked asset registry.
 * Model output can request an ID, but cannot supply a filesystem path or self-clear rights.
 */
class CreatorTrustedAssetLibrary(
    private val root: File,
    private val maxAssetBytes: Long = DEFAULT_MAX_ASSET_BYTES
) {
    init { require(maxAssetBytes > 0L) }

    @Synchronized
    fun importAsset(
        source: File,
        id: String,
        sourceReference: String,
        rights: CreatorAssetRights = CreatorAssetRights.UNREVIEWED,
        licenseEvidence: String? = null
    ): CreatorTrustedAssetRecord {
        require(ID.matches(id)) { "Asset ID must be a safe 1-64 character identifier." }
        require(sourceReference.isNotBlank()) { "Asset provenance reference is required." }
        require(source.isFile && source.canRead()) { "Source asset is not a readable file." }
        val sourceLength = source.length()
        require(sourceLength > 0L && sourceLength <= maxAssetBytes) {
            "Asset is empty or exceeds the explicitly configured import budget."
        }
        if (rights == CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE) {
            require(!licenseEvidence.isNullOrBlank()) { "Commercial clearance requires recorded license evidence." }
        }
        val mime = detectMime(source)
        require(mime != null) { "Unsupported asset type. Allowed: JPEG, PNG, WebP, MP4, WebM and WAV." }

        val canonicalRoot = root.canonicalFile
        if (!canonicalRoot.exists() && !canonicalRoot.mkdirs()) {
            throw IOException("Could not create private asset library storage.")
        }
        require(canonicalRoot.isDirectory && canonicalRoot.canWrite()) {
            "Private asset library storage is not writable."
        }
        val directory = File(canonicalRoot, id).canonicalFile
        require(directory.parentFile == canonicalRoot) { "Asset directory escaped the private library." }
        require(!directory.exists()) { "Asset ID already exists; import with a new ID to preserve originals." }
        if (!directory.mkdir()) throw IOException("Could not create private asset directory.")

        // This is a streaming file copy, not an in-memory media import. The default
        // budget is Long.MAX_VALUE; available storage and filesystem errors are the
        // effective capacity. A caller may still pass an explicit deployment budget.
        if (directory.usableSpace < sourceLength) {
            val availableBytes = directory.usableSpace
            directory.delete()
            throw IOException(
                "Not enough free storage for this asset. Required " + sourceLength +
                    " bytes; available " + availableBytes + " bytes."
            )
        }

        val target = File(directory, "asset.bin")
        val temp = File.createTempFile(".deadshot-asset-", ".part", directory)
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total = try {
                            Math.addExact(total, read.toLong())
                        } catch (overflow: ArithmeticException) {
                            throw IOException("Asset byte count exceeded the supported file-system range.", overflow)
                        }
                        if (total > sourceLength || total > maxAssetBytes) {
                            throw IOException("Source asset changed or exceeded its configured import budget.")
                        }
                        if (directory.usableSpace < read.toLong()) {
                            throw IOException("Asset import stopped because available storage was exhausted.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                    output.fd.sync()
                    if (total != sourceLength || source.length() != sourceLength) {
                        throw IOException("Source asset changed while it was being imported.")
                    }
                }
            }
            val hash = sha256(temp)
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            val record = CreatorTrustedAssetRecord(
                id, target.name, mime, hash, target.length(),
                sourceReference.trim(), rights, licenseEvidence?.trim()
            )
            writeManifest(directory, record)
            return record
        } catch (error: Exception) {
            if (temp.exists()) temp.delete()
            if (target.exists()) target.delete()
            directory.deleteRecursively()
            throw error
        }
    }

    @Synchronized
    fun resolve(id: String): File {
        require(ID.matches(id)) { "Invalid asset ID." }
        val directory = File(root, id).canonicalFile
        require(directory.parentFile == root.canonicalFile) { "Asset path escaped the private library." }
        val record = readManifest(directory)
        val file = File(directory, record.fileName).canonicalFile
        require(file.parentFile == directory && file.isFile && file.length() == record.byteCount) {
            "Asset file is missing or its size changed."
        }
        require(sha256(file) == record.sha256) { "Asset checksum mismatch; refusing to use modified media." }
        return file
    }

    /** Lists only manifests that can be parsed; callers still resolve/hash-check before use. */
    @Synchronized
    fun listRecords(): List<CreatorTrustedAssetRecord> {
        if (!root.isDirectory) return emptyList()
        return root.listFiles().orEmpty()
            .filter { it.isDirectory && ID.matches(it.name) }
            .sortedBy { it.name }
            .mapNotNull { directory -> runCatching { readManifest(directory) }.getOrNull() }
    }

    @Synchronized
    fun record(id: String): CreatorTrustedAssetRecord {
        require(ID.matches(id))
        val directory = File(root, id).canonicalFile
        require(directory.parentFile == root.canonicalFile)
        return readManifest(directory)
    }

    /** Only integrity-valid assets with explicit license evidence enter the final-export trust set. */
    @Synchronized
    fun commerciallyClearedAssetIds(): Set<String> {
        if (!root.isDirectory) return emptySet()
        return root.listFiles().orEmpty().filter { it.isDirectory && ID.matches(it.name) }.mapNotNull { directory ->
            try {
                val record = readManifest(directory)
                if (record.rights == CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE &&
                    !record.licenseEvidence.isNullOrBlank() && resolve(record.id).isFile
                ) record.id else null
            } catch (_: Exception) { null }
        }.toSet()
    }
    @Synchronized
    fun setRights(id: String, rights: CreatorAssetRights, licenseEvidence: String? = null): CreatorTrustedAssetRecord {
        val current = record(id)
        if (rights == CreatorAssetRights.CLEARED_FOR_COMMERCIAL_USE) {
            require(!licenseEvidence.isNullOrBlank()) { "Commercial clearance requires recorded license evidence." }
        }
        val updated = current.copy(rights = rights, licenseEvidence = licenseEvidence?.trim())
        writeManifest(File(root, id), updated)
        return updated
    }

    private fun writeManifest(directory: File, record: CreatorTrustedAssetRecord) {
        val props = Properties().apply {
            setProperty("id", record.id); setProperty("fileName", record.fileName)
            setProperty("mimeType", record.mimeType); setProperty("sha256", record.sha256)
            setProperty("byteCount", record.byteCount.toString()); setProperty("sourceReference", record.sourceReference)
            setProperty("rights", record.rights.name); setProperty("licenseEvidence", record.licenseEvidence.orEmpty())
        }
        val temp = File.createTempFile(".manifest-", ".part", directory)
        val manifest = File(directory, "manifest.properties")
        try {
            FileOutputStream(temp).use { output ->
                props.store(output, "DEADSHOT trusted asset record")
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(
                    temp.toPath(), manifest.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (unsupported: java.nio.file.AtomicMoveNotSupportedException) {
                throw IOException("Asset manifest storage does not support atomic replacement.", unsupported)
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun readManifest(directory: File): CreatorTrustedAssetRecord {
        val manifest = File(directory, "manifest.properties")
        require(manifest.isFile) { "Asset record does not exist." }
        val props = Properties().apply { FileInputStream(manifest).use { load(it) } }
        return CreatorTrustedAssetRecord(
            props.getProperty("id") ?: error("Asset ID missing."),
            props.getProperty("fileName") ?: error("Asset filename missing."),
            props.getProperty("mimeType") ?: error("Asset MIME type missing."),
            props.getProperty("sha256") ?: error("Asset hash missing."),
            props.getProperty("byteCount")?.toLongOrNull() ?: error("Asset size invalid."),
            props.getProperty("sourceReference") ?: error("Asset provenance missing."),
            CreatorAssetRights.valueOf(props.getProperty("rights") ?: error("Asset rights missing.")),
            props.getProperty("licenseEvidence")?.ifBlank { null }
        )
    }

    private fun detectMime(file: File): String? = when (file.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "wav" -> "audio/wav"
        else -> null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEFAULT_MAX_ASSET_BYTES = Long.MAX_VALUE
        private const val COPY_BUFFER_BYTES = 64 * 1024
        val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
