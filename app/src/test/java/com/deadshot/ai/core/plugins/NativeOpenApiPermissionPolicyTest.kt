package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeOpenApiPermissionPolicyTest {
    private val readOperation = operation("GET")
    private val writeOperation = operation("POST")

    @Test
    fun publicReadUsesOnlyReadScopeEvenWhenManifestAllowsPersonalData() {
        val required = NativeOpenApiPermissionPolicy.requiredForOperation(
            operation = readOperation,
            manifestPermissions = setOf("api.read", "api.write", "api.personal_data"),
            sensitivity = DataSensitivity.PUBLIC
        )
        assertEquals(setOf("api.read"), required)
    }

    @Test
    fun publicWriteRequiresReadAndWriteButNotPersonalDataScope() {
        val required = NativeOpenApiPermissionPolicy.requiredForOperation(
            operation = writeOperation,
            manifestPermissions = setOf("api.read", "api.write", "api.personal_data"),
            sensitivity = DataSensitivity.PUBLIC
        )
        assertEquals(setOf("api.read", "api.write"), required)
    }

    @Test
    fun personalReadRequiresSeparatePersonalDataPermission() {
        val required = NativeOpenApiPermissionPolicy.requiredForOperation(
            operation = readOperation,
            manifestPermissions = setOf("api.read", "api.personal_data"),
            sensitivity = DataSensitivity.PERSONAL
        )
        assertEquals(setOf("api.read", "api.personal_data"), required)
    }

    @Test
    fun personalWriteRequiresAllThreeOwnerApprovedScopes() {
        val required = NativeOpenApiPermissionPolicy.requiredForOperation(
            operation = writeOperation,
            manifestPermissions = setOf("api.read", "api.write", "api.personal_data"),
            sensitivity = DataSensitivity.PERSONAL
        )
        assertEquals(setOf("api.read", "api.write", "api.personal_data"), required)
    }

    @Test
    fun confidentialDataIsRejectedEvenWhenEveryManifestScopeIsPresent() {
        assertFalse(runCatching {
            NativeOpenApiPermissionPolicy.requiredForOperation(
                operation = writeOperation,
                manifestPermissions = setOf("api.read", "api.write", "api.personal_data"),
                sensitivity = DataSensitivity.CONFIDENTIAL
            )
        }.isSuccess)
    }

    @Test
    fun personalReadRequiresPerInvocationOwnerApprovalWhenConnectorHasPersonalScope() {
        assertFalse(
            NativeOpenApiPermissionPolicy.requiresOwnerApproval(
                operation = readOperation,
                manifestPermissions = setOf("api.read")
            )
        )
        assertTrue(
            NativeOpenApiPermissionPolicy.requiresOwnerApproval(
                operation = readOperation,
                manifestPermissions = setOf("api.read", "api.personal_data")
            )
        )
        assertTrue(
            NativeOpenApiPermissionPolicy.requiresOwnerApproval(
                operation = writeOperation,
                manifestPermissions = setOf("api.read", "api.write")
            )
        )
    }

    @Test
    fun missingWriteOrPersonalDataScopeFailsClosed() {
        assertFalse(runCatching {
            NativeOpenApiPermissionPolicy.requiredForOperation(
                operation = writeOperation,
                manifestPermissions = setOf("api.read"),
                sensitivity = DataSensitivity.PUBLIC
            )
        }.isSuccess)

        assertFalse(runCatching {
            NativeOpenApiPermissionPolicy.requiredForOperation(
                operation = readOperation,
                manifestPermissions = setOf("api.read"),
                sensitivity = DataSensitivity.PERSONAL
            )
        }.isSuccess)
    }

    @Test
    fun missingBaseReadScopeFailsClosedForEveryOperation() {
        assertFalse(runCatching {
            NativeOpenApiPermissionPolicy.requiredForOperation(
                operation = readOperation,
                manifestPermissions = setOf("api.write"),
                sensitivity = DataSensitivity.PUBLIC
            )
        }.isSuccess)
    }

    private fun operation(method: String) = NativeOpenApiOperation(
        toolId = "api.example." + method.lowercase(),
        operationId = "example" + method,
        method = method,
        path = "/example",
        summary = "Example",
        description = "",
        parameters = emptyList(),
        bodyAllowed = method == "POST",
        bodyRequired = false
    )
}
