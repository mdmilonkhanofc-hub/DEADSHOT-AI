package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeOpenApiPluginAdapterTest {
    @Test
    fun parsesOwnerImportedApiKeyRestApiIntoReadAndWriteTools() {
        val definition = NativeOpenApiSpecParser.parse(sampleSpec())

        assertEquals(PluginTransport.NATIVE_OPENAPI, definition.manifest.transport)
        assertEquals("api.example.com", definition.manifest.endpointHost)
        assertTrue("api.read" in definition.manifest.requiredPermissionIds)
        assertTrue("api.write" in definition.manifest.requiredPermissionIds)
        assertFalse("api.personal_data" in definition.manifest.requiredPermissionIds)
        assertEquals(3, definition.operations.size)
        assertTrue(definition.operations.single { it.operationId == "getTask" }.isReadOnly)
        assertFalse(definition.operations.single { it.operationId == "deleteTask" }.isReadOnly)
        assertEquals("X-API-Key", definition.authHeaderName)
        assertEquals("", definition.authPrefix)
    }

    @Test
    fun personalDataPermissionIsAddedOnlyAfterExplicitOwnerOptIn() {
        val definition = NativeOpenApiSpecParser.parse(sampleSpec(), allowPersonalData = true)
        assertTrue("api.personal_data" in definition.manifest.requiredPermissionIds)
    }

    @Test
    fun parsesBearerAuthAndScalarQueryParameters() {
        val spec = sampleSpec()
            .replace("\"type\":\"apiKey\",\"in\":\"header\",\"name\":\"X-API-Key\"", "\"type\":\"http\",\"scheme\":\"bearer\"")
        val definition = NativeOpenApiSpecParser.parse(spec)
        assertEquals("Authorization", definition.authHeaderName)
        assertEquals("Bearer ", definition.authPrefix)
        val queryParameter = definition.operations.single { it.operationId == "getTask" }.parameters
            .single { it.name == "expand" }
        assertEquals("boolean", queryParameter.type)
        assertFalse(queryParameter.required)
    }

    @Test
    fun rejectsHttpPrivateAndLocalServers() {
        listOf(
            "http://api.example.com/v1",
            "https://127.0.0.1/v1",
            "https://localhost/v1",
            "https://192.168.1.10/v1"
        ).forEach { server ->
            val rejected = runCatching {
                NativeOpenApiSpecParser.parse(sampleSpec().replace("https://api.example.com/v1", server))
            }.isFailure
            assertTrue("Expected server to be rejected: " + server, rejected)
        }
    }

    @Test
    fun rejectsApiKeysInQueryOrCookieAndUnsupportedOAuthFlows() {
        val queryKey = sampleSpec()
            .replace("\"in\":\"header\"", "\"in\":\"query\"")
        val cookieKey = sampleSpec()
            .replace("\"in\":\"header\"", "\"in\":\"cookie\"")
        val oauth = sampleSpec()
            .replace("\"type\":\"apiKey\",\"in\":\"header\",\"name\":\"X-API-Key\"", "\"type\":\"oauth2\",\"flows\":{}")
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(queryKey) }.isFailure)
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(cookieKey) }.isFailure)
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(oauth) }.isFailure)
    }

    @Test
    fun rejectsUnresolvedReferencesAndUndeclaredPathVariables() {
        val reference = sampleSpec().replace(
            "\"schema\":{\"type\":\"string\"}",
            "\"schema\":{\"\$ref\":\"#/components/schemas/TaskId\"}"
        )
        val missingPathParameter = sampleSpec().replace(
            "\"parameters\":[{\"name\":\"taskId\",\"in\":\"path\",\"required\":true,\"schema\":{\"type\":\"string\"}}],",
            ""
        )
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(reference) }.isFailure)
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(missingPathParameter) }.isFailure)
    }

    @Test
    fun rejectsUnsupportedPathParameterTypesAndTemplatedServers() {
        val arrayParameter = sampleSpec().replace(
            "\"schema\":{\"type\":\"string\"}",
            "\"schema\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}}"
        )
        val templatedServer = sampleSpec().replace(
            "https://api.example.com/v1",
            "https://{tenant}.example.com/v1"
        )
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(arrayParameter) }.isFailure)
        assertTrue(runCatching { NativeOpenApiSpecParser.parse(templatedServer) }.isFailure)
    }

    private fun sampleSpec() = """
        {
          "openapi":"3.1.0",
          "info":{"title":"Example Tasks","version":"1.2.0","description":"Example owner-imported connector."},
          "servers":[{"url":"https://api.example.com/v1"}],
          "security":[{"ApiKey":[]}],
          "components":{"securitySchemes":{"ApiKey":{"type":"apiKey","in":"header","name":"X-API-Key"}}},
          "paths":{
            "/tasks/{taskId}":{
              "parameters":[{"name":"taskId","in":"path","required":true,"schema":{"type":"string"}}],
              "get":{
                "operationId":"getTask",
                "summary":"Read one task",
                "parameters":[{"name":"expand","in":"query","required":false,"schema":{"type":"boolean"}}]
              },
              "delete":{"operationId":"deleteTask","summary":"Delete one task"}
            },
            "/tasks":{
              "post":{
                "operationId":"createTask",
                "summary":"Create a task",
                "requestBody":{
                  "required":true,
                  "content":{"application/json":{"schema":{"type":"object","properties":{"name":{"type":"string"}}}}}
                }
              }
            }
          }
        }
    """.trimIndent()
}
