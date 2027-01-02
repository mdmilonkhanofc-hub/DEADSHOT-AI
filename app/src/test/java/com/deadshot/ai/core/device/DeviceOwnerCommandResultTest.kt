package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceOwnerCommandResultTest {
    @Test
    fun acceptedNavigationIsNotReportedAsVerifiedWithoutPostconditionEvidence() {
        val result = DeviceOwnerCommandResult(
            message = "Android accepted the HOME request.",
            acceptedByAndroid = true
        )
        assertEquals(DeviceOwnerActionVerification.ACCEPTED_UNVERIFIED, result.verification)
        assertFalse(result.postconditionObserved)
    }

    @Test
    fun failedAndroidRequestCannotBeMarkedAsVerified() {
        val result = DeviceOwnerCommandResult(
            message = "Accessibility is not enabled.",
            acceptedByAndroid = false
        )
        assertEquals(DeviceOwnerActionVerification.NOT_ACCEPTED, result.verification)
        assertFalse(result.postconditionObserved)
        assertFalse(runCatching {
            DeviceOwnerCommandResult(
                message = "misleading",
                acceptedByAndroid = false,
                verification = DeviceOwnerActionVerification.POSTCONDITION_OBSERVED,
                verificationEvidence = "not observed"
            )
        }.isSuccess)
    }

    @Test
    fun screenObservationRequiresEvidenceAndIsDistinctFromActionAcceptance() {
        val observed = DeviceOwnerCommandResult(
            message = "Current screen content",
            acceptedByAndroid = true,
            verification = DeviceOwnerActionVerification.POSTCONDITION_OBSERVED,
            verificationEvidence = "MediaProjection snapshot"
        )
        assertTrue(observed.postconditionObserved)
        assertEquals(DeviceOwnerActionVerification.POSTCONDITION_OBSERVED, observed.verification)
        assertFalse(runCatching {
            DeviceOwnerCommandResult(
                message = "invalid",
                acceptedByAndroid = true,
                verification = DeviceOwnerActionVerification.POSTCONDITION_OBSERVED
            )
        }.isSuccess)
    }
}
