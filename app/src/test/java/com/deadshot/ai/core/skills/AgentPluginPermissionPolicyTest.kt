package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.DataSensitivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPluginPermissionPolicyTest {
    private val manifestPermissions = setOf("github.read", "github.private_repositories")

    @Test
    fun agentWithoutPluginPermissionsIsDeniedEvenWhenPluginIsInstalled() {
        val reason = AgentPluginPermissionPolicy.denialReason(
            agentId = "phantom",
            permissionIds = emptySet(),
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.PUBLIC,
            requiredPermissionIds = manifestPermissions
        )
        assertTrue(reason.orEmpty().contains("github.private_repositories"))
    }

    @Test
    fun personalDataRequiresBothExactPermissionsAndSeparateTransferConsent() {
        val withoutTransferConsent = AgentPluginPermissionPolicy.denialReason(
            agentId = "phantom",
            permissionIds = manifestPermissions,
            ownerApprovedDataTransfer = false,
            sensitivity = DataSensitivity.PERSONAL,
            requiredPermissionIds = manifestPermissions
        )
        assertTrue(withoutTransferConsent.orEmpty().contains("task-scoped owner consent"))

        val withConsent = AgentPluginPermissionPolicy.denialReason(
            agentId = "phantom",
            permissionIds = manifestPermissions,
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.PERSONAL,
            requiredPermissionIds = manifestPermissions
        )
        assertNull(withConsent)
    }

    @Test
    fun confidentialDataIsNeverAllowedThroughPluginRegardlessOfGrants() {
        val reason = AgentPluginPermissionPolicy.denialReason(
            agentId = "phantom",
            permissionIds = manifestPermissions,
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.CONFIDENTIAL,
            requiredPermissionIds = manifestPermissions
        )
        assertTrue(reason.orEmpty().contains("Confidential data"))
    }

    @Test
    fun publicAgentReadNeedsManifestPermissionButNotPersonalTransferConsent() {
        val allowed = AgentPluginPermissionPolicy.denialReason(
            agentId = "muse",
            permissionIds = manifestPermissions,
            ownerApprovedDataTransfer = false,
            sensitivity = DataSensitivity.PUBLIC,
            requiredPermissionIds = manifestPermissions
        )
        assertNull(allowed)
    }

    @Test
    fun nonAgentCallsDoNotClaimAgentScopedGrants() {
        assertNull(
            AgentPluginPermissionPolicy.denialReason(
                agentId = null,
                permissionIds = emptySet(),
                ownerApprovedDataTransfer = false,
                sensitivity = DataSensitivity.PUBLIC,
                requiredPermissionIds = manifestPermissions
            )
        )
    }

    @Test
    fun malformedAgentIdentityOrUnboundedGrantIsRejected() {
        val badIdentity = AgentPluginPermissionPolicy.denialReason(
            agentId = "PHANTOM",
            permissionIds = manifestPermissions,
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.PUBLIC,
            requiredPermissionIds = manifestPermissions
        )
        assertTrue(badIdentity.orEmpty().contains("identity"))

        val tooMany = (1..33).map { "scope.permission$it" }.toSet()
        val badScope = AgentPluginPermissionPolicy.denialReason(
            agentId = "phantom",
            permissionIds = tooMany,
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.PUBLIC,
            requiredPermissionIds = manifestPermissions
        )
        assertTrue(badScope.orEmpty().contains("malformed"))
    }

    @Test
    fun aGrantForAnotherPluginCannotReplaceTheExactManifestScopes() {
        val reason = AgentPluginPermissionPolicy.denialReason(
            agentId = "forge",
            permissionIds = setOf("github.read", "drive.readonly"),
            ownerApprovedDataTransfer = true,
            sensitivity = DataSensitivity.PUBLIC,
            requiredPermissionIds = manifestPermissions
        )
        assertEquals(true, reason.orEmpty().contains("github.private_repositories"))
    }
}
