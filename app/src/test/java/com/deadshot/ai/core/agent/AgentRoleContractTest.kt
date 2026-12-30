package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRoleContractTest {
    @Test fun roleCatalogIsUniqueAndBounded() {
        assertEquals(22, AgentRoleCatalog.core.size)
        assertEquals(22, AgentRoleCatalog.core.map { it.id }.distinct().size)
        assertTrue(AgentRoleCatalog.all.all { it.requiredEngines.isNotEmpty() })
    }

    @Test fun everyRoleHasExplicitEvidenceRequirements() {
        assertTrue(AgentRoleCatalog.all.all { it.evidenceRequirements.isNotEmpty() })
    }
}
