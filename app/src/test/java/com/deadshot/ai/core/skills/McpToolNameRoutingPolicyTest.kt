package com.deadshot.ai.core.skills

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpToolNameRoutingPolicyTest {
    @Test
    fun genericGatewayCannotBypassAnyDomainScopedConnector() {
        PersonalAgentSkillProfiles.connectorBindings.forEach { binding ->
            assertTrue(
                "Scoped adapter should accept its own representative tool: " + binding.profile.id,
                McpToolNameRoutingPolicy.accepts(
                    binding.representativeToolName,
                    binding.allowedToolNamePattern
                )
            )
            assertFalse(
                "Generic gateway must not bypass scoped adapter: " + binding.profile.id,
                McpToolNameRoutingPolicy.accepts(binding.representativeToolName, null)
            )
        }
    }

    @Test
    fun genericGatewayStillAcceptsUnscopedOwnerApprovedTools() {
        assertTrue(McpToolNameRoutingPolicy.accepts("owner_workspace_status_snapshot", null))
        assertTrue(McpToolNameRoutingPolicy.accepts("calendar_free_busy_lookup", null))
        assertFalse(McpToolNameRoutingPolicy.accepts("general_catalog_search", null))
        assertFalse(McpToolNameRoutingPolicy.accepts("", null))
    }

    @Test
    fun genericGatewayAllowsRegisteredBuiltinNativeMarketplaceTransportsOnly() {
        assertTrue(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(
            com.deadshot.ai.core.plugins.PluginTransport.NATIVE_GITHUB
        ))
        assertTrue(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(
            com.deadshot.ai.core.plugins.PluginTransport.NATIVE_YOUTUBE
        ))
        assertTrue(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(
            com.deadshot.ai.core.plugins.PluginTransport.NATIVE_GOOGLE_DRIVE
        ))
        assertTrue(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(
            com.deadshot.ai.core.plugins.PluginTransport.NATIVE_OPENAPI
        ))
        assertFalse(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(
            com.deadshot.ai.core.plugins.PluginTransport.REMOTE_MCP
        ))
        assertFalse(McpToolNameRoutingPolicy.acceptsNativeMarketplaceTransport(null))
    }

    @Test
    fun wordpressToolsRequireTheDedicatedWordPressBinding() {
        val binding = PersonalAgentSkillProfiles.connectorBindings
            .single { it.profile.id == "wordpress_cms_backend" }

        assertTrue(McpToolNameRoutingPolicy.accepts("wordpress_posts_list", binding.allowedToolNamePattern))
        assertTrue(McpToolNameRoutingPolicy.accepts("wp_pages_update", binding.allowedToolNamePattern))
        assertFalse(McpToolNameRoutingPolicy.accepts("wordpress_posts_list", null))
        assertFalse(McpToolNameRoutingPolicy.accepts("wp_pages_update", null))
        assertFalse(McpToolNameRoutingPolicy.accepts("github_repository_commit", binding.allowedToolNamePattern))
    }
}
