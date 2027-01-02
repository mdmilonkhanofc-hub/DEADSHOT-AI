package com.deadshot.ai.core.plugins

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeOpenApiSpecParserTest {
    @Test
    fun importsBoundedReadAndWriteOperationsWithLeastPrivilegeScopes() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true))
        assertEquals(PluginTransport.NATIVE_OPENAPI, definition.manifest.transport)
        assertEquals(setOf("api.read", "api.write"), definition.manifest.requiredPermissionIds)
        assertEquals(2, definition.operations.size)
        assertTrue(definition.operations.single { it.method == "GET" }.isReadOnly)
        assertFalse(definition.operations.single { it.method == "POST" }.isReadOnly)
        assertTrue(definition.operations.all { it.toolId in definition.manifest.toolIds })
    }

    @Test
    fun personalDataPermissionIsAddedOnlyByExplicitImportChoice() {
        val deniedByDefault = NativeOpenApiSpecParser.parse(spec(), allowPersonalData = false)
        val ownerOptedIn = NativeOpenApiSpecParser.parse(spec(), allowPersonalData = true)
        assertFalse("api.personal_data" in deniedByDefault.manifest.requiredPermissionIds)
        assertTrue("api.personal_data" in ownerOptedIn.manifest.requiredPermissionIds)
        assertEquals(
            deniedByDefault.manifest.id,
            ownerOptedIn.manifest.id
        )
    }

    @Test
    fun privateLocalMetadataAndNonHttpsServersAreRejected() {
        listOf(
            "http://api.github.com/v1",
            "https://127.0.0.1/v1",
            "https://10.0.0.8/v1",
            "https://169.254.169.254/latest",
            "https://user:password@api.github.com/v1"
        ).forEach { url -> assertRejected(spec(serverUrl = url)) }
    }

    @Test
    fun multipleServersAndServerVariablesAreRejected() {
        val multiple = JSONObject(spec()).put(
            "servers",
            JSONArray()
                .put(JSONObject().put("url", "https://api.github.com/v1"))
                .put(JSONObject().put("url", "https://api.github.com/v2"))
        )
        assertRejected(multiple.toString())

        val templated = spec(serverUrl = "https://{region}.api.github.com/v1")
        assertRejected(templated)
    }

    @Test
    fun apiKeysInQueryStringsAndCookiesAreRejected() {
        assertRejected(spec(authLocation = "query"))
        assertRejected(spec(authLocation = "cookie"))
    }

    @Test
    fun headerAndCookieOperationParametersAreRejected() {
        assertRejected(spec(operationParameterLocation = "header"))
        assertRejected(spec(operationParameterLocation = "cookie"))
    }

    @Test
    fun externalSchemaReferencesAndUnmatchedPathVariablesAreRejected() {
        assertRejected(spec(pathParameterSchema = JSONObject().put("${'$'}ref", "https://evil.example/schema.json")))
        assertRejected(spec(includePathParameter = false))
    }

    @Test
    fun encodedDotSegmentsSeparatorsBackslashesAndMalformedTemplatesAreRejected() {
        assertRejected(spec(operationPath = "/files/%2e%2e/admin"))
        assertRejected(spec(operationPath = "/files/%2Fadmin"))
        assertRejected(spec(operationPath = "/files/%5cadmin"))
        assertRejected(spec(operationPath = "/files\\\\admin"))
        assertRejected(spec(operationPath = "/files/{fileId"))
        assertRejected(spec(operationPath = "/files/fileId}"))
    }

    @Test
    fun duplicateOperationIdsAndUnsafePathsAreRejected() {
        assertRejected(spec(duplicateOperationId = true))
        assertRejected(spec(operationPath = "/files/../admin"))
        assertRejected(spec(operationPath = "/files?redirect=https://evil.example"))
    }

    @Test
    fun perOperationAgentGrantsDoNotExposeWriteOrPersonalScopesToPublicReads() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true, allowPersonalData = true))
        val read = definition.operations.single { it.method == "GET" }
        val write = definition.operations.single { it.method == "POST" }
        val manifestPermissions = definition.manifest.requiredPermissionIds

        assertEquals(
            setOf("api.read"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                read, manifestPermissions, com.deadshot.ai.core.brain.DataSensitivity.PUBLIC
            )
        )
        assertEquals(
            setOf("api.read", "api.personal_data"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                read, manifestPermissions, com.deadshot.ai.core.brain.DataSensitivity.PERSONAL
            )
        )
        assertEquals(
            setOf("api.read", "api.write"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                write, manifestPermissions, com.deadshot.ai.core.brain.DataSensitivity.PUBLIC
            )
        )
        assertEquals(
            setOf("api.read", "api.write", "api.personal_data"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                write, manifestPermissions, com.deadshot.ai.core.brain.DataSensitivity.PERSONAL
            )
        )
    }

    @Test
    fun personalOperationGrantCannotBeSynthesizedWhenOwnerDidNotApproveManifestScope() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true, allowPersonalData = false))
        val read = definition.operations.single { it.method == "GET" }
        val result = runCatching {
            NativeOpenApiPermissionPolicy.requiredForOperation(
                read, definition.manifest.requiredPermissionIds,
                com.deadshot.ai.core.brain.DataSensitivity.PERSONAL
            )
        }
        assertFalse(result.isSuccess)
    }

    @Test
    fun writeOperationsRequireDeclaredJsonBodySchemaAndAreNeverReadOnly() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true))
        val write = definition.operations.single { it.method == "POST" }
        assertTrue(write.bodyAllowed)
        assertTrue(write.bodyRequired)
        assertFalse(write.isReadOnly)
        assertTrue("api.write" in definition.manifest.requiredPermissionIds)
    }

    @Test
    fun rejectsAnonymousOrAlternativePerOperationSecurityOverrides() {
        val anonymous = JSONObject(spec()).apply {
            getJSONObject("paths")
                .getJSONObject("/files/{fileId}")
                .getJSONObject("get")
                .put("security", JSONArray())
        }
        val alternativeScheme = JSONObject(spec()).apply {
            getJSONObject("components").getJSONObject("securitySchemes")
                .put("Alternate", JSONObject().put("type", "http").put("scheme", "bearer"))
            getJSONObject("paths")
                .getJSONObject("/files/{fileId}")
                .getJSONObject("get")
                .put("security", JSONArray().put(JSONObject().put("Alternate", JSONArray())))
        }
        assertRejected(anonymous.toString())
        assertRejected(alternativeScheme.toString())
    }

    @Test
    fun rejectsOAuthScopeRequirementsForHeaderCredentialOnlyAdapter() {
        val scoped = JSONObject(spec()).apply {
            getJSONArray("security").getJSONObject(0)
                .put("ApiKeyAuth", JSONArray().put("files.read"))
        }
        assertRejected(scoped.toString())
    }

    @Test
    fun exposesOnlyInlineBodyPropertiesAndRejectsAdditionalProperties() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true))
        val body = definition.operations.single { it.method == "POST" }
        assertEquals(setOf("name"), body.bodyProperties.keys)
        assertTrue(body.bodyRequiredProperties.isEmpty())

        val unsafe = JSONObject(spec(includeWrite = true)).apply {
            getJSONObject("paths").getJSONObject("/files").getJSONObject("post")
                .getJSONObject("requestBody").getJSONObject("content")
                .getJSONObject("application/json").getJSONObject("schema")
                .put("additionalProperties", true)
        }
        assertRejected(unsafe.toString())
    }

    @Test
    fun operationPermissionsAreDerivedFromMethodAndDataSensitivity() {
        val definition = NativeOpenApiSpecParser.parse(spec(includeWrite = true, allowPersonalData = true))
        val read = definition.operations.single { it.method == "GET" }
        val write = definition.operations.single { it.method == "POST" }
        assertEquals(
            setOf("api.read"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                read, definition.manifest.requiredPermissionIds, com.deadshot.ai.core.brain.DataSensitivity.PUBLIC
            )
        )
        assertEquals(
            setOf("api.read", "api.personal_data"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                read, definition.manifest.requiredPermissionIds, com.deadshot.ai.core.brain.DataSensitivity.PERSONAL
            )
        )
        assertEquals(
            setOf("api.read", "api.write"),
            NativeOpenApiPermissionPolicy.requiredForOperation(
                write, definition.manifest.requiredPermissionIds, com.deadshot.ai.core.brain.DataSensitivity.PUBLIC
            )
        )
    }

    private fun assertRejected(raw: String) {
        val result = runCatching { NativeOpenApiSpecParser.parse(raw) }
        assertFalse("Unsafe OpenAPI definition was unexpectedly accepted.", result.isSuccess)
    }

    private fun spec(
        serverUrl: String = "https://api.github.com/v1",
        includeWrite: Boolean = false,
        allowPersonalData: Boolean = false,
        authLocation: String = "header",
        operationParameterLocation: String = "query",
        pathParameterSchema: JSONObject = JSONObject().put("type", "string"),
        includePathParameter: Boolean = true,
        duplicateOperationId: Boolean = false,
        operationPath: String = "/files/{fileId}"
    ): String {
        val securityScheme = when (authLocation) {
            "header", "query", "cookie" -> JSONObject()
                .put("type", "apiKey")
                .put("in", authLocation)
                .put("name", if (authLocation == "header") "X-API-Key" else "api_key")
            else -> JSONObject().put("type", "apiKey").put("in", "header").put("name", "X-API-Key")
        }
        val parameters = JSONArray()
        if (includePathParameter) {
            parameters.put(
                JSONObject()
                    .put("name", "fileId")
                    .put("in", "path")
                    .put("required", true)
                    .put("schema", pathParameterSchema)
            )
        }
        if (operationParameterLocation != "query") {
            parameters.put(
                JSONObject()
                    .put("name", "traceId")
                    .put("in", operationParameterLocation)
                    .put("required", false)
                    .put("schema", JSONObject().put("type", "string"))
            )
        }
        val paths = JSONObject().put(
            operationPath,
            JSONObject()
                .put("parameters", parameters)
                .put("get", JSONObject()
                    .put("operationId", "getFile")
                    .put("summary", "Read a file")
                    .put("responses", JSONObject()))
        )
        if (includeWrite) {
            val bodySchema = JSONObject()
                .put("type", "object")
                .put("properties", JSONObject().put("name", JSONObject().put("type", "string")))
            paths.put(
                "/files",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", if (duplicateOperationId) "getFile" else "createFile")
                        .put("requestBody", JSONObject()
                            .put("required", true)
                            .put("content", JSONObject().put("application/json",
                                JSONObject().put("schema", bodySchema))))
                        .put("responses", JSONObject())
                )
            )
        } else if (duplicateOperationId) {
            paths.put(
                "/other",
                JSONObject().put("get", JSONObject().put("operationId", "getFile"))
            )
        }
        return JSONObject()
            .put("openapi", "3.1.0")
            .put("info", JSONObject()
                .put("title", "Example Files API")
                .put("version", "1.2.0")
                .put("description", "Read owner-selected files."))
            .put("servers", JSONArray().put(JSONObject().put("url", serverUrl)))
            .put("security", JSONArray().put(JSONObject().put("ApiKeyAuth", JSONArray())))
            .put("components", JSONObject().put("securitySchemes",
                JSONObject().put("ApiKeyAuth", securityScheme)))
            .put("paths", paths)
            .toString()
    }

    @Test
    fun dynamicPathParametersMustRemainOneSafeSegmentAfterServerNormalization() {
        listOf(
            ".", "..", "../admin", "file/other", "file\\other",
            "%2e%2e", "%2Fadmin", "%5cadmin", "%252fadmin", "file%00id"
        ).forEach { value ->
            assertFalse(
                "Unsafe path parameter should be rejected: " + value,
                OpenApiPathSafety.isSafeParameterSegment(value)
            )
        }
        assertTrue(OpenApiPathSafety.isSafeParameterSegment("file-123_ABC"))
        assertTrue(OpenApiPathSafety.isSafeParameterSegment("বাংলা-১২৩"))
    }

}
