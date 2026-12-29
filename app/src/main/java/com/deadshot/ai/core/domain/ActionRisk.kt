package com.deadshot.ai.core.domain

enum class ActionRisk { ROUTINE_REVERSIBLE, SENSITIVE_EXTERNAL, DESTRUCTIVE_OR_IRREVERSIBLE, UNKNOWN }

enum class ActionKind {
    OPEN_APP, NAVIGATE_UI, SCROLL_OR_SEARCH, CREATE_LOCAL_DRAFT, EDIT_LOCAL_DRAFT, READ_LOCAL_FILE,
    SEND_MESSAGE, PUBLISH_CONTENT, PURCHASE_OR_TRANSFER, CHANGE_ACCOUNT_SECURITY,
    SHARE_PRIVATE_DATA, DELETE_OR_OVERWRITE_DATA, INSTALL_CODE_OR_APP, GRANT_PERMISSION, MCP_TOOL_CALL, UNKNOWN
}

data class ApprovalDecision(val required: Boolean, val risk: ActionRisk, val reason: String)

object ActionRiskPolicy {
    fun classify(kind: ActionKind): ActionRisk = when (kind) {
        ActionKind.OPEN_APP, ActionKind.NAVIGATE_UI, ActionKind.SCROLL_OR_SEARCH,
        ActionKind.CREATE_LOCAL_DRAFT, ActionKind.EDIT_LOCAL_DRAFT, ActionKind.READ_LOCAL_FILE,
        ActionKind.MCP_TOOL_CALL ->
            ActionRisk.ROUTINE_REVERSIBLE
        ActionKind.SEND_MESSAGE, ActionKind.PUBLISH_CONTENT, ActionKind.PURCHASE_OR_TRANSFER,
        ActionKind.CHANGE_ACCOUNT_SECURITY, ActionKind.SHARE_PRIVATE_DATA, ActionKind.GRANT_PERMISSION ->
            ActionRisk.SENSITIVE_EXTERNAL
        ActionKind.DELETE_OR_OVERWRITE_DATA, ActionKind.INSTALL_CODE_OR_APP ->
            ActionRisk.DESTRUCTIVE_OR_IRREVERSIBLE
        ActionKind.UNKNOWN -> ActionRisk.UNKNOWN
    }

    fun decision(kind: ActionKind): ApprovalDecision = when (val risk = classify(kind)) {
        ActionRisk.ROUTINE_REVERSIBLE ->
            ApprovalDecision(false, risk, "Routine reversible action; only within already granted permissions.")
        ActionRisk.SENSITIVE_EXTERNAL ->
            ApprovalDecision(true, risk, "Owner approval required before a sensitive or external action.")
        ActionRisk.DESTRUCTIVE_OR_IRREVERSIBLE ->
            ApprovalDecision(true, risk, "Explicit owner approval required before a destructive or irreversible action.")
        ActionRisk.UNKNOWN ->
            ApprovalDecision(true, risk, "Unknown actions fail closed and require owner review.")
    }

    /**
     * Host-side semantic backstop: a model-selected routine enum must not
     * downgrade a clearly requested publishing, payment, account or delete action.
     * The model's prose and risk label are advisory; this policy is authoritative.
     */
    fun decision(kind: ActionKind, semanticContext: String): ApprovalDecision {
        val declared = decision(kind)
        if (declared.required) return declared

        val normalized = semanticContext.lowercase()
        // Remove only the specifically negated operation. A separate positive
        // publish/delete action elsewhere in the same command must still be gated.
        val activeIntent = normalized
            .replace(NEGATED_INTENT, " ")
            .replace(BENGALI_NEGATED_INTENT, " ")
        val destructive = DESTRUCTIVE_INTENT.containsMatchIn(activeIntent) ||
            BENGALI_DESTRUCTIVE_INTENT.containsMatchIn(activeIntent)
        val sensitive = SENSITIVE_INTENT.containsMatchIn(activeIntent) ||
            BENGALI_SENSITIVE_INTENT.containsMatchIn(activeIntent)
        if (!destructive && !sensitive) return declared

        return if (destructive) {
            ApprovalDecision(
                true,
                ActionRisk.DESTRUCTIVE_OR_IRREVERSIBLE,
                "The host detected a destructive or irreversible operation in the owner command/step. Explicit approval is required."
            )
        } else {
            ApprovalDecision(
                true,
                ActionRisk.SENSITIVE_EXTERNAL,
                "The host detected a sensitive external operation in the owner command/step. Explicit approval is required."
            )
        }
    }

    private val SENSITIVE_INTENT = Regex(
        """\b(publish(?:ed|ing)?|post(?:ed|ing)?|upload(?:ed|ing)?|schedule(?:d|ing)?|pay(?:ment)?|purchase(?:d)?|buy|transfer|send|share|grant|revoke|refund|reply to comment|change account|change password)\b"""
    )
    private val DESTRUCTIVE_INTENT = Regex(
        """\b(delete|deleted|deleting|remove|removed|erase|erased|overwrite|overwritten|uninstall|permanently delete)\b"""
    )
    private val NEGATED_INTENT = Regex(
        """\b(do not|don't|dont|never|without|not to|avoid)\s+(?:[a-z]+\s+){0,3}(?:publish|post|upload|schedule|pay|purchase|buy|transfer|send|share|grant|revoke|delete|remove|erase|overwrite)\b"""
    )
    private val BENGALI_SENSITIVE_INTENT = Regex(
        """(?:পাবলিশ|প্রকাশ কর|আপলোড|পোস্ট কর|শিডিউল কর|পেমেন্ট|পে কর|কিনে ফেল|ট্রান্সফার|টাকা পাঠা|পাঠিয়ে দাও|পাঠিয়ে দাও|শেয়ার|শেয়ার|কমেন্টের উত্তর|পাসওয়ার্ড বদল|পাসওয়ার্ড বদল|অ্যাকাউন্ট সেটিংস বদল|অনুমতি দাও)"""
    )
    private val BENGALI_DESTRUCTIVE_INTENT = Regex(
        """(?:ডিলিট|মুছে ফেল|মুছে দাও|স্থায়ীভাবে মুছে|স্থায়ীভাবে মুছে|ওভাররাইট|আনইনস্টল)"""
    )
    private val BENGALI_NEGATED_INTENT = Regex(
        """(?:(?:করবে না|করবেন না|করো না|কোরো না|করার দরকার নেই|দিও না|দেবেন না|পাঠাবে না|পাঠাবেন না).{0,32}(?:পাবলিশ|প্রকাশ|আপলোড|ডিলিট|মুছে|পেমেন্ট|ট্রান্সফার|শেয়ার|শেয়ার|পাঠা)|(?:পাবলিশ|প্রকাশ|আপলোড|ডিলিট|মুছে|পেমেন্ট|ট্রান্সফার|শেয়ার|শেয়ার|পাঠা).{0,24}(?:করবে না|করবেন না|করো না|কোরো না|করার দরকার নেই|দিও না|দেবেন না|পাঠাবে না|পাঠাবেন না))"""
    )
}
