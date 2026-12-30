package com.deadshot.ai.core.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class PersonalAgentMemoryTurn(
    val id: String,
    val role: String,
    val text: String,
    val createdAtEpochMillis: Long
)

/**
 * Creates an independently encrypted memory partition and Keystore key for each
 * registered Personal Agent. A caller must explicitly request one Agent's partition.
 * Memory content is never indexed in plaintext and is not shared across partitions.
 */
class EncryptedPersonalAgentMemoryStore(context: Context) {
    private val appContext = context.applicationContext
    private val partitions = ConcurrentHashMap<String, EncryptedPersonalAgentMemoryPartition>()

    fun partition(agentId: String): EncryptedPersonalAgentMemoryPartition {
        require(PersonalAgentCatalog.find(agentId) != null) { "Unknown Personal Agent memory partition." }
        return partitions.getOrPut(agentId) {
            EncryptedPersonalAgentMemoryPartition(appContext, agentId)
        }
    }
}

class EncryptedPersonalAgentMemoryPartition internal constructor(
    context: Context,
    private val agentId: String
) {
    private val file = File(
        context.applicationContext.filesDir,
        "secure/agent-memory/" + agentId + ".v1"
    )
    private val mutex = Mutex()
    private val aad = (HEADER_PREFIX + agentId).toByteArray(StandardCharsets.UTF_8)

    suspend fun append(
        role: String,
        text: String,
        nowEpochMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        require(role == "owner" || role == "agent") { "Invalid Agent memory role." }
        val normalized = text.trim()
        require(normalized.isNotBlank() && normalized.length <= MAX_TURN_CHARS) {
            "Agent memory turn is empty or exceeds its size limit."
        }
        mutex.withLock {
            val turns = readAll().toMutableList()
            turns.add(
                PersonalAgentMemoryTurn(
                    id = UUID.randomUUID().toString(),
                    role = role,
                    text = normalized,
                    createdAtEpochMillis = nowEpochMillis
                )
            )
            while (turns.size > MAX_TURNS) turns.removeAt(0)
            persist(turns)
        }
    }

    suspend fun recent(limit: Int = MAX_TURNS): List<PersonalAgentMemoryTurn> =
        withContext(Dispatchers.IO) {
            require(limit in 1..MAX_TURNS) { "Agent memory limit is outside the supported range." }
            mutex.withLock { readAll().takeLast(limit) }
        }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (file.exists()) {
                persist(emptyList())
                require(readAll().isEmpty()) { "Agent memory clear verification failed." }
            }
        }
    }

    private fun readAll(): List<PersonalAgentMemoryTurn> {
        if (!file.exists()) return emptyList()
        val declaredLength = file.length()
        require(declaredLength > HEADER.size + 1 + 12 + 16 && declaredLength <= MAX_FILE_BYTES) {
            "Agent memory file size is invalid."
        }
        val bytes = file.readBytes()
        require(bytes.size.toLong() == declaredLength) {
            "Agent memory file changed while being read."
        }
        require(bytes.copyOfRange(0, HEADER.size).contentEquals(HEADER)) {
            "Agent memory file header is invalid."
        }
        val buffer = ByteBuffer.wrap(bytes)
        buffer.position(HEADER.size)
        val ivLength = buffer.get().toInt() and 0xff
        require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
            "Agent memory file is truncated."
        }
        val iv = ByteArray(ivLength).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(createIfMissing = false), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val plaintext = cipher.doFinal(ciphertext)
        val array = JSONArray(String(plaintext, StandardCharsets.UTF_8))
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val role = item.getString("role")
            require(role == "owner" || role == "agent") { "Agent memory contains an invalid role." }
            PersonalAgentMemoryTurn(
                id = item.getString("id"),
                role = role,
                text = item.getString("text"),
                createdAtEpochMillis = item.getLong("createdAt")
            )
        }
    }

    private fun persist(turns: List<PersonalAgentMemoryTurn>) {
        val array = JSONArray()
        turns.forEach { turn ->
            array.put(
                JSONObject().apply {
                    put("id", turn.id)
                    put("role", turn.role)
                    put("text", turn.text)
                    put("createdAt", turn.createdAtEpochMillis)
                }
            )
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(array.toString().toByteArray(StandardCharsets.UTF_8))
        val encoded = ByteBuffer.allocate(HEADER.size + 1 + cipher.iv.size + ciphertext.size)
            .put(HEADER)
            .put(cipher.iv.size.toByte())
            .put(cipher.iv)
            .put(ciphertext)
            .array()
        require(encoded.size <= MAX_FILE_BYTES) { "Agent memory file exceeded its size limit." }
        val parent = file.parentFile ?: error("Agent memory directory is unavailable.")
        if (!parent.exists() && !parent.mkdirs()) error("Could not create Agent memory directory.")
        val temporary = File(parent, file.name + ".tmp")
        FileOutputStream(temporary).use { output ->
            output.write(encoded)
            output.fd.sync()
        }
        try {
            Os.rename(temporary.absolutePath, file.absolutePath)
        } catch (failure: Exception) {
            temporary.delete()
            throw failure
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for this Agent's existing memory is missing. Refusing to replace it."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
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

    private val keyAlias: String
        get() = "deadshot.agent-memory." + agentId + ".v1"

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val HEADER_PREFIX = "DEADSHOT_AGENT_MEMORY_V1:"
        private val HEADER = byteArrayOf(0x44, 0x53, 0x41, 0x47, 0x01)
        private const val MAX_TURN_CHARS = 4_000
        private const val MAX_TURNS = 32
        private const val MAX_FILE_BYTES = 512 * 1024
    }
}
