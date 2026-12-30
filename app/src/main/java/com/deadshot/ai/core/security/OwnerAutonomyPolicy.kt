package com.deadshot.ai.core.security

import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.domain.ActionRisk
import com.deadshot.ai.core.domain.ActionRiskPolicy

/**
 * Standing authority is a narrow convenience for routine, reversible work.
 * Publishing, messaging, account/security, sharing, permissions, payments,
 * destructive operations and unknown actions still require a fresh approval
 * bound to the exact operation payload and target.
 */
object OwnerAutonomyPolicy {
    fun isFinancialOperation(actionKind: ActionKind, semanticContext: String): Boolean =
        ActionRiskPolicy.isFinancialOperation(actionKind, semanticContext)

    fun requiresOwnerApproval(
        actionKind: ActionKind,
        semanticContext: String,
        standingAuthorityEnabled: Boolean
    ): Boolean {
        // The grant is deliberately not consulted here: it cannot downgrade the
        // action's intrinsic risk. It may only satisfy an adapter-specific gate
        // after the host has established this action is routine and reversible.
        if (isFinancialOperation(actionKind, semanticContext)) return true
        return ActionRiskPolicy.decision(actionKind, semanticContext).required
    }

    fun mayUseStandingAuthority(
        actionKind: ActionKind,
        semanticContext: String,
        standingAuthorityEnabled: Boolean
    ): Boolean {
        if (!standingAuthorityEnabled || isFinancialOperation(actionKind, semanticContext)) return false
        val decision = ActionRiskPolicy.decision(actionKind, semanticContext)
        return !decision.required && decision.risk == ActionRisk.ROUTINE_REVERSIBLE
    }
}
