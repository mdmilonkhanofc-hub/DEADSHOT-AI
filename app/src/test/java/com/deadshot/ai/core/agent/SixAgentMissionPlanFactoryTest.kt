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
        assertTrue(plan.steps.all { it.task.scope.permissionIds.isEmpty() })
        assertTrue(plan.steps.all { it.task.scope.dataClass == AgentDataClass.PERSONAL })
        assertTrue(plan.steps.all { it.task.scope.allowedEngineIds.size == 1 })
        assertEquals(3, plan.maxDependencyWaves)
    }

    @Test
    fun onlyExplicitlyGrantedAgentsReceivePermissionIdsAndTransferConsent() {
        val grants = mapOf(
            "phantom" to setOf("github.read", "github.private_repositories"),
            "muse" to setOf("mcp.execute")
        )
        val plan = SixAgentMissionPlanFactory.create(
            objective = "Review a connected private source.",
            missionId = "six-agent-grants-01",
            agentPermissionGrants = grants,
            ownerApprovedDataTransferAgentIds = setOf("phantom")
        )

        val phantom = plan.steps.single { it.task.agentId == "phantom" }.task
        val muse = plan.steps.single { it.task.agentId == "muse" }.task
        val forge = plan.steps.single { it.task.agentId == "forge" }.task
        assertEquals(grants.getValue("phantom"), phantom.scope.permissionIds)
        assertTrue(phantom.scope.ownerApprovedDataTransfer)
        assertEquals(setOf("mcp.execute"), muse.scope.permissionIds)
        assertFalse(muse.scope.ownerApprovedDataTransfer)
        assertTrue(forge.scope.permissionIds.isEmpty())
        assertFalse(forge.scope.ownerApprovedDataTransfer)
    }

    @Test
    fun rejectsPermissionGrantsForUnknownAgentsOrMalformedPermissionIds() {
        assertFalse(
            runCatching {
                SixAgentMissionPlanFactory.create(
                    objective = "Invalid grant",
                    missionId = "six-agent-grants-02",
                    agentPermissionGrants = mapOf("unknown-agent" to setOf("mcp.execute"))
                )
            }.isSuccess
        )
        assertFalse(
            runCatching {
                SixAgentMissionPlanFactory.create(
                    objective = "Malformed grant",
                    missionId = "six-agent-grants-03",
                    agentPermissionGrants = mapOf("phantom" to setOf("MCP.EXECUTE"))
                )
            }.isSuccess
        )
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
