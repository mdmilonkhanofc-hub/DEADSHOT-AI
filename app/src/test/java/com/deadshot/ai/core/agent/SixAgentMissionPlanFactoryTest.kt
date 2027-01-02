package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SixAgentMissionPlanFactoryTest {
    @Test
    fun createsOneBoundedReadOnlyTaskForEachCanonicalPersonalAgent() {
        val plan = SixAgentMissionPlanFactory.create(
            objective = "Audit the plugin marketplace and complete missing adapter implementations.",
            missionId = "six-agent-test-01"
        )
        assertEquals("six-agent-test-01", plan.missionId)
        assertEquals(6, plan.steps.size)
        assertEquals(
            setOf("nexa", "muse", "pulse", "forge", "phantom", "atlas"),
            plan.steps.mapNotNull { it.task.agentId }.toSet()
        )
        assertTrue(plan.steps.all { !it.task.scope.allowNetwork })
        assertTrue(plan.steps.all { !it.task.scope.ownerApprovedAction })
        assertTrue(plan.steps.all { !it.task.scope.ownerApprovedDataTransfer })
        assertTrue(plan.steps.all { it.task.scope.dataClass == AgentDataClass.PERSONAL })
        assertTrue(plan.steps.all { it.task.scope.allowedEngineIds.size == 1 })
        assertEquals(3, plan.maxDependencyWaves)
    }

    @Test
    fun atlasIsTheFinalVerifierAndDependsOnTheOtherFiveAgents() {
        val plan = SixAgentMissionPlanFactory.create("Complete source gaps", "six-agent-test-02")
        val atlas = plan.steps.single { it.task.agentId == "atlas" }
        assertEquals(
            setOf("nexa-analysis", "muse-analysis", "pulse-analysis", "forge-analysis", "phantom-analysis"),
            atlas.dependsOnTaskIds
        )
        assertTrue(atlas.task.instruction.contains("Independently reconcile"))
        assertTrue(plan.steps.filterNot { it.task.agentId == "atlas" }.all { it.dependsOnTaskIds.isEmpty() })
    }

    @Test
    fun rejectsBlankOverlongOrInvalidMissionInputs() {
        assertFalse(runCatching { SixAgentMissionPlanFactory.create("  ") }.isSuccess)
        assertFalse(runCatching { SixAgentMissionPlanFactory.create("x".repeat(4_001)) }.isSuccess)
        assertFalse(runCatching { SixAgentMissionPlanFactory.create("Valid objective", "bad id!") }.isSuccess)
    }
}
