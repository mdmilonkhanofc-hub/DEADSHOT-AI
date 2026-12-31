package com.deadshot.ai.core.memory

import android.content.Context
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
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

data class MemoryEntry(
    val id: String,
    val text: String,
    val createdAtEpochMs: Long,
    val category: String,
    val source: String = "owner"
)

data class MemoryStoreStatus(val entries: Int, val encrypted: Boolean, val lastUpdatedAt: Long)

/** Owner-controlled encrypted memory. No plaintext index, cloud sync or automatic writes. */
class EncryptedMemoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "secure/personal-memory.v1")

    suspend fun save(
        text: String,
        category: String = "general",
        nowEpochMs: Long = System.currentTimeMillis()
    ): MemoryEntry = withContext(Dispatchers.IO) {
        val normalized = text.trim()
        require(normalized.isNotBlank() && normalized.length <= MAX_ENTRY_CHARS) {
            "Memory text is empty or exceeds the allowed size."
        }
        val normalizedCategory = category.trim().ifBlank { "general" }.take(80)
        mutex.withLock {
            val entries = readAll().toMutableList()
            val entry = MemoryEntry(
                UUID.randomUUID().toString(),
                normalized,
                nowEpochMs,
                normalizedCategory,
                "owner"
            )
            entries.add(entry)
            while (entries.size > MAX_ENTRIES) entries.removeAt(0)
            persist(entries)
            entry
        }
    }

    suspend fun list(): List<MemoryEntry> = withContext(Dispatchers.IO) {
        mutex.withLock { readAll().sortedByDescending { it.createdAtEpochMs } }
    }

    suspend fun find(id: String): MemoryEntry? = withContext(Dispatchers.IO) {
        mutex.withLock { readAll().firstOrNull { it.id == id } }
    }

    suspend fun searchRelevant(
        query: String,
        limit: Int = 5,
        maxCharacters: Int = 4_000
    ): List<MemoryEntry> = withContext(Dispatchers.IO) {
        if (limit <= 0 || query.isBlank() || maxCharacters <= 0) return@withContext emptyList()
        mutex.withLock {
            val terms = tokenize(query)
            if (terms.isEmpty()) return@withLock emptyList()
            val ranked = readAll().mapNotNull { entry ->
                val textTerms = tokenize(entry.text + " " + entry.category)
                val exact = terms.count { it in textTerms }
                val partial = terms.count { term -> textTerms.any { it.startsWith(term) || term.startsWith(it) } }
                val score = exact * 3 + partial
                if (score <= 0) null else entry to score
            }.sortedWith(
                compareByDescending<Pair<MemoryEntry, Int>> { it.second }
                    .thenByDescending { it.first.createdAtEpochMs }
            ).take(limit)
            val selected = mutableListOf<MemoryEntry>()
            var consumed = 0
            for ((entry, _) in ranked) {
                val remaining = maxCharacters - consumed
                if (remaining <= 0) break
                val clipped = if (entry.text.length > remaining) entry.copy(text = entry.text.take(remaining)) else entry
                selected += clipped
                consumed += clipped.text.length
            }
            selected
        }
    }

    suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val entries = readAll().toMutableList()
            val removed = entries.removeAll { it.id == id }
            if (removed) persist(entries)
            removed
        }
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (file.exists()) {
                persist(emptyList())
                require(!file.exists() || readAll().isEmpty()) { "Encrypted memory deletion verification failed." }
            }
        }
    }

    suspend fun status(): MemoryStoreStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            val entries = readAll()
            MemoryStoreStatus(
                entries = entries.size,
                encrypted = true,
                lastUpdatedAt = entries.maxOfOrNull { it.createdAtEpochMs } ?: 0L
            )
        }
    }

    private fun readAll(): List<MemoryEntry> {
        if (!file.exists()) return emptyList()
        require(file.length() in (HEADER.size + 1 + 12 + 16 + 1).toLong()..MAX_STORE_BYTES.toLong()) {
            "Encrypted memory file size is invalid."
        }
        val bytes = file.readBytes()
        return try {
            require(bytes.size > HEADER.size + 1 + 12 + 16 && bytes.size <= MAX_STORE_BYTES) {
                "Encrypted memory file size is invalid."
            }
            require(bytes.copyOfRange(0, HEADER.size).contentEquals(HEADER)) {
                "Encrypted memory file header is invalid."
            }
            val buffer = ByteBuffer.wrap(bytes)
            buffer.position(HEADER.size)
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted memory file is truncated."
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(createIfMissing = false), GCMParameterSpec(128, iv))
                cipher.updateAAD(HEADER)
                val plaintext = cipher.doFinal(ciphertext)
                try {
                    val array = JSONArray(String(plaintext, StandardCharsets.UTF_8))
                    require(array.length() <= MAX_ENTRIES) {
                        "Encrypted memory contains too many entries."
                    }
                    val entries = (0 until array.length()).map { index ->
                        val item = array.getJSONObject(index)
                        MemoryEntry(
                            id = item.getString("id"),
                            text = item.getString("text"),
                            createdAtEpochMs = item.getLong("createdAt"),
                            category = item.optString("category", "general"),
                            source = item.optString("source", "owner")
                        ).also { entry ->
                            require(entry.id.isNotBlank() && entry.text.isNotBlank() &&
                                entry.text.length <= MAX_ENTRY_CHARS && entry.category.length <= 80 &&
                                entry.source.length <= 40
                            ) { "Encrypted memory contains an invalid entry." }
                        }
                    }
                    require(entries.map { it.id }.distinct().size == entries.size) {
                        "Encrypted memory contains duplicate entry IDs."
                    }
                    entries
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                iv.fill(0)
                ciphertext.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun persist(entries: List<MemoryEntry>) {
        require(entries.size <= MAX_ENTRIES) { "Encrypted memory entry count exceeds the configured limit." }
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().apply {
                put("id", entry.id)
                put("text", entry.text)
                put("createdAt", entry.createdAtEpochMs)
                put("category", entry.category)
                put("source", entry.source)
            })
        }
        val plaintext = array.toString().toByteArray(StandardCharsets.UTF_8)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
            cipher.updateAAD(HEADER)
            val ciphertext = cipher.doFinal(plaintext)
            try {
                val encoded = ByteBuffer.allocate(HEADER.size + 1 + cipher.iv.size + ciphertext.size)
                    .put(HEADER)
                    .put(cipher.iv.size.toByte())
                    .put(cipher.iv)
                    .put(ciphertext)
                    .array()
                try {
                    require(encoded.size <= MAX_STORE_BYTES) { "Encrypted memory store exceeded its size limit." }
                    val parent = file.parentFile ?: error("Encrypted memory directory is unavailable.")
                    if (!parent.exists() && !parent.mkdirs()) error("Could not create encrypted memory directory.")
                    val temporary = File.createTempFile("." + file.name + ".", ".tmp", parent)
                    try {
                        FileOutputStream(temporary).use { output ->
                            output.write(encoded)
                            output.fd.sync()
                        }
                        Os.rename(temporary.absolutePath, file.absolutePath)
                    } finally {
                        if (temporary.exists()) temporary.delete()
                    }
                } finally {
                    encoded.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for existing encrypted memory is missing. Refusing to replace it."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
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

    private fun tokenize(value: String): Set<String> =
        Regex("[\\p{L}\\p{N}]+").findAll(value.lowercase(Locale.ROOT))
            .map { it.value }.filter { it.length >= 2 }.toSet()

    companion object {
        // All instances in this app process share one lock for the same encrypted file.
        private val mutex = Mutex()
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "deadshot.personal-memory.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val MAX_ENTRY_CHARS = 6_000
        private const val MAX_ENTRIES = 200
        private const val MAX_STORE_BYTES = 8 * 1024 * 1024
        private val HEADER = byteArrayOf(0x44, 0x53, 0x4d, 0x45, 0x4d, 0x01)
    }
}
