package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.workflow.EncryptedWorkflowApprovalStore
import com.deadshot.ai.core.workflow.WorkflowPlan
import com.deadshot.ai.core.workflow.WorkflowStepSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkflowApprovalStoreInstrumentedTest {
    @Test
    fun encryptedApprovalSurvivesReloadAndConsumedApprovalBecomesReviewOnly() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedWorkflowApprovalStore(context)
        store.clear()
        val now = System.currentTimeMillis()
        val plan = WorkflowPlan(
            id = "workflow-keystore-01",
            title = "Keystore approval persistence",
            steps = listOf(
                WorkflowStepSpec(
                    id = "remote-write",
                    skillId = "test.remote",
                    instruction = "Apply the owner-approved remote update."
                )
            )
        )
        val requestId = "a".repeat(64)
        store.save(
            plan = plan,
            completedSteps = emptyList(),
            sensitivity = DataSensitivity.PERSONAL,
            approvedStepId = "remote-write",
            ownerCommand = "Apply the remote update exactly once.",
            requestId = requestId,
            createdAtEpochMillis = now,
            expiresAtEpochMillis = now + 5L * 60L * 1_000L
        )

        // A new store instance models process recreation while reusing only
        // the Android Keystore key and the encrypted durable file.
        val restartedStore = EncryptedWorkflowApprovalStore(context)
        val pending = requireNotNull(restartedStore.load(setOf("test.remote")))
        assertEquals(plan.id, pending.checkpoint.plan.id)
        assertEquals("remote-write", pending.approvedStepId)
        assertFalse(pending.executionInProgress)

        restartedStore.markExecutionStarted(requestId)
        val afterSecondRestart = EncryptedWorkflowApprovalStore(context)
        val consumed = requireNotNull(afterSecondRestart.load(setOf("test.remote")))
        assertTrue(consumed.executionInProgress)
        assertEquals(requestId, consumed.requestId)

        var duplicateStartRejected = false
        try {
            store.markExecutionStarted(requestId)
        } catch (_: IllegalArgumentException) {
            duplicateStartRejected = true
        }
        assertTrue("A consumed approval must not be replayable.", duplicateStartRejected)

        afterSecondRestart.clear()
        assertNull(EncryptedWorkflowApprovalStore(context).load(setOf("test.remote")))
    }
}
