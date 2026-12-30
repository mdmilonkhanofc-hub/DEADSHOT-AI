package com.deadshot.ai.core.workflow

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class CreatorProjectRecord(
    val id: String,
    val title: String,
    val format: String,
    val topic: String,
    val status: String,
    val content: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = createdAtEpochMs,
    val archived: Boolean = false,
    val deletedAtEpochMs: Long? = null,
    val workflowStateJson: String? = null
)

data class CreatorProjectVersion(
    val id: String,
    val createdAtEpochMs: Long,
    val snapshot: CreatorProjectRecord
)

/**
 * App-private, bounded project history. It stores text workflow artefacts only;
 * it does not claim to contain rendered media or a completed delivery ZIP.
 */
class CreatorProjectHistoryStore(
    rootDirectory: File,
    private val dataProtector: CreatorProjectDataProtector
) {
    private val projectsDirectory = File(rootDirectory, "projects")
    private val versionsDirectory = File(rootDirectory, "versions")

    init {
        ensureDirectory(projectsDirectory)
        ensureDirectory(versionsDirectory)
    }

    @Synchronized
    fun save(project: CreatorProjectRecord): CreatorProjectRecord {
        validate(project)
        val file = projectFile(project.id)
        val existing = readProject(file)
        if (file.isFile && existing == null) {
            // Never overwrite data that exists but cannot be authenticated/decrypted.
            throw IOException("An existing project record could not be read safely. Its data was preserved.")
        }
        if (existing == null && listFiles(projectsDirectory).size >= MAX_PROJECTS) {
            throw IOException("Project history is full. Archive or permanently delete older projects.")
        }

        val now = System.currentTimeMillis()
        val normalized = project.copy(
            title = project.title.trim(),
            format = project.format.trim(),
            topic = project.topic.trim(),
            content = project.content.take(MAX_CONTENT_CHARS),
            createdAtEpochMs = existing?.createdAtEpochMs ?: project.createdAtEpochMs,
            updatedAtEpochMs = now,
            archived = project.archived,
            deletedAtEpochMs = project.deletedAtEpochMs
        )
        if (existing != null && hasMaterialChanges(existing, normalized)) {
            saveVersion(existing)
        }
        writeProject(normalized)
        return normalized
    }

    @Synchronized
    fun get(id: String): CreatorProjectRecord? = readProject(projectFile(id))

    @Synchronized
    fun list(
        includeArchived: Boolean = false,
        includeDeleted: Boolean = false
    ): List<CreatorProjectRecord> {
        return listFiles(projectsDirectory)
            .map { file ->
                readProject(file) ?: throw IOException("Creator project record disappeared during listing.")
            }
            .filter { includeDeleted || it.deletedAtEpochMs == null }
            .filter { includeArchived || !it.archived }
            .sortedByDescending { it.updatedAtEpochMs }
    }

    @Synchronized
    fun archive(id: String): Boolean = mutate(id) { it.copy(archived = true) }

    /** Restores an archived or soft-deleted project to the active list. */
    @Synchronized
    fun restore(id: String): Boolean = mutate(id) {
        it.copy(archived = false, deletedAtEpochMs = null)
    }

    /** Soft delete: the project and its versions remain recoverable. */
    @Synchronized
    fun delete(id: String): Boolean = mutate(id) {
        it.copy(deletedAtEpochMs = System.currentTimeMillis())
    }

    @Synchronized
    fun permanentlyDelete(id: String): Boolean {
        val project = projectFile(id)
        if (!project.isFile) return false
        val versions = versionDirectory(id)
        // Remove recoverable snapshots first. If cleanup fails, keep the current
        // project record so the owner does not lose the only remaining copy.
        if (versions.exists() && !versions.deleteRecursively()) {
            throw IOException("Could not permanently delete project versions; the current project was preserved.")
        }
        if (!project.delete()) {
            throw IOException("Project versions were removed, but the current project record could not be deleted.")
        }
        return true
    }

    @Synchronized
    fun versionHistory(id: String): List<CreatorProjectVersion> {
        val directory = versionDirectory(id)
        return listFiles(directory)
            .map { file ->
                readVersion(file) ?: throw IOException("Creator project version disappeared during listing.")
            }
            .sortedByDescending { it.createdAtEpochMs }
            .take(MAX_VERSIONS)
    }

    /** Restores one prior text snapshot while preserving the current archive/delete state. */
    @Synchronized
    fun restoreVersion(id: String, versionId: String): Boolean {
        val current = get(id) ?: return false
        val version = versionHistory(id).firstOrNull { it.id == versionId } ?: return false
        val snapshot = version.snapshot
        save(
            current.copy(
                title = snapshot.title,
                format = snapshot.format,
                topic = snapshot.topic,
                status = snapshot.status,
                content = snapshot.content,
                workflowStateJson = snapshot.workflowStateJson
            )
        )
        return true
    }

    private fun mutate(id: String, transform: (CreatorProjectRecord) -> CreatorProjectRecord): Boolean {
        val current = get(id) ?: return false
        save(transform(current))
        return true
    }

    private fun validate(project: CreatorProjectRecord) {
        require(project.id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Project ID is invalid." }
        require(project.title.isNotBlank() && project.title.length <= 160) { "Project title is invalid." }
        require(project.format.isNotBlank() && project.format.length <= 80) { "Project format is invalid." }
        require(project.topic.isNotBlank() && project.topic.length <= 300) { "Project topic is invalid." }
        require(project.status.length <= 40) { "Project status is too long." }
        require(project.content.length <= MAX_CONTENT_CHARS) { "Project content exceeds the storage limit." }
        require(project.workflowStateJson == null || project.workflowStateJson.length <= MAX_WORKFLOW_STATE_CHARS) {
            "Project workflow checkpoint exceeds the storage limit."
        }
    }

    private fun hasMaterialChanges(old: CreatorProjectRecord, new: CreatorProjectRecord): Boolean =
        old.title != new.title ||
            old.format != new.format ||
            old.topic != new.topic ||
            old.status != new.status ||
            old.content != new.content ||
            old.workflowStateJson != new.workflowStateJson ||
            old.archived != new.archived ||
            old.deletedAtEpochMs != new.deletedAtEpochMs

    private fun saveVersion(project: CreatorProjectRecord) {
        val directory = versionDirectory(project.id)
        ensureDirectory(directory)
        val versionId = System.currentTimeMillis().toString() + "-" + UUID.randomUUID().toString().take(8)
        val wrapper = JSONObject()
            .put("version_id", versionId)
            .put("created_at", System.currentTimeMillis())
            .put("snapshot", toJson(project))
        encryptAndWrite(File(directory, versionId + ".json"), wrapper.toString())
        listFiles(directory)
            .map { file ->
                readVersion(file) ?: throw IOException("Creator project version disappeared during retention.")
            }
            .sortedByDescending { it.createdAtEpochMs }
            .drop(MAX_VERSIONS)
            .forEach { version -> File(directory, version.id + ".json").delete() }
    }

    private fun writeProject(project: CreatorProjectRecord) {
        encryptAndWrite(projectFile(project.id), toJson(project).toString())
    }

    private fun readProject(file: File): CreatorProjectRecord? {
        if (!file.exists()) return null
        if (!file.isFile || file.length() !in MIN_ENCRYPTED_FILE_BYTES.toLong()..MAX_ENCRYPTED_FILE_BYTES.toLong()) {
            throw IOException("Existing Creator project record has an invalid file type or size. Its data was preserved.")
        }
        val encrypted = file.readBytes()
        val plaintext = try {
            dataProtector.decrypt(encrypted)
        } catch (failure: Exception) {
            throw IOException("Existing Creator project record could not be authenticated or decrypted. Its data was preserved.", failure)
        } finally {
            encrypted.fill(0)
        }
        try {
            val project = fromJson(JSONObject(String(plaintext, Charsets.UTF_8)))
            require(project.id == file.nameWithoutExtension) {
                "Creator project record identity does not match its file name."
            }
            validate(project)
            project
        } catch (failure: Exception) {
            throw IOException("Existing Creator project record is corrupt or violates its integrity constraints. Its data was preserved.", failure)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun readVersion(file: File): CreatorProjectVersion? {
        if (!file.exists()) return null
        if (!file.isFile || file.length() !in MIN_ENCRYPTED_FILE_BYTES.toLong()..MAX_ENCRYPTED_FILE_BYTES.toLong()) {
            throw IOException("Existing Creator project version has an invalid file type or size. Its data was preserved.")
        }
        val encrypted = file.readBytes()
        val plaintext = try {
            dataProtector.decrypt(encrypted)
        } catch (failure: Exception) {
            throw IOException("Existing Creator project version could not be authenticated or decrypted. Its data was preserved.", failure)
        } finally {
            encrypted.fill(0)
        }
        try {
            val wrapper = JSONObject(String(plaintext, Charsets.UTF_8))
            val version = CreatorProjectVersion(
                id = wrapper.getString("version_id"),
                createdAtEpochMs = wrapper.getLong("created_at"),
                snapshot = fromJson(wrapper.getJSONObject("snapshot"))
            )
            require(version.id == file.nameWithoutExtension) {
                "Creator project version identity does not match its file name."
            }
            validate(version.snapshot)
            version
        } catch (failure: Exception) {
            throw IOException("Existing Creator project version is corrupt or violates its integrity constraints. Its data was preserved.", failure)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun toJson(project: CreatorProjectRecord) = JSONObject()
        .put("id", project.id)
        .put("title", project.title)
        .put("format", project.format)
        .put("topic", project.topic)
        .put("status", project.status)
        .put("content", project.content)
        .put("created_at", project.createdAtEpochMs)
        .put("updated_at", project.updatedAtEpochMs)
        .put("archived", project.archived)
        .put("deleted_at", project.deletedAtEpochMs ?: JSONObject.NULL)
        .put("workflow_state", project.workflowStateJson ?: JSONObject.NULL)

    private fun fromJson(json: JSONObject) = CreatorProjectRecord(
        id = json.getString("id"),
        title = json.getString("title"),
        format = json.getString("format"),
        topic = json.getString("topic"),
        status = json.getString("status"),
        content = json.getString("content"),
        createdAtEpochMs = json.getLong("created_at"),
        updatedAtEpochMs = json.getLong("updated_at"),
        archived = json.optBoolean("archived", false),
        deletedAtEpochMs = if (json.isNull("deleted_at")) null else json.optLong("deleted_at"),
        workflowStateJson = if (json.isNull("workflow_state")) null else json.optString("workflow_state").takeIf { it.isNotBlank() }
    )

    private fun projectFile(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Project ID is invalid." }
        return File(projectsDirectory, id + ".json")
    }

    private fun versionDirectory(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Project ID is invalid." }
        return File(versionsDirectory, id)
    }

    private fun encryptAndWrite(destination: File, value: String) {
        val plaintext = value.toByteArray(Charsets.UTF_8)
        require(plaintext.size <= MAX_PROJECT_PLAINTEXT_BYTES) {
            "Creator project record exceeds the encrypted storage limit."
        }
        try {
            val encrypted = dataProtector.encrypt(plaintext)
            try {
                require(encrypted.size <= MAX_ENCRYPTED_FILE_BYTES) {
                    "Encrypted Creator project record exceeds the storage limit."
                }
                atomicWrite(destination, encrypted)
            } finally {
                encrypted.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun atomicWrite(destination: File, bytes: ByteArray) {
        val parent = destination.parentFile
            ?: throw IOException("Invalid project storage path.")
        ensureDirectory(parent)
        // Each write owns a unique temporary file. Never truncate a predictable
        // sibling such as <record>.tmp that another writer or owner may hold.
        val temporary = File.createTempFile(".${destination.name}.", ".tmp", parent)
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun ensureDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create private Creator History storage.")
        }
        if (!directory.isDirectory) throw IOException("Creator History storage path is not a directory.")
    }

    private fun listFiles(directory: File): List<File> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }
            ?: throw IOException("Could not enumerate Creator History storage safely.")
    }

    private companion object {
        const val MAX_PROJECTS = 60
        const val MIN_ENCRYPTED_FILE_BYTES = 34
        const val MAX_VERSIONS = 8
        const val MAX_CONTENT_CHARS = 60_000
        const val MAX_WORKFLOW_STATE_CHARS = 48_000
        const val MAX_PROJECT_PLAINTEXT_BYTES = (MAX_CONTENT_CHARS + MAX_WORKFLOW_STATE_CHARS) * 4 + 8_192
        const val MAX_ENCRYPTED_FILE_BYTES = MAX_PROJECT_PLAINTEXT_BYTES + 64
    }
}
