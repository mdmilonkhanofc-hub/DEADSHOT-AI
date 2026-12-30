package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import com.deadshot.ai.core.workflow.WorkflowExecutionResult
import com.deadshot.ai.core.workflow.WorkflowStatus

class PersonalAgentPerformanceTrackerTest {
    @Test fun countsOnlyWorkflowVerifiedReceiptsAsVerifiedTasks() {
        val tracker = PersonalAgentPerformanceTracker()
        tracker.recordCompleted(
            agentId = "nexa",
            intent = AgentRequestIntent.CONVERSATION,
            execution = null,
            voiceAttempted = true,
            voiceCompleted = true,
            latencyMillis = 100,
            nowEpochMillis = 1_000
        )
        tracker.recordCompleted(
            agentId = "nexa",
            intent = AgentRequestIntent.EXECUTION,
            execution = null,
            voiceAttempted = true,
            voiceCompleted = false,
            latencyMillis = 200,
            nowEpochMillis = 2_000
        )

        val metrics = tracker.metrics.value.getValue("nexa")
        assertEquals(2L, metrics.requestsReceived)
        assertEquals(1L, metrics.conversationReplies)
        assertEquals(1L, metrics.executionRequests)
        assertEquals(0L, metrics.independentlyVerifiedTasks)
        assertEquals(1L, metrics.blockedOrApprovalTasks)
        assertEquals(1L, metrics.voiceRepliesCompleted)
        assertEquals(1L, metrics.voiceRepliesUnavailable)
        assertEquals(150L, metrics.averageResponseLatencyMillis)
        assertEquals(2_000L, metrics.lastResponseAtEpochMillis)
    }

    @Test fun failuresAreCountedWithoutGrantingCapabilities() {
        val tracker = PersonalAgentPerformanceTracker()
        tracker.recordFailed(
            agentId = "phantom",
            intent = AgentRequestIntent.EXECUTION,
            latencyMillis = 450,
            nowEpochMillis = 3_000
        )
        val metrics = tracker.metrics.value.getValue("phantom")
        assertEquals(1L, metrics.requestsReceived)
        assertEquals(1L, metrics.executionRequests)
        assertEquals(1L, metrics.failedRequests)
        assertEquals(1L, metrics.blockedOrApprovalTasks)
        assertEquals(0L, metrics.independentlyVerifiedTasks)
    }

    @Test fun failedWorkflowIsNotMisreportedAsAnApprovalBlock() {
        val tracker = PersonalAgentPerformanceTracker()
        tracker.recordCompleted(
            agentId = "forge",
            intent = AgentRequestIntent.EXECUTION,
            execution = WorkflowExecutionResult(
                workflowId = "workflow-1",
                title = "Build",
                status = WorkflowStatus.FAILED,
                steps = emptyList()
            ),
            voiceAttempted = false,
            voiceCompleted = false,
            latencyMillis = 900
        )
        val metrics = tracker.metrics.value.getValue("forge")
        assertEquals(1L, metrics.failedRequests)
        assertEquals(0L, metrics.blockedOrApprovalTasks)
        assertEquals(0L, metrics.independentlyVerifiedTasks)
    }

    @Test fun unknownAgentCannotAcquirePerformanceIdentity() {
        val tracker = PersonalAgentPerformanceTracker()
        assertThrows(IllegalArgumentException::class.java) {
            tracker.recordFailed("unknown", AgentRequestIntent.CONVERSATION, 1)
        }
    }
}
