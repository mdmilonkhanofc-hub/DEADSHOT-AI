package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import android.content.ContextWrapper
import java.io.File
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.mcp.McpCredentialId
import com.deadshot.ai.core.mcp.McpServerConfiguration
import com.deadshot.ai.core.mcp.McpServerConfigurationPersistence
import com.deadshot.ai.core.mcp.EncryptedMcpServerConfigurationStore
import com.deadshot.ai.core.mcp.McpServerManager
import com.deadshot.ai.core.mcp.McpServerRegistry
import com.deadshot.ai.core.mcp.McpSecretProvider
import com.deadshot.ai.core.mcp.McpAuditSink
import com.deadshot.ai.core.mcp.McpAuditOutcome
import com.deadshot.ai.core.mcp.MCP_OAUTH_STATE_PREFIX
import com.deadshot.ai.core.mcp.McpCredentialRevoker
import com.deadshot.ai.core.mcp.EncryptedMcpAuditStore
import com.deadshot.ai.core.mcp.McpToolGateway
import com.deadshot.ai.core.security.ApiKeyVault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class McpServerManagerInstrumentedTest {
    @Test
    fun encryptedMcpConfigurationRoundTripsPersonalDataConsent() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedFilesDir = File(context.cacheDir, "mcp-config-" + System.nanoTime())
        check(isolatedFilesDir.mkdirs())
        val isolatedContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = isolatedFilesDir
        }

        try {
            val persistence = EncryptedMcpServerConfigurationStore(isolatedContext)
            val configuration = McpServerConfiguration(
                serverId = "mcp-private-roundtrip",
                endpoint = "https://example.com/mcp",
                approvedToolIds = setOf("read"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("read"),
                allowPersonalData = false
            )

            persistence.save(listOf(configuration))
            val restored = persistence.load().single()

            assertEquals(configuration, restored)
            assertFalse(restored.allowPersonalData)
        } finally {
            isolatedFilesDir.deleteRecursively()
        }
    }

    @Test
    fun personalDataSharingSettingPersistsTheOwnersExplicitChoice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val serverId = " mcp-privacy-test "
        val normalizedServerId = serverId.trim()
        val registry = McpServerRegistry()
        val gateway = McpToolGateway(
            registry,
            McpSecretProvider { null },
            McpAuditSink { }
        )
        val manager = McpServerManager(registry, gateway, vault)

        try {
            manager.approveAndSave(
                serverId = serverId,
                endpoint = "https://example.com/mcp",
                bearerToken = "privacy-test-token-12345",
                approvedToolIds = setOf("read"),
                readOnlyToolIds = setOf("read"),
                lowRiskToolIds = emptySet(),
                allowPersonalData = false
            )

            assertEquals(false, registry.get(normalizedServerId)?.allowPersonalData)
        } finally {
            manager.remove(serverId)
        }
    }

    @Test
    fun failedRemovalRestoresPreviousAllowlistAndSecret() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val serverId = "mcp-remove-rollback-test"
        val credentialId = McpCredentialId.forServer(serverId)
        val previousSecret = "previous-remove-token-012345"
        val persistence = FailOnceMcpPersistence()
        val registry = McpServerRegistry(persistence)
        val previousConfiguration = McpServerConfiguration(
            serverId = serverId,
            endpoint = "https://example.com/mcp",
            approvedToolIds = setOf("search"),
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = setOf("search")
        )
        registry.approve(previousConfiguration)
        vault.put(credentialId, previousSecret)
        val gateway = McpToolGateway(registry, McpSecretProvider { null }, McpAuditSink { })
        val manager = McpServerManager(registry, gateway, vault)

        try {
            persistence.failNextSave = true
            val failure = runCatching { manager.remove(serverId) }.exceptionOrNull()
            assertNotNull("The injected removal persistence failure must be reported.", failure)
            assertEquals(previousConfiguration, registry.get(serverId))
            assertEquals(previousSecret, vault.getForAdapter(credentialId))
        } finally {
            vault.remove(credentialId)
        }
    }

    @Test
    fun failedCredentialRotationRestoresPreviousAllowlistAndSecret() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val serverId = "mcp-rollback-test"
        val credentialId = McpCredentialId.forServer(serverId)
        val previousSecret = "previous-owner-token-012345"
        val persistence = FailOnceMcpPersistence()
        val registry = McpServerRegistry(persistence)
        val originallyApprovedConfiguration = McpServerConfiguration(
            serverId = serverId,
            endpoint = "https://example.com/mcp",
            approvedToolIds = setOf("search"),
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = setOf("search")
        )
        registry.approve(originallyApprovedConfiguration)
        registry.disable(serverId)
        val previousConfiguration = requireNotNull(registry.get(serverId))
        assertFalse(previousConfiguration.enabled)
        vault.put(credentialId, previousSecret)

        val gateway = McpToolGateway(
            registry,
            McpSecretProvider { requestedServer ->
                if (requestedServer == serverId) vault.getForAdapter(credentialId) else null
            },
            McpAuditSink { }
        )
        val manager = McpServerManager(registry, gateway, vault)

        try {
            persistence.failNextSave = true
            val failure = runCatching {
                manager.approveAndSave(
                    serverId = serverId,
                    endpoint = "https://example.org/mcp",
                    bearerToken = "replacement-owner-token-67890",
                    approvedToolIds = setOf("search", "publish"),
                    readOnlyToolIds = setOf("search"),
                    lowRiskToolIds = emptySet(),
                    allowPersonalData = true
                )
            }.exceptionOrNull()

            assertNotNull("The injected persistent configuration failure must be reported.", failure)
            assertEquals(previousConfiguration, registry.get(serverId))
            assertEquals(previousSecret, vault.getForAdapter(credentialId))
        } finally {
            vault.remove(credentialId)
        }
    }

    @Test
    fun removeRevokesOAuthRefreshTokenBeforeDeletingLocalCredential() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val serverId = "mcp-oauth-revoke-test"
        val credentialId = McpCredentialId.forServer(serverId)
        val registry = McpServerRegistry()
        registry.approve(
            McpServerConfiguration(
                serverId = serverId,
                endpoint = "https://example.com/mcp",
                approvedToolIds = setOf("read"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("read")
            )
        )
        vault.put(credentialId, MCP_OAUTH_STATE_PREFIX + "encrypted-test-state")
        val auditStore = EncryptedMcpAuditStore(context)
        var revokedServer: String? = null
        val gateway = McpToolGateway(registry, McpSecretProvider { null }, McpAuditSink { })
        val manager = McpServerManager(
            registry,
            gateway,
            vault,
            auditStore,
            McpCredentialRevoker { requestedServer ->
                revokedServer = requestedServer
                true
            }
        )

        try {
            manager.remove(serverId)
            assertEquals(serverId, revokedServer)
            assertEquals(null, registry.get(serverId))
            assertEquals(null, vault.getForAdapter(credentialId))
            assertTrue(
                auditStore.recent(50).any {
                    it.serverId == serverId && it.outcome == McpAuditOutcome.TOKEN_REVOKED
                }
            )
        } finally {
            vault.remove(credentialId)
        }
    }

    @Test
    fun removalMarksStaticBearerAsNotRemotelyRevokedButDeletesLocalSecret() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val serverId = "mcp-static-remove-test"
        val credentialId = McpCredentialId.forServer(serverId)
        val registry = McpServerRegistry()
        registry.approve(
            McpServerConfiguration(
                serverId = serverId,
                endpoint = "https://example.com/mcp",
                approvedToolIds = setOf("read"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("read")
            )
        )
        vault.put(credentialId, "static-owner-bearer-token-12345")
        val auditStore = EncryptedMcpAuditStore(context)
        val gateway = McpToolGateway(registry, McpSecretProvider { null }, McpAuditSink { })
        val manager = McpServerManager(
            registry,
            gateway,
            vault,
            auditStore,
            McpCredentialRevoker { false }
        )

        try {
            manager.remove(serverId)
            assertEquals(null, registry.get(serverId))
            assertEquals(null, vault.getForAdapter(credentialId))
            assertTrue(
                auditStore.recent(50).any {
                    it.serverId == serverId &&
                        it.outcome == McpAuditOutcome.TOKEN_REVOCATION_UNAVAILABLE
                }
            )
        } finally {
            vault.remove(credentialId)
        }
    }

    private class FailOnceMcpPersistence : McpServerConfigurationPersistence {
        private var stored = emptyList<McpServerConfiguration>()
        var failNextSave = false

        override fun load(): List<McpServerConfiguration> = stored

        override fun save(configurations: List<McpServerConfiguration>) {
            if (failNextSave) {
                failNextSave = false
                throw IllegalStateException("Injected MCP persistence failure.")
            }
            stored = configurations.toList()
        }
    }
}
