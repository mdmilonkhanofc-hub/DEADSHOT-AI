package com.deadshot.ai.core.scheduling

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class OwnerScheduleStatus {
    SCHEDULED,
    WAITING_FOR_NETWORK,
    PAUSED_OFFLINE,
    NEEDS_OWNER_RESUME,
    RUNNING,
    APPROVAL_EXECUTING,
    COMPLETED,
    AWAITING_APPROVAL,
    NEEDS_REVIEW,
    FAILED,
    CANCELLED
}

data class OwnerScheduledTask(
    val id: String,
    val command: String,
    val runAtEpochMillis: Long,
    val intervalMillis: Long?,
    val requiresNetwork: Boolean,
    val enabled: Boolean,
    val status: OwnerScheduleStatus,
    val createdAtEpochMillis: Long,
    val lastRunAtEpochMillis: Long? = null,
    val lastResult: String? = null
) {
    init {
        require(id.matches(Regex("[A-Za-z0-9._-]{8,80}")))
        require(command.isNotBlank() && command.length <= 12_000)
        require(runAtEpochMillis > 0L)
        require(intervalMillis == null || intervalMillis >= MIN_PERIODIC_INTERVAL_MILLIS)
        require(createdAtEpochMillis > 0L)
    }

    companion object {
        const val MIN_PERIODIC_INTERVAL_MILLIS = 15L * 60L * 1000L
    }
}

/** Keystore-backed encrypted persistence for user-authored scheduled commands. */
class EncryptedOwnerScheduleStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "secure/owner-schedules.v1")
    private val alias = "deadshot.owner-schedules.v1"

    suspend fun put(task: OwnerScheduledTask) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            records.put(task.id, encode(task))
            writeAll(records)
        }
    }

    suspend fun find(id: String): OwnerScheduledTask? = withContext(Dispatchers.IO) {
        mutex.withLock { readAll().optJSONObject(id)?.let(::decode) }
    }

    suspend fun list(): List<OwnerScheduledTask> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            records.keys().asSequence()
                .mapNotNull { records.optJSONObject(it)?.let(::decode) }
                .sortedBy { it.runAtEpochMillis }
                .toList()
        }
    }

    suspend fun update(
        id: String,
        transform: (OwnerScheduledTask) -> OwnerScheduledTask
    ): OwnerScheduledTask = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            val current = records.optJSONObject(id)?.let(::decode)
                ?: error("Scheduled task was not found.")
            val updated = transform(current)
            require(updated.id == current.id && updated.command == current.command) {
                "An execution update cannot change a scheduled command or its identity."
            }
            records.put(id, encode(updated))
            writeAll(records)
            updated
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            records.remove(id)
            writeAll(records)
        }
    }

    private fun readAll(): JSONObject {
        if (!file.exists()) return JSONObject()
        require(file.length() in MIN_ENCRYPTED_BYTES.toLong()..MAX_STORE_BYTES.toLong()) {
            "Encrypted owner schedule store size is invalid."
        }
        val bytes = file.readBytes()
        return try {
            require(bytes.size in MIN_ENCRYPTED_BYTES..MAX_STORE_BYTES &&
                bytes[0].toInt() == FORMAT_VERSION
            ) {
                "Encrypted owner schedule store format is invalid."
            }
            val buffer = ByteBuffer.wrap(bytes)
            buffer.get()
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted owner schedule store is truncated."
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            try {
                val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
                try {
                    val plaintext = run {
                        val cipher = Cipher.getInstance(TRANSFORMATION)
                        cipher.init(
                            Cipher.DECRYPT_MODE,
                            key(createIfMissing = false),
                            GCMParameterSpec(128, iv)
                        )
                        cipher.updateAAD(AAD)
                        cipher.doFinal(ciphertext)
                    }
                    try {
                        val records = JSONObject(String(plaintext, Charsets.UTF_8))
                        require(records.length() <= MAX_TASKS) {
                            "Owner schedule contains too many scheduled tasks."
                        }
                        val iterator = records.keys()
                        while (iterator.hasNext()) {
                            val id = iterator.next()
                            require(decode(records.getJSONObject(id)).id == id) {
                                "Scheduled task key does not match the encrypted record identity."
                            }
                        }
                        records
                    } finally {
                        plaintext.fill(0)
                    }
                } finally {
                    ciphertext.fill(0)
                }
            } finally {
                iv.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun writeAll(records: JSONObject) {
        require(records.length() <= MAX_TASKS) {
            "Owner schedule task count exceeds the mobile limit."
        }
        val plaintext = records.toString().toByteArray(Charsets.UTF_8)
        require(plaintext.size <= MAX_STORE_BYTES - 64) {
            "Owner schedule encrypted data exceeds the mobile storage limit."
        }
        val parent = file.parentFile ?: error("Owner schedule storage directory is unavailable.")
        if (!parent.exists() && !parent.mkdirs()) {
            error("Owner schedule storage directory could not be created.")
        }
        val temporary = File.createTempFile("." + file.name + ".", ".tmp", parent)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
            cipher.updateAAD(AAD)
            val ciphertext = cipher.doFinal(plaintext)
            try {
                val encoded = ByteBuffer.allocate(2 + cipher.iv.size + ciphertext.size)
                    .put(FORMAT_VERSION.toByte()).put(cipher.iv.size.toByte()).put(cipher.iv).put(ciphertext).array()
                try {
                    require(encoded.size <= MAX_STORE_BYTES) {
                        "Encrypted owner schedule store exceeded its size limit."
                    }
                    FileOutputStream(temporary).use { output ->
                        output.write(encoded)
                        output.fd.sync()
                    }
                    Os.rename(temporary.absolutePath, file.absolutePath)
                } finally {
                    encoded.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            plaintext.fill(0)
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for scheduled commands is missing; refusing to replace it."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(task: OwnerScheduledTask) = JSONObject().apply {
        put("id", task.id)
        put("command", task.command)
        put("runAtEpochMillis", task.runAtEpochMillis)
        put("intervalMillis", task.intervalMillis)
        put("requiresNetwork", task.requiresNetwork)
        put("enabled", task.enabled)
        put("status", task.status.name)
        put("createdAtEpochMillis", task.createdAtEpochMillis)
        put("lastRunAtEpochMillis", task.lastRunAtEpochMillis)
        put("lastResult", task.lastResult)
    }

    private fun decode(json: JSONObject) = OwnerScheduledTask(
        id = json.getString("id"),
        command = json.getString("command"),
        runAtEpochMillis = json.getLong("runAtEpochMillis"),
        intervalMillis = if (json.isNull("intervalMillis")) null else json.getLong("intervalMillis"),
        requiresNetwork = json.optBoolean("requiresNetwork", false),
        enabled = json.optBoolean("enabled", true),
        status = OwnerScheduleStatus.valueOf(json.getString("status")),
        createdAtEpochMillis = json.getLong("createdAtEpochMillis"),
        lastRunAtEpochMillis = if (json.isNull("lastRunAtEpochMillis")) null else json.getLong("lastRunAtEpochMillis"),
        lastResult = json.optString("lastResult").takeIf { it.isNotBlank() }
    )

    private companion object {
        // All scheduler-store instances share the same encrypted-file lock.
        val mutex = Mutex()
        const val FORMAT_VERSION = 1
        const val MIN_ENCRYPTED_BYTES = 30
        const val MAX_STORE_BYTES = 4 * 1024 * 1024
        const val MAX_TASKS = 256
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val AAD = "DEADSHOT_OWNER_SCHEDULES_V1".toByteArray(Charsets.UTF_8)
    }
}
