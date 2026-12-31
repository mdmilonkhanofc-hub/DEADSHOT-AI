package com.deadshot.ai.core.network

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicInternetHostPolicyTest {
    @Test
    fun resolvePublicDnsAddressesReturnsTheValidatedSet() {
        val publicAddress = address(8, 8, 8, 8)
        val result = PublicInternetHostPolicy.resolvePublicDnsAddresses("api.google.com") { arrayOf(publicAddress) }
        assertEquals(listOf(publicAddress), result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolvePublicDnsAddressesRejectsMixedPublicAndPrivateAnswers() {
        PublicInternetHostPolicy.resolvePublicDnsAddresses("api.google.com") {
            arrayOf(address(8, 8, 8, 8), address(127, 0, 0, 1))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolvePublicDnsAddressesRejectsAnEmptyAnswer() {
        PublicInternetHostPolicy.resolvePublicDnsAddresses("api.google.com") { emptyArray() }
    }

    @Test
    fun publicUrlPolicyRejectsPrivateAndNonHttpsDestinations() {
        assertTrue(PublicInternetHostPolicy.isAllowedHttpsUrl("https://api.google.com/v1"))
        assertFalse(PublicInternetHostPolicy.isAllowedHttpsUrl("http://api.google.com/v1"))
        assertFalse(PublicInternetHostPolicy.isAllowedHttpsUrl("https://127.0.0.1/v1"))
    }

    private fun address(a: Int, b: Int, c: Int, d: Int): InetAddress =
        InetAddress.getByAddress(byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte()))
}
