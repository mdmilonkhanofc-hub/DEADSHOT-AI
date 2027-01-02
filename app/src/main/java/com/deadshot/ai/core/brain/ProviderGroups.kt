package com.deadshot.ai.core.brain

/**
 * Functional routing lanes. Groups are not independent brains or permission domains.
 * New Skills declare a preferred group through their manifest; the Master Brain remains shared.
 */
enum class BrainGroup(val id: String, val displayName: String) {
    GENERAL("general", "Fast Response & General Intelligence"),
    REASONING_RESEARCH("reasoning_research", "Deep Reasoning & Research"),
    ENGINEERING("engineering", "Coding & Technical Execution"),
    MULTIMODAL_CREATIVE("multimodal_creative", "Multimodal & Creative");

    companion object {
        fun fromId(value: String?): BrainGroup? = entries.firstOrNull { it.id == value }
    }
}

/** Providers can be shared across all groups or bound to a single operational lane. */
interface GroupAwareModelProvider {
    val supportedGroups: Set<BrainGroup>
    val purpose: ProviderPurpose get() = ProviderPurpose.PRIMARY
    val routingPriority: Int get() = 100
}

/**
 * Conservative bilingual task classifier. Skill manifests should provide an explicit group
 * whenever possible; this classifier is only the default for free-form chat.
 */
object ProviderGroupClassifier {
    /** Route by the owner's raw request, never by a planner/system prompt. */
    fun classifyOwnerRequest(input: String, hasMedia: Boolean = false): BrainGroup {
        if (hasMedia) return BrainGroup.MULTIMODAL_CREATIVE
        val text = input.lowercase()
        val needsFreshWebEvidence = listOf(
            "latest", "current", "recent", "news", "weather", "market rate",
            "search the web", "web search", "on the internet", "today's news",
            "সর্বশেষ", "সাম্প্রতিক", "বর্তমান", "আজকের খবর", "খবর", "দাম",
            "মূল্য", "বাজারদর", "আবহাওয়া", "আবহাওয়া", "ওয়েবে", "ওয়েবে",
            "ইন্টারনেটে", "অনলাইনে"
        ).any(text::contains)
        return if (needsFreshWebEvidence) BrainGroup.REASONING_RESEARCH else classify(input)
    }

    fun classify(input: String): BrainGroup {
        val text = input.lowercase()
        val engineering = listOf(
            "code", "coding", "program", "debug", "bug", "compile", "gradle", "kotlin",
            "java", "android", "github", "repository", "api integration", "ডিবাগ", "কোড",
            "প্রোগ্রাম", "অ্যাপ তৈরি", "রিপোজিটরি", "কম্পাইল"
        )
        val research = listOf(
            "research", "researching", "analyse", "analyze", "analysis", "compare", "verify",
            "fact check", "source", "citation", "investigate", "report", "গবেষণা", "বিশ্লেষণ",
            "তুলনা", "যাচাই", "তথ্যসূত্র", "রিপোর্ট", "অনুসন্ধান"
        )
        val multimodal = listOf(
            "image", "photo", "picture", "video", "audio", "voiceover", "transcribe",
            "document", "pdf", "visual", "thumbnail", "image edit", "ছবি", "ইমেজ",
            "ভিডিও", "অডিও", "ভয়েস", "ডকুমেন্ট", "পিডিএফ", "থাম্বনেইল"
        )
        return when {
            engineering.any(text::contains) -> BrainGroup.ENGINEERING
            research.any(text::contains) -> BrainGroup.REASONING_RESEARCH
            multimodal.any(text::contains) -> BrainGroup.MULTIMODAL_CREATIVE
            else -> BrainGroup.GENERAL
        }
    }
}
