package com.deadshot.ai.core.workflow

import com.deadshot.ai.core.domain.ActionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowPlanParserTest {
    private fun wrapped(json: String, visible: String = "আমি কাজটি শুরু করছি।") =
        "$visible\n\${WorkflowPlanParser.START}\n$json\n\${WorkflowPlanParser.END}"

    @Test
    fun acceptsACommandGeneratedPlanUsingOnlyRegisteredSkillIds() {
        val raw = wrapped(
            """{"workflow_id":"task-1001","title":"Create a verified local draft","steps":[{"id":"draft","skill_id":"notes.create","instruction":"Create a local note from the owner's exact text.","depends_on":[],"action_kind":"CREATE_LOCAL_DRAFT"}]}"""
        )
        val result = WorkflowPlanParser.parse(raw, setOf("notes.create"))
        assertEquals("আমি কাজটি শুরু করছি।", result.visibleText)
        assertEquals("task-1001", result.plan?.id)
        assertEquals(ActionKind.CREATE_LOCAL_DRAFT, result.plan?.steps?.single()?.actionKind)
        assertNull(result.warning)
    }

    @Test
    fun rejectsUnregisteredOrInventedCapabilities() {
        val raw = wrapped(
            """{"workflow_id":"task-1002","title":"Upload video","steps":[{"id":"upload","skill_id":"youtube.publish","instruction":"Upload a video.","depends_on":[],"action_kind":"PUBLISH_CONTENT"}]}"""
        )
        val result = WorkflowPlanParser.parse(raw, setOf("notes.create"))
        assertNull(result.plan)
        assertTrue(result.warning.orEmpty().contains("unknown specialist"))
    }

    @Test
    fun preservesHighRiskActionKindForTheHostApprovalGate() {
        val raw = wrapped(
            """{"workflow_id":"task-1003","title":"Publish approved content","steps":[{"id":"publish","skill_id":"youtube.publish","instruction":"Publish the reviewed video.","depends_on":[],"action_kind":"PUBLISH_CONTENT"}]}"""
        )
        val result = WorkflowPlanParser.parse(raw, setOf("youtube.publish"))
        assertEquals(ActionKind.PUBLISH_CONTENT, result.plan?.steps?.single()?.actionKind)
    }

    @Test
    fun rejectsCyclesAndDuplicateStepIds() {
        val cyclic = wrapped(
            """{"workflow_id":"task-1004","title":"Cycle","steps":[{"id":"a","skill_id":"notes.create","instruction":"A","depends_on":["b"],"action_kind":"CREATE_LOCAL_DRAFT"},{"id":"b","skill_id":"notes.create","instruction":"B","depends_on":["a"],"action_kind":"CREATE_LOCAL_DRAFT"}]}"""
        )
        assertTrue(WorkflowPlanParser.parse(cyclic, setOf("notes.create")).warning.orEmpty().contains("cycle"))

        val duplicate = wrapped(
            """{"workflow_id":"task-1005","title":"Duplicate","steps":[{"id":"a","skill_id":"notes.create","instruction":"A","depends_on":[],"action_kind":"CREATE_LOCAL_DRAFT"},{"id":"a","skill_id":"notes.create","instruction":"B","depends_on":[],"action_kind":"CREATE_LOCAL_DRAFT"}]}"""
        )
        assertTrue(WorkflowPlanParser.parse(duplicate, setOf("notes.create")).warning.orEmpty().contains("duplicate step IDs"))
    }

    @Test
    fun acceptsLargeWorkflowPlansWithoutFormerJsonStepOrInstructionCaps() {
        val instruction = "Create a substantial owner-requested output. ".repeat(100)
        val title = "Expanded project plan ".repeat(20).trim()
        val steps = (1..21).joinToString(",") { index ->
            """{"id":"step-$index","skill_id":"notes.create","instruction":"$instruction","depends_on":[],"action_kind":"CREATE_LOCAL_DRAFT"}"""
        }
        val raw = wrapped(
            """{"workflow_id":"large-workflow","title":"$title","steps":[$steps]}"""
        )

        val result = WorkflowPlanParser.parse(raw, setOf("notes.create"))

        assertEquals(21, result.plan?.steps?.size)
        assertTrue((result.plan?.steps?.first()?.instruction?.length ?: 0) > 3_000)
        assertNull(result.warning)
    }

    @Test
    fun ordinaryConversationDoesNotStartAnExecutionPlan() {
        val result = WorkflowPlanParser.parse("এই প্রশ্নের উত্তর সাধারণ কথোপকথনেই দিতে হবে।", setOf("notes.create"))
        assertEquals("এই প্রশ্নের উত্তর সাধারণ কথোপকথনেই দিতে হবে।", result.visibleText)
        assertNull(result.plan)
        assertNull(result.warning)
    }
}
