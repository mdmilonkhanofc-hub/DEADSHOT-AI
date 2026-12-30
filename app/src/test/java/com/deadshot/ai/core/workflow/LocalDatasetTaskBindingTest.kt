package com.deadshot.ai.core.workflow

import com.deadshot.ai.core.domain.ActionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDatasetTaskBindingTest {
    @Test fun redactsDatasetFromPlannerAndOwnerContextThenAttachesOnlyToLocalStep() {
        val csv = "name,amount\nalpha,10\nbeta,20"
        val prepared = PreparedLocalDatasetCommand.prepare(
            "Please analyse this file.\nDATA_FORMAT: CSV\nDATA_BEGIN:\n" + csv + "\nDATA_END"
        )
        assertFalse(prepared.plannerSafeCommand.contains(csv))
        assertFalse(prepared.hostSafeCommandContext.contains(csv))
        assertTrue(prepared.plannerSafeCommand.contains("LOCAL DATASET REDACTED"))

        val plan = WorkflowPlan(
            id = "dataset-flow",
            title = "Analyse supplied data",
            steps = listOf(
                WorkflowStepSpec("analyse", "advanced_data_analysis_engine", "DATA_FORMAT: CSV", actionKind = ActionKind.CREATE_LOCAL_DRAFT),
                WorkflowStepSpec("write", "documentary_scriptwriter", "Write a summary", dependsOn = listOf("analyse"))
            )
        )
        val bound = prepared.bind(plan)
        assertTrue(bound.steps.first().instruction.contains(csv))
        assertFalse(bound.steps.last().instruction.contains(csv))
        assertEquals(plan.steps.map { it.id }, bound.steps.map { it.id })
    }

    @Test fun rejectsMalformedRepeatedAndOversizedDatasetMarkersBeforePlanning() {
        assertTrue(runCatching {
            PreparedLocalDatasetCommand.prepare("DATA_BEGIN:\nmissing end marker")
        }.isFailure)
        assertTrue(runCatching {
            PreparedLocalDatasetCommand.prepare("DATA_BEGIN:\na\nDATA_END\nDATA_BEGIN:\nb\nDATA_END")
        }.isFailure)
        assertTrue(runCatching {
            PreparedLocalDatasetCommand.prepare("DATA_BEGIN:\n" + "x".repeat(2_000_001) + "\nDATA_END")
        }.isFailure)
        assertTrue(runCatching {
            PreparedLocalDatasetCommand.prepare(
                "DATA_FORMAT: CSV\nDATA_FORMAT: SQL\nDATA_BEGIN:\na,b\n1,2\nDATA_END"
            )
        }.isFailure)
    }

    @Test fun nonDatasetCommandsRemainUnchanged() {
        val command = "Make a project plan without any CSV data."
        val prepared = PreparedLocalDatasetCommand.prepare(command)
        assertEquals(command, prepared.plannerSafeCommand)
        assertEquals(command, prepared.hostSafeCommandContext)
    }
}
