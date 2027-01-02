package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalSkillCatalogTest {
    private val validTestEvidence = SkillEvidenceVerifier { reference, gateId ->
        reference == "test://" + gateId
    }

    @Test fun profilesAreUniqueAndNotMisreportedAsLiveSkills() {
        val profiles = ProfessionalSkillCatalog.all()
        assertEquals(44, profiles.size)
        assertEquals(profiles.size, profiles.map { it.id }.toSet().size)
        assertTrue(profiles.any { it.id == "creator_timeline_editor" })
        assertTrue(profiles.all { it.readiness == SkillReadiness.SPECIFIED_ONLY })
        assertTrue(ProfessionalSkillCatalog.runtimeProfiles().all {
            it.readiness == SkillReadiness.SPECIFIED_ONLY
        })
    }

    @Test fun everyProfileHasAnExplicitNonOverlappingReadinessClassification() {
        val integrated = ProfessionalSkillReadinessPolicy.engineIntegratedIds
        val connector = ProfessionalSkillReadinessPolicy.connectorRequiredIds
        val textOnly = ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds
        assertEquals(26, integrated.size)
        assertEquals(15, connector.size)
        assertEquals(3, textOnly.size)
        assertTrue(integrated.intersect(connector).isEmpty())
        assertTrue(integrated.intersect(textOnly).isEmpty())
        assertTrue(connector.intersect(textOnly).isEmpty())
        assertEquals(44, (integrated + connector + textOnly).size)
        assertEquals(ProfessionalSkillCatalog.ids().toSet(), integrated + connector + textOnly)
        val runtime = ProfessionalSkillReadinessPolicy.applyAll()
        assertEquals(26, runtime.count { it.readiness == SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED })
        assertEquals(15, runtime.count { it.readiness == SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP })
        assertEquals(3, runtime.count { it.readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY })
    }

    @Test fun allPersonalAgentCardsHaveProfessionalBackendContracts() {
        val cards = com.deadshot.ai.core.agent.PersonalAgentCatalog.all
            .flatMap { it.skillGroups }.flatMap { it.skills }
        assertEquals(51, cards.size)
        assertTrue(cards.all { !it.backendSkillId.isNullOrBlank() })
        cards.mapNotNull { it.backendSkillId }.forEach { id ->
            assertNotNull("Missing professional profile: " + id, ProfessionalSkillCatalog.find(id))
        }
        assertEquals(17, PersonalAgentSkillProfiles.all.size)
        assertEquals(15, PersonalAgentSkillProfiles.connectorBindings.size)
        assertTrue(PersonalAgentSkillProfiles.connectorBindings.all {
            ProfessionalSkillReadinessPolicy.apply(it.profile).readiness ==
                SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP
        })
        assertTrue(PersonalAgentSkillProfiles.all.any {
            it.id == "personal_schedule_engine" &&
                ProfessionalSkillReadinessPolicy.apply(it).readiness ==
                    SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
        })
        assertTrue(PersonalAgentSkillProfiles.all.any {
            it.id == "advanced_data_analysis_engine" &&
                ProfessionalSkillReadinessPolicy.apply(it).readiness ==
                    SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
        })
    }

    @Test fun productionRolesCarryConcreteEngineAndQualityRequirements() {
        val sound = ProfessionalSkillCatalog.find("sound_designer")
        val editor = ProfessionalSkillCatalog.find("professional_video_editor")
        assertNotNull(sound)
        assertNotNull(editor)
        assertEquals(5, sound!!.qualityGates.size)
        assertEquals(6, editor!!.qualityGates.size)
        assertTrue(sound.requiredEngines.containsAll(
            listOf("pcm_wav_mixer", "narration_peak_master", "streaming_pcm_audio_analyzer")
        ))
        assertTrue(editor.requiredEngines.containsAll(
            listOf("timeline_engine", "android_media_codec_encoder", "mp4_muxer", "independent_media_probe", "preview_approval_gate")
        ))
        assertTrue(editor.qualityGates.any { it.id == "preview_approval" })
    }

    @Test fun completeEvidencePassesOnlyWhenHostVerifierResolvesIt() {
        val profile = ProfessionalSkillCatalog.find("sound_designer")!!
        val evidence = profile.qualityGates.map {
            SkillGateEvidence(it.id, SkillGateVerdict.PASS, "test://" + it.id)
        }
        assertEquals(SkillQualityStatus.PASSED,
            SkillQualityEvaluator.evaluate(profile, evidence, validTestEvidence).status)
    }

    @Test fun missingRequiredGateBlocks() {
        val profile = ProfessionalSkillCatalog.find("professional_video_editor")!!
        val evidence = profile.qualityGates.drop(1).map {
            SkillGateEvidence(it.id, SkillGateVerdict.PASS, "test://" + it.id)
        }
        val report = SkillQualityEvaluator.evaluate(profile, evidence, validTestEvidence)
        assertEquals(SkillQualityStatus.BLOCKED, report.status)
        assertFalse(report.mayProceed)
        assertEquals(listOf(profile.qualityGates.first().id), report.missingRequiredGateIds)
    }

    @Test fun failedGateBlocksEvenWhenOthersPass() {
        val profile = ProfessionalSkillCatalog.find("documentary_quality_controller")!!
        val evidence = profile.qualityGates.mapIndexed { index, gate ->
            SkillGateEvidence(gate.id, if (index == 0) SkillGateVerdict.FAIL else SkillGateVerdict.PASS,
                "test://" + gate.id)
        }
        val report = SkillQualityEvaluator.evaluate(profile, evidence, validTestEvidence)
        assertEquals(SkillQualityStatus.BLOCKED, report.status)
        assertTrue(report.failedGateIds.contains(profile.qualityGates.first().id))
    }

    @Test fun blankUnknownAndDuplicateEvidenceCannotPass() {
        val profile = ProfessionalSkillCatalog.find("research_verification")!!
        val complete = profile.qualityGates.map {
            SkillGateEvidence(it.id, SkillGateVerdict.PASS, "test://" + it.id)
        }
        val blank = complete.toMutableList().apply {
            this[0] = SkillGateEvidence(profile.qualityGates.first().id, SkillGateVerdict.PASS, "")
        }
        assertEquals(SkillQualityStatus.NEEDS_REVIEW,
            SkillQualityEvaluator.evaluate(profile, blank, validTestEvidence).status)
        val unknown = complete + SkillGateEvidence("unknown", SkillGateVerdict.PASS, "test://unknown")
        assertEquals(SkillQualityStatus.BLOCKED,
            SkillQualityEvaluator.evaluate(profile, unknown, validTestEvidence).status)
        val duplicate = complete + complete.first()
        assertEquals(SkillQualityStatus.BLOCKED,
            SkillQualityEvaluator.evaluate(profile, duplicate, validTestEvidence).status)
    }

    @Test fun modelCannotInventEvidenceReferences() {
        val profile = ProfessionalSkillCatalog.find("sound_designer")!!
        val evidence = profile.qualityGates.map {
            SkillGateEvidence(it.id, SkillGateVerdict.PASS, "test://invented/" + it.id)
        }
        val report = SkillQualityEvaluator.evaluate(profile, evidence, SkillEvidenceVerifier { _, _ -> false })
        assertEquals(SkillQualityStatus.NEEDS_REVIEW, report.status)
        assertFalse(report.mayProceed)
        assertEquals(profile.qualityGates.map { it.id }.sorted(), report.invalidEvidenceIds)
    }
}
