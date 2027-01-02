package com.deadshot.ai.core.mcp

/** Separates temporary Marketplace onboarding records from owner-managed Settings connectors. */
internal object McpOAuthFailureCleanupPolicy {
    fun shouldRemoveConfiguration(removeConfigurationOnFailure: Boolean): Boolean =
        removeConfigurationOnFailure
}
