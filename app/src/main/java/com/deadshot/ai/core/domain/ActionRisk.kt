package com.deadshot.ai.core.domain

enum class ActionRisk { ROUTINE_REVERSIBLE, SENSITIVE_EXTERNAL, DESTRUCTIVE_OR_IRREVERSIBLE, UNKNOWN }

enum class ActionKind {
    OPEN_APP, NAVIGATE_UI, SCROLL_OR_SEARCH, CREATE_LOCAL_DRAFT, EDIT_LOCAL_DRAFT, READ_LOCAL_FILE,
    SEND_MESSAGE, PUBLISH_CONTENT, PURCHASE_OR_TRANSFER, CHANGE_ACCOUNT_SECURITY,
    SHARE_PRIVATE_DATA, DELETE_OR_OVERWRITE_DATA, INSTALL_CODE_OR_APP, GRANT_PERMISSION, MCP_TOOL_CALL, UNKNOWN
}

data class ApprovalDecision(val required: Boolean, val risk: ActionRisk, val reason: String)

object ActionRiskPolicy {
    /**
     * Financial execution is an invariant: a standing autonomy grant can never
     * authorize a purchase, payment, transfer, withdrawal, donation or refund.
     */
    fun isFinancialOperation(kind: ActionKind, semanticContext: String): Boolean {
        if (kind == ActionKind.PURCHASE_OR_TRANSFER) return true
        val activeIntent = semanticContext.lowercase()
            .replace(NEGATED_FINANCIAL_INTENT, " ")
            .replace(BENGALI_NEGATED_INTENT, " ")
        val reminderOnly = PAYMENT_REMINDER_INTENT.containsMatchIn(activeIntent) &&
            !IMMEDIATE_PAYMENT_INTENT.containsMatchIn(activeIntent)
        if (reminderOnly) return false
        val explicitPaymentExecution = EXPLICIT_PAYMENT_EXECUTION.containsMatchIn(activeIntent) ||
            BENGALI_EXPLICIT_PAYMENT_EXECUTION.containsMatchIn(activeIntent)
        val informationalContext = INFORMATIONAL_FINANCIAL_CONTEXT.containsMatchIn(activeIntent) ||
            BENGALI_INFORMATIONAL_FINANCIAL_CONTEXT.containsMatchIn(activeIntent)
        val uiPaymentSurface = kind in setOf(ActionKind.NAVIGATE_UI, ActionKind.EDIT_LOCAL_DRAFT) &&
            UI_PAYMENT_SURFACE.containsMatchIn(activeIntent)
        if (informationalContext && !explicitPaymentExecution &&
            kind != ActionKind.MCP_TOOL_CALL && !uiPaymentSurface
        ) {
            return false
        }
        val paymentVerb = PAYMENT_INTENT.containsMatchIn(activeIntent) ||
            BENGALI_PAYMENT_INTENT.containsMatchIn(activeIntent) ||
            MONEY_AMOUNT_ACTION.containsMatchIn(activeIntent)
        val moneyTransfer = MONEY_TRANSFER_INTENT.containsMatchIn(activeIntent)
        val connectorFinancialPayload = kind == ActionKind.MCP_TOOL_CALL &&
            (MCP_FINANCIAL_FIELD_TRANSFER.containsMatchIn(activeIntent) ||
                MCP_PAYMENT_TOOL_NAME.containsMatchIn(activeIntent))
        return paymentVerb || moneyTransfer || connectorFinancialPayload
    }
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
        """\b(publish(?:ed|ing)?|post(?:ed|ing)?|upload(?:ed|ing)?|pay(?:ment)?|purchase(?:d)?|buy|transfer|send|share|grant|revoke|refund|reply to comment|change account|change password|create[_ ]branch|write[_ ]file|create[_ ]issue|create[_ ]pull[_ ]request|commit(?:ted|ting)?|push(?:ed|ing)?)\b"""
    )
    private val DESTRUCTIVE_INTENT = Regex(
        """\b(delete|deleted|deleting|remove|removed|erase|erased|overwrite|overwritten|uninstall|permanently delete)\b"""
    )
    private val NEGATED_INTENT = Regex(
        """\b(do not|don't|dont|never|without|not to|avoid)\s+(?:[a-z]+\s+){0,3}(?:publish|post|upload|schedule|pay|purchase|buy|transfer|send|share|grant|revoke|delete|remove|erase|overwrite)\b"""
    )
    private val BENGALI_SENSITIVE_INTENT = Regex(
        """(?:পাবলিশ|প্রকাশ কর|আপলোড|পোস্ট কর|পেমেন্ট|পে কর|কিনে ফেল|ট্রান্সফার|টাকা পাঠা|পাঠিয়ে দাও|পাঠিয়ে দাও|শেয়ার|শেয়ার|কমেন্টের উত্তর|পাসওয়ার্ড বদল|পাসওয়ার্ড বদল|অ্যাকাউন্ট সেটিংস বদল|অনুমতি দাও)"""
    )
    private val BENGALI_DESTRUCTIVE_INTENT = Regex(
        """(?:ডিলিট|মুছে ফেল|মুছে দাও|স্থায়ীভাবে মুছে|স্থায়ীভাবে মুছে|ওভাররাইট|আনইনস্টল)"""
    )
    private val BENGALI_NEGATED_INTENT = Regex(
        """(?:(?:করবে না|করবেন না|করো না|কোরো না|করার দরকার নেই|দিও না|দেবেন না|পাঠাবে না|পাঠাবেন না).{0,32}(?:পাবলিশ|প্রকাশ|আপলোড|ডিলিট|মুছে|পেমেন্ট|ট্রান্সফার|শেয়ার|শেয়ার|পাঠা)|(?:পাবলিশ|প্রকাশ|আপলোড|ডিলিট|মুছে|পেমেন্ট|ট্রান্সফার|শেয়ার|শেয়ার|পাঠা).{0,24}(?:করবে না|করবেন না|করো না|কোরো না|করার দরকার নেই|দিও না|দেবেন না|পাঠাবে না|পাঠাবেন না))"""
    )
    private val EXPLICIT_PAYMENT_EXECUTION = Regex(
        """(?i)\b(pay|purchase|buy|checkout|withdraw|deposit|donate|refund|subscribe|autopay)\b.{0,60}\b(now|bill|invoice|order|item|subscription|money|funds|bank|account)\b|\b(make|complete|process|execute|submit)\s+(?:a\s+)?payment\b|\b(send|transfer)\s+\\$?[0-9]+"""
    )
    private val UI_PAYMENT_SURFACE = Regex(
        """(?i)\b(payment|checkout|billing|invoice|order total|card details|bank transfer|wallet|pay now|refund)\b|(?:পেমেন্ট|চেকআউট|বিল পরিশোধ|কার্ড নম্বর|অর্ডার টোটাল|বিকাশ|নগদ|রকেট)"""
    )
    private val INFORMATIONAL_FINANCIAL_CONTEXT = Regex(
        """(?i)\b(search|research|read|explain|summarize|summary|describe|review|compare|analyze|analyse|find|look up|what is|how to|policy|guide|article|documentation|manual)\b"""
    )
    private val BENGALI_EXPLICIT_PAYMENT_EXECUTION = Regex(
        """(?:পেমেন্ট.{0,24}(?:কর|দাও|দিন|করে|করো)|পরিশোধ.{0,24}(?:কর|দাও|দিন)|টাকা পাঠাও|টাকা পাঠিয়ে দাও|টাকা পাঠিয়ে দাও|ট্রান্সফার কর|কিনে ফেল|কেনাকাটা কর|বিল.{0,24}(?:দিয়ে|দিয়ে) দাও|রিচার্জ কর|রিফান্ড দাও|সাবস্ক্রিপশন চালু কর)"""
    )
    private val BENGALI_INFORMATIONAL_FINANCIAL_CONTEXT = Regex(
        """(?:খুঁজে দেখ|সারাংশ|সংক্ষেপ|ব্যাখ্যা|পড়ে শোন|পড়ে শোন|রিভিউ|তুলনা|বিশ্লেষণ|নীতি|গাইড|ডকুমেন্টেশন|কীভাবে|কেন)"""
    )
    private val PAYMENT_INTENT = Regex(
        """\b(pay(?:ment)?|purchase(?:d)?|buy|checkout|withdraw(?:al)?|deposit|donat(?:e|ion)|subscription|renew(?:al)?|billing|bill payment|invoice|refund|autopay|settle (?:the )?(?:bill|invoice|payment))\b"""
    )
    private val MONEY_TRANSFER_INTENT = Regex(
        """\b(bank|wire|money|funds)\s+transfer\b|\btransfer\s+(?:money|funds|to (?:a )?(?:bank|account)|to my bank)\b|\b(send|wire)\s+(?:money|funds)\b"""
    )
    private val BENGALI_PAYMENT_INTENT = Regex(
        """(?:পেমেন্ট|পে কর|পরিশোধ|টাকা পাঠ|টাকা ট্রান্সফার|টাকা তুল|উত্তোলন|জমা দাও|কিনে ফেল|কেনাকাটা কর|সাবস্ক্রিপশন|রিচার্জ|বিল পরিশোধ|বিলটা? (?:দিয়ে|দিয়ে) দাও|বিদ্যুৎ বিল (?:দিয়ে|দিয়ে) দাও|রিফান্ড|দান কর|অনুদান|অর্ডার কর|বিকাশ.{0,32}(?:পাঠা|ট্রান্সফার|পেমেন্ট)|নগদ.{0,32}(?:পাঠা|ট্রান্সফার|পেমেন্ট)|রকেট.{0,32}(?:পাঠা|ট্রান্সফার|পেমেন্ট))"""
    )
    private val NEGATED_FINANCIAL_INTENT = Regex(
        """\b(do not|don't|dont|never|without|not to|avoid)\s+(?:[a-z]+\s+){0,3}(?:pay(?:ment)?|purchase|buy|transfer|withdraw|deposit|donate|checkout|refund|send money)\b"""
    )
    private val MCP_PAYMENT_TOOL_NAME = Regex(
        """(?i)\b(pay|payment|purchase|checkout|charge|payout|refund|withdraw|deposit|banktransfer|wallettransfer|createpaymentintent|adjustbalance|setbalance|updatebalance|creditbalance|debitbalance)\b"""
    )
    private val MCP_FINANCIAL_FIELD_TRANSFER = Regex(
        """(?i)\b(transfer|send|move|withdraw|deposit|charge|purchase|pay)\b.{0,120}\b(amount|currency|wallet|bank|balance|account balance|payment|invoice|price)\b|\b(amount|currency|wallet|bank|balance|account balance|payment|invoice|price)\b.{0,120}\b(transfer|send|move|withdraw|deposit|charge|purchase|pay)\b|(?:৳|\b(?:bdt|usd|taka)\b|টাকা|বিকাশ|নগদ|রকেট)"""
    )
    private val MONEY_AMOUNT_ACTION = Regex(
        """\b(send|transfer|wire|pay|purchase|buy|deposit|withdraw|donate|refund)\b.{0,48}(?:[$৳€£]\s?\d|\b\d+(?:[,.]\d{1,2})?\s?(?:bdt|taka|tk)\b)|(?:[০-৯0-9][০-৯0-9,.\s]{0,12}\s?(?:টাকা|taka|tk|bdt).{0,28}(?:পাঠা|পাঠাও|ট্রান্সফার|দাও|দিয়ে দাও|দিয়ে দাও|পরিশোধ))|(?:(?:পাঠা|পাঠাও|ট্রান্সফার|পরিশোধ).{0,28}[০-৯0-9][০-৯0-9,.\s]{0,12}\s?(?:টাকা|taka|tk|bdt))"""
    )
    private val PAYMENT_REMINDER_INTENT = Regex(
        """\b(remind me to|set a reminder to|reminder to|notify me before|alert me before)\b"""
    )
    private val IMMEDIATE_PAYMENT_INTENT = Regex(
        """\b(pay now|pay it|make the payment|execute the payment|send money|transfer now|autopay|auto-pay)\b|(?:এখনই পেমেন্ট|পেমেন্ট কর|টাকা পাঠা|ট্রান্সফার কর|পরিশোধ কর)"""
    )

}
