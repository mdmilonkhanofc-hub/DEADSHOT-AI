package com.deadshot.ai.core.agent

import android.content.Context
import com.deadshot.ai.core.skills.DeadshotSkill
import com.deadshot.ai.core.skills.SkillRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class DynamicAgentStatus { PENDING_APPROVAL, ACTIVE, PAUSED, RETIRED }
data class DynamicAgentRecord(val profile: PersonalAgentProfile, val skillIds: Set<String>, val status: DynamicAgentStatus)

/** Persistent registry for owner-approved specialist Agents. */
class DynamicAgentRegistry(context: Context, private val skills: SkillRegistry) {
    private val prefs = context.applicationContext.getSharedPreferences("deadshot_dynamic_agents_v1", Context.MODE_PRIVATE)
    private val records = LinkedHashMap<String, Stored>()
    private val assignments = LinkedHashMap<String, LinkedHashSet<String>>()
    private data class Stored(val id: String, val title: String, val domain: String, val skills: LinkedHashSet<String>, var status: DynamicAgentStatus)

    init { load(); skills.addRegistrationListener(::onSkillRegistered) }

    @Synchronized fun allRecords(): List<DynamicAgentRecord> = records.values.mapNotNull(::publicRecord)
    @Synchronized fun activeAgents(): List<PersonalAgentProfile> = records.values.filter { it.status == DynamicAgentStatus.ACTIVE }.mapNotNull(::profile)
    @Synchronized fun assignedSkillIds(agentId: String): Set<String> = assignments[agentId]?.toSet().orEmpty() + records[agentId]?.skills.orEmpty()

    @Synchronized fun approve(agentId: String) {
        val record = records[agentId] ?: error("Unknown dynamic Agent.")
        require(record.status == DynamicAgentStatus.PENDING_APPROVAL || record.status == DynamicAgentStatus.PAUSED)
        require(records.values.count { it.status == DynamicAgentStatus.ACTIVE } < 6) { "Maximum six dynamic specialists may be active." }
        record.status = DynamicAgentStatus.ACTIVE; persist()
    }
    @Synchronized fun pause(agentId: String) {
        val record = records[agentId] ?: error("Unknown dynamic Agent.")
        require(record.status == DynamicAgentStatus.ACTIVE); record.status = DynamicAgentStatus.PAUSED; persist()
    }
    @Synchronized fun retire(agentId: String) {
        val record = records[agentId] ?: error("Unknown dynamic Agent.")
        record.status = DynamicAgentStatus.RETIRED; persist()
    }

    @Synchronized private fun onSkillRegistered(skill: DeadshotSkill) {
        if (assignments.values.any { skill.id in it } || records.values.any { skill.id in it.skills }) return
        val core = AgentSkillMatcher.coreAgentFor(skill)
        if (core != null) assignments.getOrPut(core) { linkedSetOf() }.add(skill.id)
        else {
            val group = AgentSkillMatcher.groupFor(skill)
            // Skills in the same unmatched specialty converge on one specialist Agent.
            val identity = group?.second ?: skill.id
            val id = "specialist-" + sha256(identity).take(12)
            val record = records.getOrPut(id) {
                Stored(id, group?.first ?: skill.displayName.take(40) + " Specialist",
                    group?.second ?: skill.displayName.take(56) + " Specialty", linkedSetOf(), DynamicAgentStatus.PENDING_APPROVAL)
            }
            record.skills += skill.id
            if (record.status == DynamicAgentStatus.RETIRED) record.status = DynamicAgentStatus.PENDING_APPROVAL
        }
        persist()
    }

    private fun publicRecord(record: Stored) = profile(record)?.let { DynamicAgentRecord(it, record.skills.toSet(), record.status) }
    private fun profile(record: Stored): PersonalAgentProfile? {
        val assigned = record.skills.mapNotNull { id -> skills.find(id)?.let { skill ->
            PersonalAgentSkill("auto-" + sha256(id).take(10), skill.displayName,
                "Registered specialist skill; execution remains subject to Sentinel and verification.", id)
        } }
        if (assigned.isEmpty()) return null
        val hash = record.id.hashCode().toLong()
        return PersonalAgentProfile(
            id=record.id, displayName=record.title, mode=PersonalAgentMode.DARK, domain=record.domain,
            summary="Owner-managed specialist for " + assigned.joinToString { it.name },
            personality="পদ্ধতিগত, evidence-aware এবং নির্ধারিত Skill boundary-র মধ্যে কাজ করে।",
            boardroomStyle="নিজস্ব specialty থেকে evidence, risks এবং implementation constraints উপস্থাপন করবে।",
            avatarMonogram=record.title.firstOrNull()?.uppercaseChar()?.toString() ?: "S",
            avatarAccentArgb=0xFF000000L or (hash * 0x45D9F3BL and 0x00FFFFFFL),
            avatarArchetype="Dynamic specialist hologram · shared Motion Runtime",
            voiceCharacterId="agent.specialist.${record.id}",
            skillGroups=listOf(PersonalAgentSkillGroup("specialist-capabilities","Assigned Specialist Skills",
                "Only registered and assigned Skill adapters are executable.", assigned)),
            characterIdentityId="personal-agent.${record.id}", animationProfileId="agent-motion.${record.id}"
        )
    }
    private fun load() {
        val raw=prefs.getString(KEY,null) ?: return
        runCatching {
            val root=JSONObject(raw)
            val a=root.optJSONObject("assignments") ?: JSONObject()
            a.keys().forEach { id -> val arr=a.optJSONArray(id) ?: JSONArray()
                assignments[id]=LinkedHashSet((0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }) }
            val list=root.optJSONArray("agents") ?: JSONArray()
            for(i in 0 until list.length()) {
                val item=list.optJSONObject(i) ?: continue
                val id=item.optString("id"); if(!id.matches(Regex("^[a-z][a-z0-9_-]{1,31}$"))) continue
                val arr=item.optJSONArray("skills") ?: JSONArray()
                val ids=LinkedHashSet((0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) })
                val status=runCatching { DynamicAgentStatus.valueOf(item.optString("status")) }.getOrDefault(DynamicAgentStatus.PENDING_APPROVAL)
                records[id]=Stored(id,item.optString("title").take(48),item.optString("domain").take(64),ids,status)
            }
        }.onFailure { records.clear(); assignments.clear() }
    }
    private fun persist() {
        val a=JSONObject(); assignments.forEach { (id,skills) -> a.put(id,JSONArray(skills.toList())) }
        val list=JSONArray(); records.values.forEach { r -> list.put(JSONObject().put("id",r.id).put("title",r.title).put("domain",r.domain).put("skills",JSONArray(r.skills.toList())).put("status",r.status.name)) }
        check(prefs.edit().putString(KEY,JSONObject().put("assignments",a).put("agents",list).toString()).commit())
    }
    private fun sha256(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
    companion object { private const val KEY="registry" }
}

private object AgentSkillMatcher {
    private val groups=listOf(
        "Software Engineering Specialist" to "Software Development & Engineering",
        "Cybersecurity Specialist" to "Cybersecurity & Defensive Engineering",
        "Research Specialist" to "Research & Evidence",
        "Creative Production Specialist" to "Creative & Multimedia Production",
        "Analytics Specialist" to "Analytics & Data Operations",
        "Systems Automation Specialist" to "Systems & Workflow Automation"
    )
    fun coreAgentFor(skill: DeadshotSkill): String? {
        val text=(skill.id+" "+skill.displayName).lowercase()
        val declared=PersonalAgentCatalog.all.filter { p -> p.skillGroups.flatMap { it.skills }.any { it.backendSkillId==skill.id } }
        if(declared.size==1) return declared.first().id
        return when {
            has(text,"android","device","phone","calendar","reminder","note") -> "nexa"
            has(text,"security","cyber","forensic","incident","vulnerability","malware","defense","audit") -> "phantom"
            has(text,"coding","code","debug","program","software","github","repository","engineering") -> "forge"
            has(text,"youtube","social","channel","publishing","audience") -> "pulse"
            has(text,"research","source","evidence","document","script","story","creator","video","audio","voice","media","visual","motion") -> "muse"
            has(text,"workflow","orchestrat","system","infrastructure","integration","mcp","browser","memory","automation") -> "atlas"
            else -> null
        }
    }
    fun groupFor(skill: DeadshotSkill): Pair<String,String>? {
        val text=(skill.id+" "+skill.displayName).lowercase()
        return when {
            has(text,"security","cyber","forensic","incident","vulnerability","malware","defense") -> groups[1]
            has(text,"coding","code","debug","program","software","engineering") -> groups[0]
            has(text,"research","source","evidence","document","analysis","analytics","data") -> groups[2]
            has(text,"creator","video","audio","voice","sound","image","media","visual","story","script") -> groups[3]
            has(text,"workflow","orchestrat","system","infrastructure","integration","automation") -> groups[5]
            else -> null
        }
    }
    private fun has(text:String,vararg words:String)=words.any(text::contains)
}
