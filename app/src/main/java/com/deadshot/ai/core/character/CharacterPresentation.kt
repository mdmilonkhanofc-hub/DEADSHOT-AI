package com.deadshot.ai.core.character

/**
 * Stable presentation metadata for registered character identities.
 *
 * This is separate from voice-engine selection and persona prompts: display
 * labels and visual styling must not silently change execution or voice policy.
 */
data class CharacterPresentation(
    val characterId: String,
    val displayNameBn: String,
    val displayNameEn: String,
    val roleBn: String,
    val monogram: String,
    val accentArgb: Int
)

/** Single source of truth for character labels and visual identity in Android UI. */
object CharacterPresentationCatalog {
    private val presentations = listOf(
        CharacterPresentation("normal", "নরমাল", "Normal", "সহযোগী ও সংশ্লেষণকারী", "N", 0xFF65D7F4.toInt()),
        CharacterPresentation("dark", "ডার্ক", "Dark", "সমালোচক ও পাল্টা-যুক্তি", "D", 0xFFFF8A78.toInt()),
        CharacterPresentation("researcher", "গবেষক", "Researcher", "তথ্য, উৎস ও অনিশ্চয়তা", "R", 0xFF65D6B0.toInt()),
        CharacterPresentation("historian", "ইতিহাসবিদ", "Historian", "ঐতিহাসিক প্রেক্ষাপট", "H", 0xFFE8C477.toInt()),
        CharacterPresentation("technologist", "প্রযুক্তিবিদ", "Technologist", "প্রযুক্তি ও বাস্তবায়ন", "T", 0xFF75AFFF.toInt()),
        CharacterPresentation("strategist", "কৌশলবিদ", "Strategist", "পরিকল্পনা ও অগ্রাধিকার", "S", 0xFFB6A0FF.toInt()),
        CharacterPresentation("skeptic", "সন্দেহবাদী", "Skeptic", "দাবি ও অনুমান যাচাই", "?", 0xFFFF9A62.toInt()),
        CharacterPresentation("creator", "স্রষ্টা", "Creator", "সৃজনশীলতা ও গল্প", "C", 0xFFFF85C2.toInt()),
        CharacterPresentation("economist", "অর্থনীতিবিদ", "Economist", "খরচ ও সম্পদ বণ্টন", "E", 0xFF9BCB78.toInt()),
        CharacterPresentation("ethicist", "নীতিবিদ", "Ethicist", "নৈতিকতা ও গোপনীয়তা", "É", 0xFF8ECBD0.toInt()),
        CharacterPresentation("futurist", "ভবিষ্যৎ বিশ্লেষক", "Futurist", "সম্ভাব্য ভবিষ্যৎ ও scenario", "F", 0xFFB49BEE.toInt()),
        CharacterPresentation("verifier", "যাচাইকারী", "Verifier", "স্বাধীন প্রমাণ যাচাই", "V", 0xFFB8C7D8.toInt())
,
        CharacterPresentation("normal_n1", "ইন্টেলিজেন্স ও অপারেশনস", "N1 · Intelligence & Operations", "গবেষণা, প্রমাণ ও পরিকল্পনা", "N1", 0xFF73C9EA.toInt()),
        CharacterPresentation("normal_n2", "ইঞ্জিনিয়ারিং ও প্রোডাকশন", "N2 · Engineering & Production", "কোডিং ও প্রোডাকশন", "N2", 0xFF5FA8E8.toInt()),
        CharacterPresentation("normal_n3", "কমিউনিকেশন ও পাবলিশিং", "N3 · Communications & Publishing", "যোগাযোগ ও প্রকাশনা", "N3", 0xFF8DB7E8.toInt()),
        CharacterPresentation("dark_d1", "সাইবার ইন্টেলিজেন্স", "D1 · Cyber Intelligence", "ইন্ডিকেটর ও থ্রেট ইন্টেলিজেন্স", "D1", 0xFFE13C50.toInt()),
        CharacterPresentation("dark_d2", "সিকিউরিটি ইঞ্জিনিয়ারিং", "D2 · Security Engineering", "স্ট্যাটিক বিশ্লেষণ ও প্রতিকার", "D2", 0xFFC52D45.toInt()),
        CharacterPresentation("dark_d3", "ফরেনসিক্স ও ডিফেন্স", "D3 · Forensics & Defense", "ইনসিডেন্ট ও প্রমাণ বিশ্লেষণ", "D3", 0xFF9E283E.toInt())
    )
    private val byId = presentations.associateBy { it.characterId }

    fun all(): List<CharacterPresentation> = presentations.toList()

    fun forId(characterId: String): CharacterPresentation =
        byId[characterId] ?: CharacterPresentation(
            characterId = characterId,
            displayNameBn = "বিশেষজ্ঞ",
            displayNameEn = characterId.take(64).replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "Specialist" },
            roleBn = "নিবন্ধিত বিশেষজ্ঞ চরিত্র",
            monogram = characterId.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
            accentArgb = 0xFF91A4B8.toInt()
        )
}
