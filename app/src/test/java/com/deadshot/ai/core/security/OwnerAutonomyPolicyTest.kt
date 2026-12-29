package com.deadshot.ai.core.security

import com.deadshot.ai.core.domain.ActionKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerAutonomyPolicyTest {
    @Test fun standingGrantAllowsKnownNonPaymentPublishing() {
        assertFalse(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.PUBLISH_CONTENT,
                "Publish the approved video to the already connected channel.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun paymentAlwaysRequiresApprovalEvenWhenStandingGrantIsEnabled() {
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.CREATE_LOCAL_DRAFT,
                "এই অর্ডারের পেমেন্ট করে দাও।",
                standingAuthorityEnabled = true
            )
        )
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.PURCHASE_OR_TRANSFER,
                "Run the operation.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun unknownActionsNeverUseStandingAuthority() {
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.UNKNOWN,
                "Perform an unspecified operation.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun knownSensitiveActionsStillRequireApprovalWithoutStandingGrant() {
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.SEND_MESSAGE,
                "Send this message.",
                standingAuthorityEnabled = false
            )
        )
    }

    @Test fun nonPaymentScheduledWorkCanRunUnderStandingAuthority() {
        assertFalse(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.CREATE_LOCAL_DRAFT,
                "Schedule this local status check for tomorrow.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun negatedPaymentDoesNotBecomeAnExecutedPayment() {
        assertFalse(
            OwnerAutonomyPolicy.isFinancialOperation(
                ActionKind.CREATE_LOCAL_DRAFT,
                "Do not pay the bill; only prepare a reminder."
            )
        )
    }
}
