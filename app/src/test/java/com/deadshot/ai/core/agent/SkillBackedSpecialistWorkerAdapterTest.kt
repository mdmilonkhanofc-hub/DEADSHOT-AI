package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.TaskStatus
import com.deadshot.ai.core.skills.DeadshotSkill
import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.SkillReadiness
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillBackedSpecialistWorkerAdapterTest {
    @Test
    fun runsOnlyTheMappedRegisteredProductionSkill() = runBlocking {
        val registry = SkillRegistry()
        registry.register(object : DeadshotSkill {
            override val id = "voice_director"
            override val displayName = "Offline voiceover"
            override suspend fun execute(task: BrainTask): Result<String> {
                assertEquals("voice_director", task.skillId)
                return Result.success("WAV manifest SHA-256 verified.")
            }
        })
        val adapter = SkillBackedSpecialistWorkerAdapter(
            roleId = "voice_director",
            adapterId = "production.voice_director",
            skillId = "voice_director",
            skills = registry
        )
        val task = AgentTask(
            id = "voice-task-1",
            roleId = "voice_director",
            instruction = "WORKFLOW: project_1234\nNARRATION: Hello world.",
            scope = AgentTaskScope(
                allowedEngineIds = setOf("tts-engine"),
                dataClass = AgentDataClass.PERSONAL,
                maxOutputChars = 2_000,
                allowNetwork = false
            )
        )

        val result = adapter.execute(task)
        assertEquals(AgentExecutionStatus.SUCCEEDED_UNVERIFIED, result.status)
        assertEquals("WAV manifest SHA-256 verified.", result.output)
        assertEquals("production.voice_director", result.adapterId)
        assertTrue(result.provenance.contains("skill:voice_director"))
        assertTrue(result.claims.isEmpty())
    }

    @Test
    fun labelsPersistedStoryArtifactsAsNonRenderedOutput() = runBlocking {
        val registry = SkillRegistry().apply {
            register(object : DeadshotSkill {
                override val id = "documentary_scriptwriter"
                override val displayName = "Documentary scriptwriter"
                override suspend fun execute(task: BrainTask): Result<String> =
                    Result.success("[ENCRYPTED CREATOR TEXT ARTIFACT SAVED] project_1234")
            })
        }
        val adapter = SkillBackedSpecialistWorkerAdapter(
            roleId = "documentary_scriptwriter",
            adapterId = "production.documentary_scriptwriter",
            skillId = "documentary_scriptwriter",
            skills = registry,
            readiness = SkillReadiness.MODEL_ASSISTED_TEXT_ONLY
        )
        val result = adapter.execute(
            AgentTask(
                id = "script-task-1",
                roleId = "documentary_scriptwriter",
                instruction = "WORKFLOW: project_1234",
                scope = AgentTaskScope(
                    allowedEngineIds = setOf("script-composer"),
                    dataClass = AgentDataClass.PERSONAL,
                    maxOutputChars = 2_000,
                    allowNetwork = false
                )
            )
        )
        assertEquals(AgentExecutionStatus.SUCCEEDED_UNVERIFIED, result.status)
        assertTrue(result.output.contains("NOT RENDERED MEDIA"))
        assertTrue(result.provenance.contains("scope:text-artifact-only"))
    }

    @Test
    fun declaredNonExecutableReadinessBlocksAnOtherwiseRegisteredSkill() = runBlocking {
        var invoked = false
        val registry = SkillRegistry().apply {
            register(object : DeadshotSkill {
                override val id = "voice_director"
                override val displayName = "Voice"
                override suspend fun execute(task: BrainTask): Result<String> {
                    invoked = true
                    return Result.success("should not execute")
                }
            })
        }
        val adapter = SkillBackedSpecialistWorkerAdapter(
            roleId = "voice_director",
            adapterId = "production.voice_director",
            skillId = "voice_director",
            skills = registry,
            readiness = SkillReadiness.SPECIFIED_ONLY
        )
        val result = adapter.execute(
            AgentTask(
                "not-ready-task",
                "voice_director",
                "generate narration",
                AgentTaskScope(setOf("tts-engine"), AgentDataClass.PERSONAL, 1_000, false)
            )
        )
        assertEquals(AgentExecutionStatus.BLOCKED, result.status)
        assertTrue(!invoked)
    }

    @Test
    fun refusesEngineOutsideTaskAllowlist() = runBlocking {
        val registry = SkillRegistry().apply {
            register(object : DeadshotSkill {
                override val id = "voice_director"
                override val displayName = "Voice"
                override suspend fun execute(task: BrainTask) = Result.success("should not run")
            })
        }
        val adapter = SkillBackedSpecialistWorkerAdapter(
            "voice_director", "production.voice_director", "voice_director", registry
        )
        val result = runCatching {
            adapter.execute(
                AgentTask(
                    "task-2",
                    "voice_director",
                    "generate narration",
                    AgentTaskScope(emptySet(), AgentDataClass.PERSONAL, 1_000, false)
                )
            )
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun scholarlyResearchRequiresPublicDataAndBothOriginAllowlistEntries() = runBlocking {
        val registry = SkillRegistry().apply {
            register(object : DeadshotSkill {
                override val id = "research_verification"
                override val displayName = "Research"
                override suspend fun execute(task: BrainTask): Result<String> =
                    Result.success("Pending evidence records: 0")
            })
        }
        val adapter = SkillBackedSpecialistWorkerAdapter(
            "research_evidence", "production.research", "research_verification", registry
        )
        val result = runCatching {
            adapter.execute(
                AgentTask(
                    "research-task",
                    "research_evidence",
                    "RESEARCH QUERY: public astronomy",
                    AgentTaskScope(
                        allowedEngineIds = setOf("source-retrieval"),
                        dataClass = AgentDataClass.PUBLIC,
                        maxOutputChars = 2_000,
                        allowNetwork = true,
                        allowedOrigins = setOf("api.crossref.org")
                    )
                )
            )
        }
        assertTrue(result.isFailure)
    }
}
