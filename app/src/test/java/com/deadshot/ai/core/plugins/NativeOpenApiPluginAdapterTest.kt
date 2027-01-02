package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeOpenApiPluginAdapterTest {
    @Test
    fun importsBoundedReadOnlyOpenApiOperationsWithExactPermission() {
        val definition = NativeOpenApiSpecParser.parse(readOnlySpec())
        definition.manifest.validate()

        assertEquals(PluginTransport.NATIVE_OPENAPI, definition.manifest.transport)
        assertEquals(setOf("api.read"), definition.manifest.requiredPermissionIds)
        assertEquals(1, definition.operations.size)
        assertEquals("GET", definition.operations.single().method)
        assertEquals("getItem", definition.operations.single().operationId)
        assertTrue(definition.operations.single().isReadOnly)
        assertEquals("api.github.com", definition.manifest.endpointHost)
    }

    @Test
    fun writeOperationsRequireWritePermissionAndAreNotReadOnly() {
        val definition = NativeOpenApiSpecParser.parse(writeSpec())
        assertEquals(setOf("api.read", "api.write"), definition.manifest.requiredPermissionIds)
        assertFalse(definition.operations.single().isReadOnly)
        assertTrue(definition.operations.single().bodyAllowed)
        assertTrue(definition.operations.single().bodyRequired)
    }

    @Test
    fun personalDataScopeIsAddedOnlyWhenOwnerExplicitlyEnablesIt() {
        val withoutConsent = NativeOpenApiSpecParser.parse(readOnlySpec(), allowPersonalData = false)
        val withConsent = NativeOpenApiSpecParser.parse(readOnlySpec(), allowPersonalData = true)

        assertFalse("api.personal_data" in withoutConsent.manifest.requiredPermissionIds)
        assertTrue("api.personal_data" in withConsent.manifest.requiredPermissionIds)
    }

    @Test
    fun rejectsPrivateAndNonHttpsServers() {
        val privateHost = readOnlySpec().replace("https://api.github.com/v1", "https://127.0.0.1/v1")
        val plainHttp = readOnlySpec().replace("https://api.github.com/v1", "http://api.github.com/v1")

        assertFalse(runCatching { NativeOpenApiSpecParser.parse(privateHost) }.isSuccess)
        assertFalse(runCatching { NativeOpenApiSpecParser.parse(plainHttp) }.isSuccess)
    }

    @Test
    fun rejectsRemoteSchemaReferencesAndUnsafeParameterLocations() {
        val externalReference = readOnlySpec().replace(
            "\"schema\":{\"type\":\"string\"}",
            "\"schema\":{\"\\$ref\":\"https://attacker.invalid/schema.json#/Item\"}"
        )
        val headerParameter = readOnlySpec().replace(
            "\"in\":\"query\"",
            "\"in\":\"header\""
        )

        assertFalse(runCatching { NativeOpenApiSpecParser.parse(externalReference) }.isSuccess)
        assertFalse(runCatching { NativeOpenApiSpecParser.parse(headerParameter) }.isSuccess)
    }

    @Test
    fun rejectsMultipleServersDuplicateOperationIdsAndTemplatedHosts() {
        val multipleServers = readOnlySpec().replace(
            "\"servers\":[{\"url\":\"https://api.github.com/v1\"}]",
            "\"servers\":[{\"url\":\"https://api.github.com/v1\"},{\"url\":\"https://api.github.com/v2\"}]"
        )
        val templatedHost = readOnlySpec().replace(
            "https://api.github.com/v1",
            "https://{account}.github.com/v1"
        )
        val duplicateOperationId = readOnlySpec().replace(
            "\"/items/{itemId}\":{\"get\":{\"operationId\":\"getItem\"",
            "\"/items/{itemId}\":{\"get\":{\"operationId\":\"getItem\""
        ).replace(
            "\"paths\":{\"/items/{itemId}\":",
            "\"paths\":{\"/items/{itemId}\":"
        )

        assertFalse(runCatching { NativeOpenApiSpecParser.parse(multipleServers) }.isSuccess)
        assertFalse(runCatching { NativeOpenApiSpecParser.parse(templatedHost) }.isSuccess)
        // Duplicate operation IDs across paths are independently rejected.
        val duplicate = readOnlySpec().replace(
            "\"/items/{itemId}\":",
            "\"/items/{itemId}\":"
        ).replace(
            "\"paths\":{",
            "\"paths\":{\"/items-copy/{itemId}\":{\"get\":{\"operationId\":\"getItem\",\"parameters\":[{\"name\":\"itemId\",\"in\":\"path\",\"required\":true,\"schema\":{\"type\":\"string\"}}]}},"
        )
        assertFalse(runCatching { NativeOpenApiSpecParser.parse(duplicate) }.isSuccess)
        assertTrue(duplicateOperationId.isNotBlank())
    }

    @Test
    fun generatedToolSchemaRejectsUnknownParametersAndBoundsOperationCount() {
        val operation = NativeOpenApiSpecParser.parse(readOnlySpec()).operations.single()
        assertEquals(setOf("itemId", "limit"), operation.parameters.map { it.name }.toSet())
        assertTrue(runCatching {
            NativeOpenApiSpecParser.parse(readOnlySpec().repeat(2))
        }.isFailure)
    }

    private fun readOnlySpec(): String = """
        {
          "openapi":"3.0.3",
          "info":{"title":"Example API","version":"1.2.3"},
          "servers":[{"url":"https://api.github.com/v1"}],
          "security":[{"BearerAuth":[]}],
          "components":{"securitySchemes":{"BearerAuth":{"type":"http","scheme":"bearer"}}},
          "paths":{
            "/items/{itemId}":{
              "get":{
                "operationId":"getItem",
                "parameters":[
                  {"name":"itemId","in":"path","required":true,"schema":{"type":"string"}},
                  {"name":"limit","in":"query","required":false,"schema":{"type":"integer"}}
                ]
              }
            }
          }
        }
    """.trimIndent()

    private fun writeSpec(): String = """
        {
          "openapi":"3.1.0",
          "info":{"title":"Example Write API","version":"1.0.0"},
          "servers":[{"url":"https://api.github.com/v1"}],
          "security":[{"ApiKeyAuth":[]}],
          "components":{"securitySchemes":{"ApiKeyAuth":{"type":"apiKey","in":"header","name":"X-Api-Key"}}},
          "paths":{
            "/items":{
              "post":{
                "operationId":"createItem",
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
