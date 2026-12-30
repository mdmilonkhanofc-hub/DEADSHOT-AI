package com.deadshot.ai.core.skills

import com.deadshot.ai.core.capability.CapabilityDescriptor
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillMotionAutoProvisionerTest {
    @Test fun provisionsProfilesForRegisteredCapabilitiesWithoutChangingPolicy() {
        val original = CapabilityDescriptor(
            id = "browser.open",
            title = "Open approved browser page",
            offlineBehavior = OfflineBehavior.NETWORK_REQUIRED,
            riskLevel = RiskLevel.HIGH,
            requiresOwnerApproval = true,
            version = "2.1.0"
        )
        val registry = CapabilityRegistry(listOf(original))
        val catalog = MotionProfileCatalog()
        val provisioner = SkillMotionAutoProvisioner(SkillMotionCompiler(), catalog, registry)

        val provisioned = provisioner.provisionUnboundCapabilities()

        assertEquals(1, provisioned.size)
        assertEquals("browser.open@2.1.0", provisioned.single().id)
        assertEquals(MotionProfileClass.BROWSER, provisioned.single().profileClass)
        assertNotNull(catalog.get("browser.open@2.1.0"))
        val bound = requireNotNull(registry.find("browser.open"))
        assertEquals("browser.open@2.1.0", bound.motionProfileId)
        assertEquals(original.riskLevel, bound.riskLevel)
        assertEquals(original.requiresOwnerApproval, bound.requiresOwnerApproval)
        assertEquals(original.offlineBehavior, bound.offlineBehavior)
        assertEquals(original.version, bound.version)
    }

    @Test fun provisioningIsIdempotentAndDoesNotReplaceAnExistingProfile() {
        val registry = CapabilityRegistry(listOf(
            CapabilityDescriptor(
                id = "notes.create",
                title = "Create note",
                offlineBehavior = OfflineBehavior.FULL_LOCAL,
                riskLevel = RiskLevel.LOW,
                requiresOwnerApproval = false,
                version = "1.0.0"
            )
        ))
        val catalog = MotionProfileCatalog()
        val provisioner = SkillMotionAutoProvisioner(SkillMotionCompiler(), catalog, registry)

        assertEquals(1, provisioner.provisionUnboundCapabilities().size)
        assertTrue(provisioner.provisionUnboundCapabilities().isEmpty())
        assertEquals("notes.create@1.0.0", registry.find("notes.create")?.motionProfileId)
    }

    @Test fun failsClosedWhenCapabilityReferencesMissingProfile() {
        val registry = CapabilityRegistry(listOf(
            CapabilityDescriptor(
                id = "file.export",
                title = "Export file",
                offlineBehavior = OfflineBehavior.FULL_LOCAL,
                riskLevel = RiskLevel.MEDIUM,
                requiresOwnerApproval = true,
                motionProfileId = "file.export@1.0.0"
            )
        ))
        val provisioner = SkillMotionAutoProvisioner(
            SkillMotionCompiler(), MotionProfileCatalog(), registry
        )

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            provisioner.provisionUnboundCapabilities()
        }
    }
}
