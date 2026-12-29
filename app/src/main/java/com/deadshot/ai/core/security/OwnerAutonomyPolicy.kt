package com.deadshot.ai.core.security

import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.domain.ActionRiskPolicy

/** Owner standing delegation may authorize known, supported non-payment actions only. */
object OwnerAutonomyPolicy {
    fun isFinancialOperation(actionKind: ActionKind, semanticContext: String): Boolean =
        ActionRiskPolicy.isFinancialOperation(actionKind, semanticContext)

    fun requiresOwnerApproval(
        actionKind: ActionKind,
        semanticContext: String,
        standingAuthorityEnabled: Boolean
    ): Boolean = when {
        isFinancialOperation(actionKind, semanticContext) -> true
        actionKind == ActionKind.UNKNOWN -> true
        standingAuthorityEnabled -> false
        else -> ActionRiskPolicy.decision(actionKind, semanticContext).required
    }

    fun mayUseStandingAuthority(
        actionKind: ActionKind,
        semanticContext: String,
        standingAuthorityEnabled: Boolean
    ): Boolean = standingAuthorityEnabled &&
        actionKind != ActionKind.UNKNOWN &&
        !isFinancialOperation(actionKind, semanticContext)
}
