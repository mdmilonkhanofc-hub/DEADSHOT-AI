package com.deadshot.ai.core.agent

import com.deadshot.ai.core.workflow.WorkflowExecutionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PersonalAgentPerformanceMetrics(
    val agentId: String,
    val requestsReceived: Long = 0,
    val conversationReplies: Long = 0,
    val executionRequests: Long = 0,
    val independentlyVerifiedTasks: Long = 0,
    val completedUnverifiedTasks: Long = 0,
    val blockedOrApprovalTasks: Long = 0,
    val failedRequests: Long = 0,
    val voiceRepliesCompleted: Long = 0,
    val voiceRepliesUnavailable: Long = 0,
    val totalResponseLatencyMillis: Long = 0,
    val lastResponseAtEpochMillis: Long? = null
) {
    val averageResponseLatencyMillis: Long
        get() = if (requestsReceived == 0L) 0L else totalResponseLatencyMillis / requestsReceived
}

/**
 * In-process performance counters. Only independently verified workflow receipts
 * count as verified work. Metrics are observational and never grant permissions.
 * They reset with the process until a separately encrypted metrics-retention layer
 * is implemented and owner-approved.
 */
class PersonalAgentPerformanceTracker {
    private val lock = Any()
    private val mutableMetrics = MutableStateFlow(
        PersonalAgentCatalog.all.associate { it.id to PersonalAgentPerformanceMetrics(agentId = it.id) }
    )
    val metrics: StateFlow<Map<String, PersonalAgentPerformanceMetrics>> = mutableMetrics.asStateFlow()

    fun recordCompleted(
        agentId: String,
        intent: AgentRequestIntent,
        execution: WorkflowExecutionResult?,
        voiceAttempted: Boolean,
        voiceCompleted: Boolean,
        latencyMillis: Long,
        nowEpochMillis: Long = System.currentTimeMillis()
    ) = update(agentId) { current ->
        val safeLatency = latencyMillis.coerceIn(0L, MAX_LATENCY_MILLIS)
        val verified = execution?.independentlyVerified == true
        val workflowStatus = execution?.status?.name
        val completedWithoutVerification =
            workflowStatus?.startsWith("COMPLETED") == true && !verified
        val workflowFailed = workflowStatus == "FAILED"
        val blockedOrApproval = execution == null ||
            workflowStatus == "BLOCKED" || workflowStatus == "PAUSED_FOR_APPROVAL"
        current.copy(
            requestsReceived = current.requestsReceived + 1,
            conversationReplies = current.conversationReplies +
                if (intent == AgentRequestIntent.CONVERSATION) 1 else 0,
            executionRequests = current.executionRequests +
                if (intent == AgentRequestIntent.EXECUTION) 1 else 0,
            independentlyVerifiedTasks = current.independentlyVerifiedTasks +
                if (intent == AgentRequestIntent.EXECUTION && verified) 1 else 0,
            completedUnverifiedTasks = current.completedUnverifiedTasks +
                if (intent == AgentRequestIntent.EXECUTION && completedWithoutVerification) 1 else 0,
            blockedOrApprovalTasks = current.blockedOrApprovalTasks +
                if (intent == AgentRequestIntent.EXECUTION && blockedOrApproval) 1 else 0,
            failedRequests = current.failedRequests + if (intent == AgentRequestIntent.EXECUTION && workflowFailed) 1 else 0,
            voiceRepliesCompleted = current.voiceRepliesCompleted +
                if (voiceAttempted && voiceCompleted) 1 else 0,
            voiceRepliesUnavailable = current.voiceRepliesUnavailable +
                if (voiceAttempted && !voiceCompleted) 1 else 0,
            totalResponseLatencyMillis = saturatingAdd(current.totalResponseLatencyMillis, safeLatency),
            lastResponseAtEpochMillis = nowEpochMillis
        )
    }

    fun recordFailed(
        agentId: String,
        intent: AgentRequestIntent,
        latencyMillis: Long,
        nowEpochMillis: Long = System.currentTimeMillis()
    ) = update(agentId) { current ->
        current.copy(
            requestsReceived = current.requestsReceived + 1,
            executionRequests = current.executionRequests +
                if (intent == AgentRequestIntent.EXECUTION) 1 else 0,
            blockedOrApprovalTasks = current.blockedOrApprovalTasks +
                if (intent == AgentRequestIntent.EXECUTION) 1 else 0,
            failedRequests = current.failedRequests + 1,
            totalResponseLatencyMillis = saturatingAdd(
                current.totalResponseLatencyMillis,
                latencyMillis.coerceIn(0L, MAX_LATENCY_MILLIS)
            ),
            lastResponseAtEpochMillis = nowEpochMillis
        )
    }

    private inline fun update(agentId: String, transform: (PersonalAgentPerformanceMetrics) -> PersonalAgentPerformanceMetrics) {
        require(PersonalAgentCatalog.find(agentId) != null) { "Unknown Personal Agent performance identity." }
        synchronized(lock) {
            val current = mutableMetrics.value[agentId]
                ?: error("Personal Agent performance record is missing.")
            mutableMetrics.value = mutableMetrics.value + (agentId to transform(current))
        }
    }

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    companion object {
        private const val MAX_LATENCY_MILLIS = 24L * 60L * 60L * 1_000L
    }
}
