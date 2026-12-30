package com.deadshot.ai.core.brain

import com.deadshot.ai.core.network.ConnectivityState
import org.junit.Assert.assertEquals
import org.junit.Test

class FastDecisionEngineTest {
    private val engine = FastDecisionEngine()

    @Test fun actionsNeverRouteToModelText() {
        assertEquals(
            FastDecisionRoute.DETERMINISTIC_ACTION,
            engine.classify(ConnectivityState.ONLINE_READY, true, true, true).route
        )
    }

    @Test fun enabledOnlineProviderIsPreferredWhenConnectivityIsHealthy() {
        assertEquals(
            FastDecisionRoute.ONLINE_MODEL,
            engine.classify(ConnectivityState.ONLINE_READY, true, true, false).route
        )
    }

    @Test fun cloudRequiresValidatedInternet() {
        assertEquals(
            FastDecisionRoute.UNAVAILABLE,
            engine.classify(ConnectivityState.ONLINE_DEGRADED, false, true, false).route
        )
        assertEquals(
            FastDecisionRoute.ONLINE_MODEL,
            engine.classify(ConnectivityState.ONLINE_READY, false, true, false).route
        )
    }
}
