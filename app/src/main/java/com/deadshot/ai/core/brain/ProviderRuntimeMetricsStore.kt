package com.deadshot.ai.core.brain

import android.content.Context
import com.deadshot.ai.core.providers.ProviderFailureType
import org.json.JSONObject

/** Stores aggregate provider health only; no prompts, responses, credentials or payloads. */
class ProviderRuntimeMetricsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "deadshot_provider_runtime_metrics_v1",
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun load(): List<ProviderHealthSnapshot> {
        val root = runCatching {
            JSONObject(preferences.getString(SNAPSHOTS_KEY, "{}").orEmpty())
        }.getOrDefault(JSONObject())
        return buildList {
            val keys = root.keys()
            while (keys.hasNext()) {
                val providerId = keys.next()
                val item = root.optJSONObject(providerId) ?: continue
                add(item.toSnapshot(providerId) ?: continue)
            }
        }
    }

    @Synchronized
    fun save(providerId: String, snapshot: ProviderHealthSnapshot?) {
        require(providerId.matches(Regex("[A-Za-z0-9._-]{1,100}"))) {
            "Provider metrics ID is invalid."
        }
        val root = runCatching {
            JSONObject(preferences.getString(SNAPSHOTS_KEY, "{}").orEmpty())
        }.getOrDefault(JSONObject())
        if (snapshot == null) {
            root.remove(providerId)
        } else {
            require(snapshot.providerId == providerId) { "Provider metrics identity mismatch." }
            root.put(
                providerId,
                JSONObject()
                    .put("successCount", snapshot.successCount.coerceAtLeast(0L))
                    .put("failureCount", snapshot.failureCount.coerceAtLeast(0L))
                    .put("ewmaLatencyMillis", snapshot.ewmaLatencyMillis ?: JSONObject.NULL)
                    .put("lastSuccessEpochMillis", snapshot.lastSuccessEpochMillis ?: JSONObject.NULL)
                    .put("lastFailureEpochMillis", snapshot.lastFailureEpochMillis ?: JSONObject.NULL)
                    .put("cooldownUntilEpochMillis", snapshot.cooldownUntilEpochMillis.coerceAtLeast(0L))
                    .put("hardBlocked", snapshot.hardBlocked)
                    .put("lastFailureType", snapshot.lastFailureType?.name ?: JSONObject.NULL)
                    .put(
                        "lastFailureReason",
                        snapshot.lastFailureType?.let { "Provider failure: ${it.name}" } ?: JSONObject.NULL
                    )
                    .put("totalInputTokens", snapshot.totalInputTokens ?: JSONObject.NULL)
                    .put("totalOutputTokens", snapshot.totalOutputTokens ?: JSONObject.NULL)
            )
        }
        preferences.edit().putString(SNAPSHOTS_KEY, root.toString()).apply()
    }

    private fun JSONObject.toSnapshot(providerId: String): ProviderHealthSnapshot? = runCatching {
        val failureType = if (isNull("lastFailureType")) null else {
            optString("lastFailureType").takeIf { it.isNotBlank() }
                ?.let { ProviderFailureType.valueOf(it) }
        }
        ProviderHealthSnapshot(
            providerId = providerId,
            successCount = optLong("successCount").coerceAtLeast(0L),
            failureCount = optLong("failureCount").coerceAtLeast(0L),
            ewmaLatencyMillis = optNullableLong("ewmaLatencyMillis"),
            lastSuccessEpochMillis = optNullableLong("lastSuccessEpochMillis"),
            lastFailureEpochMillis = optNullableLong("lastFailureEpochMillis"),
            cooldownUntilEpochMillis = optLong("cooldownUntilEpochMillis").coerceAtLeast(0L),
            hardBlocked = optBoolean("hardBlocked", false),
            lastFailureType = failureType,
            lastFailureReason = if (isNull("lastFailureReason")) null else {
                optString("lastFailureReason").takeIf { it.isNotBlank() }?.take(300)
            },
            totalInputTokens = optNullableLong("totalInputTokens"),
            totalOutputTokens = optNullableLong("totalOutputTokens")
        )
    }.getOrNull()

    private fun JSONObject.optNullableLong(name: String): Long? =
        if (!has(name) || isNull(name)) null else optLong(name).takeIf { it >= 0L }

    companion object {
        private const val SNAPSHOTS_KEY = "provider_snapshots"
    }
}
