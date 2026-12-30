package com.deadshot.ai.core.character

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore AES-GCM storage for Debate transcripts and recovery state.
 * Session payloads are never written as plaintext and writes are atomic.
 */
class EncryptedDebateSessionStore(
    context: Context
) : DebateSessionPersistence {
    private val file = File(context.applicationContext.filesDir, "secure/debate-sessions.v1")

    override fun loadAll(): List<DebateSession> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        require(file.length() in (HEADER.size + 1 + 12 + 16).toLong()..MAX_STORE_BYTES.toLong()) {
            "Encrypted Debate session store size is invalid."
        }
        val encoded = file.readBytes()
        try {
            require(encoded.size in (HEADER.size + 1 + 12 + 16)..MAX_STORE_BYTES) {
                "Encrypted Debate session store size is invalid."
            }
            require(encoded.copyOfRange(0, HEADER.size).contentEquals(HEADER)) {
                "Encrypted Debate session store header is invalid."
            }
            val buffer = ByteBuffer.wrap(encoded)
            buffer.position(HEADER.size)
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted Debate session store is truncated."
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(createIfMissing = false), GCMParameterSpec(128, iv))
                cipher.updateAAD(HEADER)
                val plaintext = cipher.doFinal(ciphertext)
                try {
                    decode(String(plaintext, StandardCharsets.UTF_8))
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                iv.fill(0)
                ciphertext.fill(0)
            }
        } finally {
            encoded.fill(0)
        }
    }

    override fun saveAll(sessions: List<DebateSession>) = synchronized(lock) {
        require(sessions.map { it.id }.distinct().size == sessions.size) {
            "Debate session IDs must be unique before persistence."
        }
        require(sessions.size <= MAX_SESSIONS) {
            "Debate history reached its configured retention limit. Existing sessions were preserved."
        }
        val plaintext = encode(sessions).toByteArray(StandardCharsets.UTF_8)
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
                    require(encoded.size <= MAX_STORE_BYTES) {
                        "Encrypted Debate session store exceeded its size limit."
                    }
                    val parent = file.parentFile ?: error("Encrypted Debate session directory is unavailable.")
                    if (!parent.exists() && !parent.mkdirs()) {
                        error("Could not create encrypted Debate session directory.")
                    }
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

    private fun encode(sessions: List<DebateSession>): String {
        val array = JSONArray()
        sessions.forEach { session ->
            val turns = JSONArray()
            session.turns.forEach { turn ->
                turns.put(JSONObject().apply {
                    put("index", turn.index)
                    put("round", turn.round)
                    put("characterId", turn.characterId)
                    put("speakerId", turn.speakerId)
                    put("statement", turn.statement)
                    put("evidenceIds", strings(turn.evidenceIds))
                })
            }
            array.put(JSONObject().apply {
                put("id", session.id)
                put("topic", session.topic)
                put("participantIds", strings(session.participantIds))
                put("turns", turns)
                put("state", session.state.name)
                put("verifierId", session.verifierId ?: JSONObject.NULL)
                put("verifierEvidenceIds", strings(session.verifierEvidenceIds))
                put("verifierSummary", session.verifierSummary ?: JSONObject.NULL)
                put("availableEvidenceIds", strings(session.availableEvidenceIds))
                put("createdAtEpochMillis", session.createdAtEpochMillis)
                put("updatedAtEpochMillis", session.updatedAtEpochMillis)
            })
        }
        return JSONObject().put("schemaVersion", SCHEMA_VERSION).put("sessions", array).toString()
    }

    private fun decode(raw: String): List<DebateSession> {
        val root = JSONObject(raw)
        require(root.getInt("schemaVersion") == SCHEMA_VERSION) {
            "Encrypted Debate session schema is not supported."
        }
        val array = root.getJSONArray("sessions")
        require(array.length() <= MAX_SESSIONS) { "Debate session count exceeds the storage limit." }
        return (0 until array.length()).map { sessionIndex ->
            val item = array.getJSONObject(sessionIndex)
            val turnsArray = item.getJSONArray("turns")
            val turns = (0 until turnsArray.length()).map { turnIndex ->
                val turn = turnsArray.getJSONObject(turnIndex)
                DebateTurn(
                    index = turn.getLong("index"),
                    round = turn.getLong("round"),
                    characterId = turn.getString("characterId"),
                    speakerId = turn.getString("speakerId"),
                    statement = turn.getString("statement"),
                    evidenceIds = readStrings(turn.getJSONArray("evidenceIds"), MAX_EVIDENCE_IDS)
                )
            }
            DebateSession(
                id = item.getString("id"),
                topic = item.getString("topic"),
                participantIds = readStrings(item.getJSONArray("participantIds"), DebateSessionController.MAX_PARTICIPANTS),
                turns = turns,
                state = DebateState.valueOf(item.getString("state")),
                verifierId = item.optString("verifierId").takeIf { it.isNotBlank() && it != "null" },
                verifierEvidenceIds = readStrings(item.getJSONArray("verifierEvidenceIds"), MAX_EVIDENCE_IDS),
                verifierSummary = item.optString("verifierSummary").takeIf { it.isNotBlank() && it != "null" },
                availableEvidenceIds = readStrings(item.getJSONArray("availableEvidenceIds"), MAX_EVIDENCE_IDS),
                createdAtEpochMillis = item.getLong("createdAtEpochMillis"),
                updatedAtEpochMillis = item.getLong("updatedAtEpochMillis")
            )
        }
    }

    private fun strings(values: List<String>): JSONArray = JSONArray().apply {
        values.forEach { value -> put(value) }
    }

    private fun readStrings(array: JSONArray, maxItems: Int): List<String> {
        require(array.length() <= maxItems) { "A saved Debate collection exceeds its size limit." }
        return (0 until array.length()).map { array.getString(it) }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for existing Debate sessions is missing. Refusing to replace it."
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

    companion object {
        // Synchronize read/modify/write across every store instance in this process.
        private val lock = Any()
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "deadshot.debate.sessions.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val SCHEMA_VERSION = 1
        private const val MAX_SESSIONS = 25
        private const val MAX_EVIDENCE_IDS = 8
        private const val MAX_STORE_BYTES = 12 * 1024 * 1024
        private val HEADER = byteArrayOf(0x44, 0x53, 0x44, 0x42, 0x54, 0x01)
    }
}
