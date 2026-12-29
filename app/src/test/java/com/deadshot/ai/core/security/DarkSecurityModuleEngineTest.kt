package com.deadshot.ai.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class DarkSecurityModuleEngineTest {
    @Test fun registersNineteenOfflineDefensiveModules() {
        assertEquals(19, DarkSecurityModuleEngine.supportedModuleIds().size)
    }

    @Test fun rejectsUnknownModuleIdentifiers() {
        assertThrows(IllegalArgumentException::class.java) {
            DarkSecurityModuleEngine.analyze("arbitrary-shell", "owner supplied text")
        }
    }

    @Test fun moduleAnalysisRetainsExactLineEvidenceAndLimitations() {
        val moduleId = DarkSecurityModuleEngine.supportedModuleIds().first()
        val result = DarkSecurityModuleEngine.analyze(
            moduleId,
            "android:debuggable = \"true\"\nusesCleartextTraffic = \"true\""
        )
        assertTrue(result.inspectedLines <= 2_000)
        assertTrue(result.findings.all { it.evidence.contains("line ") })
        assertTrue(result.limitations.contains("does not exploit"))
    }

    @Test fun noMatchingRuleIsNotSecurityCertification() {
        val result = DarkSecurityModuleEngine.analyze(
            DarkSecurityModuleEngine.supportedModuleIds().first(),
            "Plain owner-supplied notes with no known configuration markers."
        )
        assertEquals("NO_MATCHING_RULES", result.status)
        assertTrue(result.limitations.contains("not proof of security"))
    }

    @Test fun batchRunsOnlyTheNineteenRegisteredModules() {
        val results = DarkSecurityModuleEngine.analyzeAll("Supplied source text.")
        assertEquals(19, results.size)
        assertTrue(DarkSecurityModuleEngine.renderBatch(results).contains("MODULES_RUN: 19"))
    }
}
