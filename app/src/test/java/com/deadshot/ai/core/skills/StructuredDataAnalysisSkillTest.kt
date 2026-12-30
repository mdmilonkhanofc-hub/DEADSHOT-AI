package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredDataAnalysisSkillTest {
    private val skill = StructuredDataAnalysisSkill(
        ProfessionalSkillCatalog.find("advanced_data_analysis_engine")!!
    )

    @Test fun calculatesNumericAndCategoricalSummariesLocally() = runBlocking {
        val csv = "segment,amount,count\nnorth,10,1\nsouth,20,2\nnorth,30,3"
        val report = skill.execute(task(csv)).getOrThrow()
        assertTrue(report.contains("Rows: 3"))
        assertTrue(report.contains("Columns: 3"))
        assertTrue(report.contains("Mean: 20"))
        assertTrue(report.contains("Median: 20"))
        assertTrue(report.contains("north (2)"))
        assertTrue(report.contains("Processing: on-device"))
    }

    @Test fun countsMissingCellsAndTreatsFormulasAsInertText() = runBlocking {
        val csv = "name,value\nalpha,10\nbeta,\ngamma,=SUM(A1:A2)"
        val report = skill.execute(task(csv)).getOrThrow()
        assertTrue(report.contains("missing: 1"))
        assertTrue(report.contains("=SUM(A1:A2) (1)"))
        assertTrue(report.contains("formulas are inert text"))
    }

    @Test fun rejectsMalformedHeadersAndUnsupportedFormats() = runBlocking {
        assertTrue(skill.execute(task("value,value\n1,2")).isFailure)
        assertTrue(skill.execute(task("name,value\nx,1", format = "SQL")).isFailure)
        assertTrue(skill.execute(taskWithoutBlock()).isFailure)
    }

    @Test fun rejectsRowsWiderThanTheirHeaderInsteadOfDroppingCells() = runBlocking {
        assertTrue(skill.execute(task("name,value\nalpha,1,unexpected")).isFailure)
    }

    private fun task(csv: String, format: String = "CSV") = BrainTask(
        id = "data-test",
        instruction = "DATA_FORMAT: " + format + "\nDATA_BEGIN:\n" + csv + "\nDATA_END",
        skillId = "advanced_data_analysis_engine"
    )

    private fun taskWithoutBlock() = BrainTask(
        id = "data-test",
        instruction = "DATA_FORMAT: CSV\nNo dataset block is present.",
        skillId = "advanced_data_analysis_engine"
    )
}
