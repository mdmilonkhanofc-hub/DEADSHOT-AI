package com.deadshot.ai.core.providers

import org.json.JSONObject
import java.io.BufferedReader
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiStreamStateTest {
    @Test
    fun boundedSseReaderHandlesCrLfBlankLinesAndFinalLineWithoutNewline() {
        val reader = BufferedReader(StringReader("data: first\\r\\n\\nlast"))
        assertEquals("data: first", readBoundedSseLine(reader, 64, 200))
        assertEquals("", readBoundedSseLine(reader, 64, 200))
        assertEquals("last", readBoundedSseLine(reader, 64, 200))
        assertNull(readBoundedSseLine(reader, 64, 200))
    }

    @Test
    fun boundedSseReaderRejectsAnOversizedProviderEventLine() {
        val reader = BufferedReader(StringReader("12345\\n"))
        val failure = assertThrows(ProviderRequestException::class.java) {
            readBoundedSseLine(reader, 4, 200)
        }
        assertEquals(ProviderFailureType.INVALID_RESPONSE, failure.type)
        assertEquals(200, failure.httpStatus)
    }
    @Test
    fun onlyTextDeltasAreRenderedAndCompletionCommitsTheResponse() {
        val state = GeminiStreamState(maximumTextChars = 64)

        assertEquals("Hello ", state.accept(
            JSONObject()
                .put("event_type", "step.delta")
                .put("delta", JSONObject().put("type", "text").put("text", "Hello ")),
            200
        ))
        assertNull(state.accept(
            JSONObject()
                .put("event_type", "step.delta")
                .put("delta", JSONObject().put("type", "thought").put("text", "hidden")),
            200
        ))
        assertNull(state.accept(
            JSONObject()
                .put("event_type", "interaction.completed")
                .put("interaction", JSONObject().put(
                    "usage",
                    JSONObject().put("total_input_tokens", 13).put("total_output_tokens", 7)
                )),
            200
        ))

        state.requireCompleted(200)
        assertEquals("Hello ", state.text)
        assertEquals(13L, state.inputTokens)
        assertEquals(7L, state.outputTokens)
    }

    @Test
    fun socketEofWithoutInteractionCompletedIsAnInvalidResponse() {
        val state = GeminiStreamState(maximumTextChars = 64)
        state.accept(
            JSONObject()
                .put("event_type", "step.delta")
                .put("delta", JSONObject().put("type", "text").put("text", "partial")),
            200
        )

        val failure = assertThrows(ProviderRequestException::class.java) {
            state.requireCompleted(200)
        }
        assertEquals(ProviderFailureType.INVALID_RESPONSE, failure.type)
        assertEquals("partial", state.text)
        assertTrueMessageMentionsPartial(failure.message)
    }

    @Test
    fun explicitErrorEventFailsEvenAfterTextWasStreamed() {
        val state = GeminiStreamState(maximumTextChars = 64)
        state.accept(
            JSONObject()
                .put("event_type", "step.delta")
                .put("delta", JSONObject().put("type", "text").put("text", "partial")),
            200
        )

        val failure = assertThrows(ProviderRequestException::class.java) {
            state.accept(
                JSONObject().put("event_type", "error")
                    .put("error", JSONObject().put("message", "generation failed")),
                200
            )
        }
        assertEquals(ProviderFailureType.INVALID_RESPONSE, failure.type)
        assertEquals("generation failed", failure.message)
    }

    @Test
    fun failedCancelledAndIncompleteStatusUpdatesAreRejected() {
        listOf("failed", "cancelled", "incomplete").forEach { status ->
            val state = GeminiStreamState(maximumTextChars = 64)
            val failure = assertThrows(ProviderRequestException::class.java) {
                state.accept(
                    JSONObject().put("event_type", "interaction.status_update")
                        .put("status", status),
                    200
                )
            }
            assertEquals(ProviderFailureType.INVALID_RESPONSE, failure.type)
        }
    }

    @Test
    fun explicitErrorEventMapsProviderCodesForExistingFailoverPolicy() {
        val cases = mapOf(
            "invalid_request" to ProviderFailureType.INVALID_REQUEST,
            "permission_denied" to ProviderFailureType.PERMISSION_DENIED,
            "unauthenticated" to ProviderFailureType.INVALID_CREDENTIAL,
            "resource_exhausted" to ProviderFailureType.RATE_LIMITED,
            "quota_exceeded" to ProviderFailureType.BILLING_OR_QUOTA,
            "api_error" to ProviderFailureType.SERVER_ERROR
        )
        cases.forEach { (code, expectedType) ->
            val state = GeminiStreamState(maximumTextChars = 64)
            val failure = assertThrows(ProviderRequestException::class.java) {
                state.accept(
                    JSONObject().put("event_type", "error").put(
                        "error",
                        JSONObject().put("code", code).put("message", "provider failure")
                    ),
                    200
                )
            }
            assertEquals(expectedType, failure.type)
            assertEquals(200, failure.httpStatus)
        }
    }

    @Test
    fun completedEventRejectsFailedTerminalInteractionStatus() {
        listOf("failed", "cancelled", "incomplete").forEach { status ->
            val state = GeminiStreamState(maximumTextChars = 64)
            val failure = assertThrows(ProviderRequestException::class.java) {
                state.accept(
                    JSONObject().put("event_type", "interaction.completed").put(
                        "interaction",
                        JSONObject().put("status", status).put(
                            "errors",
                            org.json.JSONArray().put(
                                JSONObject().put("code", "resource_exhausted")
                                    .put("message", "capacity exceeded")
                            )
                        )
                    ),
                    200
                )
            }
            assertEquals(ProviderFailureType.RATE_LIMITED, failure.type)
            assertEquals("capacity exceeded", failure.message)
        }
    }

    @Test
    fun accumulatedTextCannotExceedTheConfiguredHeapBudget() {
        val state = GeminiStreamState(maximumTextChars = 4)
        state.accept(
            JSONObject().put("event_type", "step.delta")
                .put("delta", JSONObject().put("type", "text").put("text", "1234")),
            200
        )
        val failure = assertThrows(ProviderRequestException::class.java) {
            state.accept(
                JSONObject().put("event_type", "step.delta")
                    .put("delta", JSONObject().put("type", "text").put("text", "5")),
                200
            )
        }
        assertEquals(ProviderFailureType.INVALID_RESPONSE, failure.type)
    }

    private fun assertTrueMessageMentionsPartial(message: String?) {
        org.junit.Assert.assertTrue(message.orEmpty().contains("partial output was discarded"))
    }
}
