package com.deadshot.ai.core.providers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenModelDownloadPolicyTest {
    @Test
    fun acceptsOnlyHuggingFaceAndXetHosts() {
        listOf(
            "huggingface.co",
            "cdn-lfs.huggingface.co",
            "cas-bridge.xethub.hf.co",
            "transfer.xethub.hf.co",
            "hf.co"
        ).forEach { assertTrue(it, QwenModelDownloadPolicy.isTrustedHost(it)) }
    }

    @Test
    fun rejectsHostSuffixConfusionAndUnrelatedPublicHosts() {
        listOf(
            "huggingface.co.attacker.example",
            "attacker-huggingface.co",
            "hf.co.attacker.example",
            "example.com",
            "localhost"
        ).forEach { assertFalse(it, QwenModelDownloadPolicy.isTrustedHost(it)) }
    }

    @Test
    fun normalizesCaseAndTerminalDnsDot() {
        assertTrue(QwenModelDownloadPolicy.isTrustedHost("CDN-LFS.HUGGINGFACE.CO."))
    }
}
