package com.deadshot.ai.core.security

import com.deadshot.ai.core.domain.ActionKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerAutonomyPolicyTest {
    @Test fun standingGrantNeverAuthorizesPublishingWithoutPerOperationApproval() {
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.PUBLISH_CONTENT,
                "Publish the approved video to the already connected channel.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun remoteRepositoryMutationsRequireFreshApprovalDespiteStandingGrant() {
        listOf(
            "GITHUB_ACTION: CREATE_BRANCH",
            "GITHUB_ACTION: WRITE_FILE",
            "GITHUB_ACTION: CREATE_ISSUE",
            "GITHUB_ACTION: CREATE_PULL_REQUEST"
        ).forEach { context ->
            assertTrue(
                context,
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.EDIT_LOCAL_DRAFT,
                    context,
                    standingAuthorityEnabled = true
                )
            )
            assertFalse(
                context,
                OwnerAutonomyPolicy.mayUseStandingAuthority(
                    ActionKind.EDIT_LOCAL_DRAFT,
                    context,
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun standingGrantOnlyDelegatesRoutineReversibleActions() {
        assertTrue(
            OwnerAutonomyPolicy.mayUseStandingAuthority(
                ActionKind.CREATE_LOCAL_DRAFT,
                "Create a local draft in the private notes folder.",
                standingAuthorityEnabled = true
            )
        )
        listOf(
            ActionKind.PUBLISH_CONTENT,
            ActionKind.SEND_MESSAGE,
            ActionKind.CHANGE_ACCOUNT_SECURITY,
            ActionKind.SHARE_PRIVATE_DATA,
            ActionKind.DELETE_OR_OVERWRITE_DATA,
            ActionKind.GRANT_PERMISSION
        ).forEach { kind ->
            assertFalse(
                "Standing authority must not cover $kind",
                OwnerAutonomyPolicy.mayUseStandingAuthority(
                    kind,
                    "Perform the requested operation.",
                    standingAuthorityEnabled = true
                )
            )
            assertTrue(
                "Explicit owner approval must be retained for $kind",
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    kind,
                    "Perform the requested operation.",
                    standingAuthorityEnabled = true
                )
            )
        }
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
        listOf(
            "Schedule this local status check for tomorrow.",
            "এই local backup audit কাজটি শিডিউল কর আগামীকাল সকাল ৯টায়।"
        ).forEach { command ->
            assertFalse(
                command,
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.CREATE_LOCAL_DRAFT,
                    command,
                    standingAuthorityEnabled = true
                )
            )
        }
    }


    @Test fun bengaliMoneyTransferWithAmountAlwaysRequiresApproval() {
        val commands = listOf(
            "নগদে ৫০০ টাকা পাঠাও।",
            "বিকাশে ১০০০ টাকা ট্রান্সফার করে দাও।",
            "Send 500 taka to this account.",
            "Transfer ৳1,250 now."
        )
        commands.forEach { command ->
            assertTrue(
                command,
                OwnerAutonomyPolicy.isFinancialOperation(
                    ActionKind.CREATE_LOCAL_DRAFT,
                    command
                )
            )
            assertTrue(
                command,
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.CREATE_LOCAL_DRAFT,
                    command,
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun purchaseTransferActionKindCannotUseStandingAuthority() {
        listOf(
            ActionKind.PURCHASE_OR_TRANSFER,
            ActionKind.UNKNOWN
        ).forEach { action ->
            assertTrue(
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    action,
                    "A task with no financial detail.",
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun mcpFinancialArgumentsCannotUseStandingAuthority() {
        val financialCalls = listOf(
            "MCP_TOOL_NAME: transfer\nMCP_ARGUMENTS_JSON: {\"amount\":500,\"currency\":\"BDT\"}",
            "MCP_TOOL_NAME: adjustBalance\nMCP_ARGUMENTS_JSON: {\"wallet\":\"main\",\"amount\":20}",
            "MCP_TOOL_NAME: checkout\nMCP_ARGUMENTS_JSON: {\"price\":\"৳500\"}"
        )
        financialCalls.forEach { call ->
            assertTrue(
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.MCP_TOOL_CALL,
                    call,
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun explicitMcpPaymentToolNamesAlwaysRequireApproval() {
        listOf(
            "MCP_TOOL_NAME: createPaymentIntent",
            "MCP_TOOL_NAME: charge",
            "MCP_TOOL_NAME: payout"
        ).forEach { instruction ->
            assertTrue(
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.MCP_TOOL_CALL,
                    instruction,
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun mcpFileMovementDoesNotBecomeFinancialOnlyBecauseItUsesTransferWord() {
        assertFalse(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.MCP_TOOL_CALL,
                "MCP_TOOL_NAME: transferFile\nMCP_ARGUMENTS_JSON: {\"source\":\"report.pdf\",\"destination\":\"archive/report.pdf\"}",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun normalMessagesAndFileTransfersAreNotMistakenForPayments() {
        listOf(
            "Send an email to my colleague.",
            "Transfer the PDF from Downloads to the project folder.",
            "Move this video to the archive."
        ).forEach { command ->
            assertFalse(
                command,
                OwnerAutonomyPolicy.isFinancialOperation(
                    ActionKind.CREATE_LOCAL_DRAFT,
                    command
                )
            )
        }
        assertTrue(
            "Sending an email remains a sensitive external action requiring per-operation approval.",
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.SEND_MESSAGE,
                "Send an email to my colleague.",
                standingAuthorityEnabled = true
            )
        )
    }

    @Test fun bankTransferAndCurrencyAmountRemainFinancial() {
        listOf(
            "Make a bank transfer to the supplier.",
            "Transfer ৳1,250 to my bank.",
            "Send $50 to the account."
        ).forEach { command ->
            assertTrue(
                command,
                OwnerAutonomyPolicy.requiresOwnerApproval(
                    ActionKind.CREATE_LOCAL_DRAFT,
                    command,
                    standingAuthorityEnabled = true
                )
            )
        }
    }

    @Test fun negatedPaymentDoesNotBecomeAnExecutedPayment() {
        assertFalse(
            OwnerAutonomyPolicy.isFinancialOperation(
                ActionKind.CREATE_LOCAL_DRAFT,
                "Do not pay the bill; only prepare a reminder."
            )
        )
    }

    @Test fun firstInstallStandingAuthorityDefaultsToOffUntilOwnerOptsIn() {
        assertFalse(OwnerAutonomyGrantStore.DEFAULT_ENABLED)
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.PUBLISH_CONTENT,
                "Publish the approved video.",
                standingAuthorityEnabled = OwnerAutonomyGrantStore.DEFAULT_ENABLED
            )
        )
        assertTrue(
            OwnerAutonomyPolicy.requiresOwnerApproval(
                ActionKind.SEND_MESSAGE,
                "Send the approved message.",
                standingAuthorityEnabled = OwnerAutonomyGrantStore.DEFAULT_ENABLED
            )
        )
    }
}
