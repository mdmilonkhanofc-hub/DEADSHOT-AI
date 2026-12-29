package com.deadshot.ai.core.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionRiskPolicyTest {
    @Test
    fun routineReversibleTasksDoNotRequireOwnerConfirmation() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "Create a private local note from the owner's text."
        )
        assertFalse(decision.required)
        assertTrue(decision.risk == ActionRisk.ROUTINE_REVERSIBLE)
    }

    @Test
    fun semanticPublishIntentCannotBeDowngradedToLocalDraft() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "OWNER COMMAND: Publish this approved video to YouTube. STEP: upload and publish."
        )
        assertTrue(decision.required)
        assertTrue(decision.risk == ActionRisk.SENSITIVE_EXTERNAL)
    }

    @Test
    fun semanticDeleteIntentRequiresOwnerConfirmation() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.EDIT_LOCAL_DRAFT,
            "Delete the old project permanently."
        )
        assertTrue(decision.required)
        assertTrue(decision.risk == ActionRisk.DESTRUCTIVE_OR_IRREVERSIBLE)
    }

    @Test
    fun explicitlyNegatedPublishDoesNotTriggerApprovalByItself() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "Do not publish this video yet. Prepare the private draft only."
        )
        assertFalse(decision.required)
    }

    @Test
    fun negatedPublishDoesNotHideSeparatePositiveDeleteIntent() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "Do not publish this video yet, but delete the obsolete draft."
        )
        assertTrue(decision.required)
        assertTrue(decision.risk == ActionRisk.DESTRUCTIVE_OR_IRREVERSIBLE)
    }

    @Test
    fun bengaliPublishAndPaymentIntentsAreSensitive() {
        val publish = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "ভিডিওটি ইউটিউবে আপলোড করে পাবলিশ করো।"
        )
        val payment = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "এই অর্ডারের পেমেন্ট করে দাও।"
        )
        assertTrue(publish.required)
        assertTrue(payment.required)
    }
    @Test
    fun bengaliNegatedPublishDoesNotRequireApproval() {
        val decision = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "ভিডিওটি এখন পাবলিশ করো না, শুধু draft তৈরি করো।"
        )
        assertFalse(decision.required)
    }

    @Test
    fun bengaliDeleteAndTransferRequireApproval() {
        val delete = ActionRiskPolicy.decision(
            ActionKind.EDIT_LOCAL_DRAFT,
            "পুরোনো ফাইলটি স্থায়ীভাবে মুছে ফেলো।"
        )
        val transfer = ActionRiskPolicy.decision(
            ActionKind.CREATE_LOCAL_DRAFT,
            "অ্যাকাউন্টে টাকা ট্রান্সফার করো।"
        )
        assertTrue(delete.required)
        assertTrue(transfer.required)
    }

}
