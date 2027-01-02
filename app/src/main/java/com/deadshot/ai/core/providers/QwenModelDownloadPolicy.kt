package com.deadshot.ai.core.providers

import java.util.Locale

/** Only public Hugging Face and Xet delivery hosts may receive pinned model downloads. */
internal object QwenModelDownloadPolicy {
    fun isTrustedHost(host: String): Boolean {
        val normalized = host.trimEnd('.').lowercase(Locale.ROOT)
        return normalized == "huggingface.co" ||
            normalized.endsWith(".huggingface.co") ||
            normalized == "hf.co" ||
            normalized.endsWith(".hf.co")
    }
}
