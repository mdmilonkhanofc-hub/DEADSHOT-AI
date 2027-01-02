package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.plugins.GitHubNativePluginDefinition
import com.deadshot.ai.core.plugins.NativeYouTubePluginDefinition
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Application-owned dependency graph. This catches property
 * initialization-order regressions that adapter unit tests cannot observe.
 */
@RunWith(AndroidJUnit4::class)
class PluginMarketplaceBootstrapInstrumentedTest {
    @Test
    fun applicationInitializesNativeMarketplaceAdaptersBeforeCatalogRefresh() {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as DeadshotApplication

        val listings = application.container.pluginMarketplaceManager.refreshCatalog()
        val ids = listings.map { it.manifest.id }.toSet()

        assertTrue(
            "The native GitHub adapter must be registered by the production AppContainer.",
            GitHubNativePluginDefinition.PLUGIN_ID in ids
        )
        assertTrue(
            "The native YouTube read adapter must be registered by the production AppContainer.",
            NativeYouTubePluginDefinition.READ_PLUGIN_ID in ids
        )
        assertTrue(
            "The native YouTube Analytics adapter must be registered by the production AppContainer.",
            NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID in ids
        )
    }
}
