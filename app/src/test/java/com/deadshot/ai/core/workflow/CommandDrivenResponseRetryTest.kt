package com.deadshot.ai.core.workflow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandDrivenResponseRetryTest {
    @Test
    fun retryIsDisabledByDefaultForAmbiguousExecutionResults() {
        assertFalse(CommandDrivenResponse("Workflow ended with a failure.").retryable)
        assertFalse(
            CommandDrivenResponse(
                text = "A step may have completed before the workflow stopped.",
                execution = null
            ).retryable
        )
    }

    @Test
    fun onlyExplicitPreExecutionProviderFailuresCanEnableRetry() {
        val response = CommandDrivenResponse(
            text = "Provider planning failed before a workflow plan was executed.",
            retryable = true
        )
        assertTrue(response.retryable)
    }
}
