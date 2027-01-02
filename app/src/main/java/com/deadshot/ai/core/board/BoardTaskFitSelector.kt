package com.deadshot.ai.core.board

import java.util.Locale

/**
 * Conservative, deterministic Board task-fit routing.
 *
 * Only roles explicitly assigned to the selected team can be returned. A role
 * is selected only when the owner's request contains one of its reviewed
 * bilingual intent signals. Unknown requests produce no dispatch rather than
 * waking every specialist. Repository-write engineering is intentionally not
 * auto-routed; it requires a separate owner-approved GitHub workflow.
 */
data class BoardTaskFitSelection(
    val memberCharacterId: String,
    val seatOrder: Int,
    val roleId: String,
    val matchedSignals: List<String>,
    val score: Int
)

object BoardTaskFitSelector {
    const val MAX_SKILLS_PER_MEMBER = 8

    private val roleSignals: Map<String, List<String>> = mapOf(
        "research_evidence" to listOf(
            "research", "source", "sources", "evidence", "fact check", "facts",
            "citation", "citations", "references", "study", "claim", "data analysis",
            "গবেষণা", "তথ্যসূত্র", "তথ্য", "উৎস", "প্রমাণ", "তথ্য যাচাই", "তথ্যসূত্র",
            "রেফারেন্স", "দাবি", "তথ্য বিশ্লেষণ"
        ),
        "documentary_architect" to listOf(
            "documentary", "storyline", "narrative structure", "story structure",
            "story arc", "ডকুমেন্টারি", "গল্পের কাঠামো", "কাহিনির কাঠামো", "গল্প সাজানো"
        ),
        "documentary_scriptwriter" to listOf(
            "script", "scriptwriting", "screenplay", "narration script", "voiceover script",
            "স্ক্রিপ্ট", "চিত্রনাট্য", "ন্যারেশন স্ক্রিপ্ট", "ভয়েসওভার স্ক্রিপ্ট", "ভয়েসওভার স্ক্রিপ্ট"
        ),
        "visual_director" to listOf(
            "storyboard", "visual direction", "visual design", "scene design", "shot list",
            "স্টোরিবোর্ড", "ভিজ্যুয়াল", "ভিজুয়াল", "দৃশ্য পরিকল্পনা", "শট লিস্ট"
        ),
        "motion_graphics" to listOf(
            "motion graphics", "kinetic typography", "animated text", "animation graphics",
            "মোশন গ্রাফিক্স", "কাইনেটিক টাইপোগ্রাফি", "অ্যানিমেটেড লেখা", "অ্যানিমেশন গ্রাফিক্স"
        ),
        "voice_director" to listOf(
            "voice direction", "voiceover", "voice over", "pronunciation", "narrator voice",
            "tts voice", "কণ্ঠ নির্দেশনা", "কণ্ঠস্বর", "উচ্চারণ", "ন্যারেটর ভয়েস", "ন্যারেটর ভয়েস"
        ),
        "sound_designer" to listOf(
            "sound design", "sound effects", "soundtrack", "audio mix", "music mix",
            "ambience", "audio mastering", "সাউন্ড ডিজাইন", "সাউন্ড ইফেক্ট", "সাউন্ডট্র্যাক",
            "অডিও মিক্স", "সঙ্গীত", "মিউজিক", "শব্দের কাজ"
        ),
        "video_editor" to listOf(
            "video editing", "edit video", "video editor", "create video", "video production", "render video", "video export",
            "ভিডিও তৈরি", "ভিডিও বানাও", "ভিডিও বানাতে", "ভিডিও এডিট", "ভিডিও সম্পাদনা", "ভিডিও কাট", "ভিডিও রেন্ডার", "ভিডিও এক্সপোর্ট"
        ),
        "timeline_materializer" to listOf(
            "materialize timeline", "materialize the timeline", "materialize a timeline",
            "scene timeline", "create editable timeline", "editable scene timeline",
            "narration to timeline", "narration-to-visual timeline", "convert narration to timeline",
            "টাইমলাইন তৈরি", "দৃশ্য টাইমলাইন তৈরি", "ন্যারেশন থেকে টাইমলাইন",
            "অনুমোদিত ন্যারেশন থেকে টাইমলাইন", "এডিটেবল টাইমলাইন তৈরি"
        ),
        "timeline_editor" to listOf(
            "edit timeline", "timeline edit", "video timeline", "create a video timeline",
            "review the video timeline", "inspect timeline",
            "clip timing", "frame accurate", "trim clip", "cut clip",
            "টাইমলাইন সম্পাদনা", "টাইমলাইন এডিট", "টাইমলাইন পর্যালোচনা",
            "ক্লিপের সময়", "ক্লিপের সময়", "ফ্রেম নির্ভুল", "ক্লিপ ট্রিম", "ক্লিপ কাট"
        ),
        "thumbnail_metadata" to listOf(
            "thumbnail", "video title", "video description", "youtube tags", "metadata",
            "থাম্বনেইল", "ভিডিওর শিরোনাম", "ভিডিও টাইটেল", "ভিডিওর বিবরণ", "মেটাডেটা", "ট্যাগ"
        ),
        "copyright_auditor" to listOf(
            "copyright", "copyright audit", "license", "licence", "licensing", "attribution",
            "royalty", "asset rights", "কপিরাইট", "লাইসেন্স", "লাইসেন্সিং", "স্বত্ব", "অ্যাট্রিবিউশন"
        ),
        "independent_qa" to listOf(
            "independent review", "quality assurance", "fact checking", "verify", "verification",
            "validate", "validation", "test plan", "regression test", "audit", "critique",
            "স্বাধীন পর্যালোচনা", "মান যাচাই", "তথ্য যাচাই", "যাচাই", "ভেরিফাই", "ভ্যালিডেশন",
            "পরীক্ষা", "রিগ্রেশন টেস্ট", "অডিট", "সমালোচনা", "ত্রুটি খুঁজে"
        ),
        "youtube_strategist" to listOf(
            "youtube", "youtube channel", "channel analytics", "subscribers", "views",
            "impressions", "click through rate", "ctr", "audience retention", "publish on youtube",
            "ইউটিউব", "ইউটিউব চ্যানেল", "চ্যানেল অ্যানালিটিক্স", "সাবস্ক্রাইবার", "ভিউ",
            "ইমপ্রেশন", "অডিয়েন্স রিটেনশন", "অডিয়েন্স রিটেনশন", "প্রকাশনা কৌশল"
        ),
        "project_archivist" to listOf(
            "archive", "archiving", "backup", "restore", "version history", "project memory",
            "decision history", "আর্কাইভ", "ব্যাকআপ", "পুনরুদ্ধার", "ভার্সন হিস্ট্রি",
            "প্রজেক্ট মেমরি", "সিদ্ধান্তের ইতিহাস"
        ),
        "workflow_orchestrator" to listOf(
            "workflow", "orchestration", "dependency plan", "project plan", "task schedule",
            "execution plan", "milestone plan", "prioritize tasks", "কাজের ধাপ", "ওয়ার্কফ্লো",
            "ওয়ার্কফ্লো", "নির্ভরতা পরিকল্পনা", "প্রকল্প পরিকল্পনা", "কাজের সময়সূচি",
            "কাজের সময়সূচি", "বাস্তবায়ন পরিকল্পনা", "বাস্তবায়ন পরিকল্পনা", "অগ্রাধিকার"
        ),
        "cyber_intelligence" to listOf(
            "cyber threat", "threat intelligence", "ioc", "cve", "malware indicator",
            "phishing", "suspicious ip", "sha256 indicator", "security advisory",
            "সাইবার হুমকি", "থ্রেট ইন্টেলিজেন্স", "আইওসি", "সিভিই", "ম্যালওয়্যার", "ম্যালওয়্যার",
            "ফিশিং", "সন্দেহজনক আইপি", "নিরাপত্তা পরামর্শ"
        ),
        "security_engineering" to listOf(
            "static security review", "security review", "secure code review", "vulnerability review",
            "configuration review", "permission review", "threat model", "security architecture",
            "নিরাপত্তা পর্যালোচনা", "সিকিউর কোড রিভিউ", "দুর্বলতা পর্যালোচনা", "কনফিগারেশন রিভিউ",
            "পারমিশন রিভিউ", "থ্রেট মডেল", "নিরাপত্তা স্থাপত্য"
        ),
        "security_module_analyst" to listOf(
            "security module", "security modules", "19 module", "offline security analyzer",
            "defensive analyzer batch", "নিরাপত্তা মডিউল", "সিকিউরিটি মডিউল", "১৯ মডিউল",
            "অফলাইন নিরাপত্তা বিশ্লেষক", "ডিফেন্সিভ অ্যানালাইজার"
        ),
        "forensics_defense" to listOf(
            "digital forensics", "forensic analysis", "incident log", "incident response",
            "event timeline", "chain of custody", "log triage", "ডিজিটাল ফরেনসিক্স",
            "ফরেনসিক বিশ্লেষণ", "ইনসিডেন্ট লগ", "ইনসিডেন্ট রেসপন্স", "ঘটনার টাইমলাইন",
            "চেইন অব কাস্টডি", "লগ বিশ্লেষণ"
        )
    )

    /**
     * Selects only registered roles assigned to the requested Normal/Dark team.
     * dark_code_engineer is excluded by design because repository writes require
     * an explicit, separately scoped owner-approval flow.
     */
    fun select(teamId: BoardTeamId, ownerRequest: String): List<BoardTaskFitSelection> {
        require(ownerRequest.isNotBlank()) { "Board task-fit selection requires a non-empty owner request." }
        val normalizedRequest = normalize(ownerRequest)
        val requestTokens = normalizedRequest.split(' ').filter(String::isNotBlank)
        if (requestTokens.isEmpty()) return emptyList()

        val team = BoardTeamCatalog.definitions().single { it.teamId == teamId }
        return team.members.sortedBy { it.seatOrder }.flatMap { member ->
            member.roleIds.mapNotNull { roleId ->
                if (roleId == "dark_code_engineer") return@mapNotNull null
                val signals = listOf(roleId) + roleSignals[roleId].orEmpty()
                val matched = signals.filter { signal ->
                    containsPhrase(requestTokens, normalize(signal).split(' ').filter(String::isNotBlank))
                }.distinct()
                if (matched.isEmpty()) return@mapNotNull null
                BoardTaskFitSelection(
                    memberCharacterId = member.characterId,
                    seatOrder = member.seatOrder,
                    roleId = roleId,
                    matchedSignals = matched,
                    score = matched.sumOf { normalize(it).split(' ').size * 10 + it.length.coerceAtMost(20) }
                )
            }
                .sortedWith(compareByDescending<BoardTaskFitSelection> { it.score }
                    .thenBy { member.roleIds.indexOf(it.roleId) })
                .take(MAX_SKILLS_PER_MEMBER)
        }
    }

    private fun containsPhrase(tokens: List<String>, phrase: List<String>): Boolean {
        if (phrase.isEmpty() || phrase.size > tokens.size) return false
        return tokens.windowed(phrase.size).any { it == phrase }
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
}
