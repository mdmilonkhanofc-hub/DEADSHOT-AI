package com.deadshot.ai.core.board

import android.content.Context
import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentVerificationReceipt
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
 * Android Keystore AES-GCM persistence for Board Meeting agendas, transcripts,
 * speaker state, decisions, dissent and minutes. Payload files are always encrypted.
 */
class EncryptedBoardMeetingStore(context: Context) : BoardMeetingPersistence {
    private val file = File(context.applicationContext.filesDir, "secure/board-meetings.v1")

    override fun loadAll(): List<BoardMeetingSession> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        require(file.length() in MIN_STORE_BYTES.toLong()..MAX_STORE_BYTES.toLong()) {
            "Encrypted Board Meeting store size is invalid."
        }
        val encoded = file.readBytes()
        try {
            require(encoded.size in MIN_STORE_BYTES..MAX_STORE_BYTES)
            require(encoded.copyOfRange(0, HEADER.size).contentEquals(HEADER)) {
                "Encrypted Board Meeting store header is invalid."
            }
            val buffer = ByteBuffer.wrap(encoded)
            buffer.position(HEADER.size)
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted Board Meeting store is truncated."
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

    override fun saveAll(sessions: List<BoardMeetingSession>) = synchronized(lock) {
        require(sessions.map { it.id }.distinct().size == sessions.size) {
            "Board Meeting IDs must be unique before persistence."
        }
        require(sessions.size <= MAX_SESSIONS) {
            "Board Meeting history reached its configured retention limit. Existing sessions were preserved."
        }
        val plaintext = encode(sessions).toByteArray(StandardCharsets.UTF_8)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
            cipher.updateAAD(HEADER)
            val ciphertext = cipher.doFinal(plaintext)
            try {
                val encrypted = ByteBuffer.allocate(HEADER.size + 1 + cipher.iv.size + ciphertext.size)
                    .put(HEADER)
                    .put(cipher.iv.size.toByte())
                    .put(cipher.iv)
                    .put(ciphertext)
                    .array()
                try {
                    require(encrypted.size <= MAX_STORE_BYTES) {
                        "Encrypted Board Meeting store exceeded its size limit."
                    }
                    val parent = file.parentFile ?: error("Encrypted Board Meeting directory is unavailable.")
                    if (!parent.exists() && !parent.mkdirs()) error("Could not create encrypted Board Meeting directory.")
                    val temporary = File.createTempFile("." + file.name + ".", ".tmp", parent)
                    try {
                        FileOutputStream(temporary).use { output ->
                            output.write(encrypted)
                            output.fd.sync()
                        }
                        Os.rename(temporary.absolutePath, file.absolutePath)
                    } finally {
                        if (temporary.exists()) temporary.delete()
                    }
                } finally {
                    encrypted.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun encode(sessions: List<BoardMeetingSession>): String {
        val array = JSONArray()
        sessions.forEach { session ->
            val agenda = JSONArray().apply {
                session.agenda.forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("objective", item.objective)
                    })
                }
            }
            val turns = JSONArray().apply {
                session.turns.forEach { turn ->
                    put(JSONObject().apply {
                        put("index", turn.index)
                        put("kind", turn.kind.name)
                        put("characterId", turn.characterId)
                        put("speakerId", turn.speakerId)
                        put("roleId", turn.roleId ?: JSONObject.NULL)
                        put("text", turn.text)
                        put("evidenceIds", strings(turn.evidenceIds))
                        put("createdAtEpochMillis", turn.createdAtEpochMillis)
                        put("taskId", turn.taskId ?: JSONObject.NULL)
                        put("executionStatus", turn.executionStatus?.name ?: JSONObject.NULL)
                        put("adapterId", turn.adapterId ?: JSONObject.NULL)
                        put("adapterVersion", turn.adapterVersion ?: JSONObject.NULL)
                        val receipt = turn.verificationReceipt
                        put("verificationReceipt", if (receipt == null) JSONObject.NULL else JSONObject().apply {
                            put("taskId", receipt.taskId)
                            put("roleId", receipt.roleId)
                            put("executionNonce", receipt.executionNonce)
                            put("adapterId", receipt.adapterId)
                            put("adapterVersion", receipt.adapterVersion)
                            put("artifactId", receipt.artifactId)
                            put("artifactSha256", receipt.artifactSha256)
                            put("evidenceReference", receipt.evidenceReference)
                            put("inputSha256", receipt.inputSha256)
                            put("taskSha256", receipt.taskSha256)
                            put("outputSha256", receipt.outputSha256)
                            put("verifiedAtEpochMillis", receipt.verifiedAtEpochMillis)
                        })
                    })
                }
            }
            val states = JSONObject().apply {
                session.memberStates.forEach { (characterId, state) -> put(characterId, state.name) }
            }
            array.put(JSONObject().apply {
                put("id", session.id)
                put("teamId", session.teamId.name)
                put("topic", session.topic)
                put("participantIds", strings(session.participantIds))
                put("agenda", agenda)
                put("activeAgendaItemId", session.activeAgendaItemId ?: JSONObject.NULL)
                put("completedAgendaItemIds", strings(session.completedAgendaItemIds))
                put("turns", turns)
                put("status", session.status.name)
                put("activeSpeakerId", session.activeSpeakerId ?: JSONObject.NULL)
                put("memberStates", states)
                put("decisions", strings(session.decisions))
                put("disagreements", strings(session.disagreements))
                put("unresolvedItems", strings(session.unresolvedItems))
                put("availableEvidenceIds", strings(session.availableEvidenceIds))
                put("verification", session.verification?.let { verification ->
                    JSONObject().apply {
                        put("verifierId", verification.verifierId)
                        put("evidenceIds", strings(verification.evidenceIds))
                        put("evidenceSha256", verification.evidenceSha256)
                        put("minutesSha256", verification.minutesSha256)
                        put("passed", verification.passed)
                        put("summary", verification.summary)
                        put("transcriptSha256", verification.transcriptSha256)
                        put("verifiedAtEpochMillis", verification.verifiedAtEpochMillis)
                    }
                } ?: JSONObject.NULL)
                put("minutes", session.minutes ?: JSONObject.NULL)
                put("createdAtEpochMillis", session.createdAtEpochMillis)
                put("updatedAtEpochMillis", session.updatedAtEpochMillis)
            })
        }
        return JSONObject().put("schemaVersion", SCHEMA_VERSION).put("sessions", array).toString()
    }

    private fun decode(raw: String): List<BoardMeetingSession> {
        val root = JSONObject(raw)
        val schemaVersion = root.getInt("schemaVersion")
        require(schemaVersion in MIN_SUPPORTED_SCHEMA_VERSION..SCHEMA_VERSION) {
            "Encrypted Board Meeting schema is not supported."
        }
        val array = root.getJSONArray("sessions")
        require(array.length() <= MAX_SESSIONS)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val agendaArray = item.getJSONArray("agenda")
            require(agendaArray.length() in 1..BoardMeetingController.MAX_AGENDA_ITEMS)
            val agenda = (0 until agendaArray.length()).map { agendaIndex ->
                val value = agendaArray.getJSONObject(agendaIndex)
                BoardAgendaItem(value.getString("id"), value.getString("title"), value.getString("objective"))
            }
            val turnsArray = item.getJSONArray("turns")
            require(turnsArray.length() <= BoardMeetingController.MAX_TURNS)
            val turns = (0 until turnsArray.length()).map { turnIndex ->
                val value = turnsArray.getJSONObject(turnIndex)
                BoardMeetingTurn(
                    index = value.getLong("index"),
                    kind = BoardTurnKind.valueOf(value.getString("kind")),
                    characterId = value.getString("characterId"),
                    speakerId = value.getString("speakerId"),
                    roleId = value.optString("roleId").takeIf { it.isNotBlank() && it != "null" },
                    text = value.getString("text"),
                    evidenceIds = if (schemaVersion >= 3) readStrings(value.getJSONArray("evidenceIds"), BoardMeetingController.MAX_EVIDENCE_IDS) else emptyList(),
                    createdAtEpochMillis = value.getLong("createdAtEpochMillis"),
                    taskId = value.optString("taskId").takeIf { it.isNotBlank() && it != "null" },
                    executionStatus = value.optString("executionStatus").takeIf { it.isNotBlank() && it != "null" }
                        ?.let(AgentExecutionStatus::valueOf),
                    adapterId = value.optString("adapterId").takeIf { it.isNotBlank() && it != "null" },
                    adapterVersion = value.optString("adapterVersion").takeIf { it.isNotBlank() && it != "null" },
                    verificationReceipt = value.optJSONObject("verificationReceipt")?.let { receipt ->
                        AgentVerificationReceipt(
                            taskId = receipt.getString("taskId"),
                            roleId = receipt.getString("roleId"),
                            executionNonce = receipt.getString("executionNonce"),
                            adapterId = receipt.getString("adapterId"),
                            adapterVersion = receipt.getString("adapterVersion"),
                            artifactId = receipt.getString("artifactId"),
                            artifactSha256 = receipt.getString("artifactSha256"),
                            evidenceReference = receipt.getString("evidenceReference"),
                            inputSha256 = receipt.getString("inputSha256"),
                            taskSha256 = receipt.getString("taskSha256"),
                            outputSha256 = receipt.getString("outputSha256"),
                            verifiedAtEpochMillis = receipt.getLong("verifiedAtEpochMillis")
                        )
                    }
                )
            }
            val stateObject = item.getJSONObject("memberStates")
            val states = buildMap {
                val keys = stateObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, BoardMemberState.valueOf(stateObject.getString(key)))
                }
            }
            val activeSpeaker = item.optString("activeSpeakerId")
                .takeIf { it.isNotBlank() && it != "null" }
            val restoredStatus = BoardMeetingStatus.valueOf(item.getString("status"))
            val legacyAgendaActive = agenda.firstOrNull()?.id.takeIf {
                schemaVersion < 4 && restoredStatus in setOf(
                    BoardMeetingStatus.CREATED, BoardMeetingStatus.ACTIVE, BoardMeetingStatus.PAUSED
                )
            }
            BoardMeetingSession(
                id = item.getString("id"),
                teamId = BoardTeamId.valueOf(item.getString("teamId")),
                topic = item.getString("topic"),
                participantIds = readStrings(item.getJSONArray("participantIds"), BoardRosterResolver.REQUIRED_MEMBER_COUNT),
                agenda = agenda,
                activeAgendaItemId = if (schemaVersion >= 4) {
                    item.optString("activeAgendaItemId").takeIf { it.isNotBlank() && it != "null" }
                } else legacyAgendaActive,
                completedAgendaItemIds = if (schemaVersion >= 4) {
                    readStrings(item.optJSONArray("completedAgendaItemIds") ?: JSONArray(), BoardMeetingController.MAX_AGENDA_ITEMS)
                } else emptyList(),
                turns = turns,
                status = restoredStatus,
                activeSpeakerId = activeSpeaker,
                memberStates = states,
                decisions = readStrings(item.getJSONArray("decisions"), BoardMeetingController.MAX_NOTES),
                disagreements = readStrings(item.getJSONArray("disagreements"), BoardMeetingController.MAX_NOTES),
                unresolvedItems = readStrings(item.getJSONArray("unresolvedItems"), BoardMeetingController.MAX_NOTES),
                availableEvidenceIds = if (schemaVersion >= 3) {
                    readStrings(item.optJSONArray("availableEvidenceIds") ?: JSONArray(), BoardMeetingController.MAX_EVIDENCE_IDS)
                } else emptyList(),
                verification = if (schemaVersion >= 3) {
                    item.optJSONObject("verification")?.let { verification ->
                        BoardMeetingVerification(
                            verifierId = verification.getString("verifierId"),
                            evidenceIds = readStrings(verification.getJSONArray("evidenceIds"), BoardMeetingController.MAX_EVIDENCE_IDS),
                            evidenceSha256 = verification.getString("evidenceSha256"),
                            minutesSha256 = verification.getString("minutesSha256"),
                            passed = verification.getBoolean("passed"),
                            summary = verification.getString("summary"),
                            transcriptSha256 = verification.getString("transcriptSha256"),
                            verifiedAtEpochMillis = verification.getLong("verifiedAtEpochMillis")
                        )
                    }
                } else null,
                minutes = item.optString("minutes").takeIf { it.isNotBlank() && it != "null" },
                createdAtEpochMillis = item.getLong("createdAtEpochMillis"),
                updatedAtEpochMillis = item.getLong("updatedAtEpochMillis")
            )
        }
    }

    private fun strings(values: List<String>) = JSONArray().apply { values.forEach { value -> put(value) } }

    private fun readStrings(array: JSONArray, max: Int): List<String> {
        require(array.length() <= max)
        return (0 until array.length()).map { array.getString(it) }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for existing Board Meeting data is missing. Refusing to replace it."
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
        private const val KEY_ALIAS = "deadshot.board.meetings.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val SCHEMA_VERSION = 4
        private const val MIN_SUPPORTED_SCHEMA_VERSION = 2
        private const val MAX_SESSIONS = 20
        private const val MAX_STORE_BYTES = 16 * 1024 * 1024
        private const val MIN_STORE_BYTES = 6 + 1 + 12 + 16
        private val HEADER = byteArrayOf(0x44, 0x53, 0x42, 0x4D, 0x01)
    }
}
