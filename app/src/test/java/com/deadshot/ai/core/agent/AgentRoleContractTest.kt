package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRoleContractTest {
    @Test fun roleCatalogIsUniqueAndBounded() {
        val core = AgentRoleCatalog.core
        assertEquals(22, core.size)
        assertEquals(core.size, core.map { it.id }.distinct().size)
        assertTrue(AgentRoleCatalog.all.containsAll(core))
        assertTrue(AgentRoleCatalog.all.all { it.requiredEngines.isNotEmpty() })
    }

    @Test fun everyRoleHasExplicitEvidenceRequirements() {
        assertTrue(AgentRoleCatalog.all.all { it.evidenceRequirements.isNotEmpty() })
    }
}
