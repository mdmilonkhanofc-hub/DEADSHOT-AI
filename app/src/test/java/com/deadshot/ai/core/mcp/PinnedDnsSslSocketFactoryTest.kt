package com.deadshot.ai.core.mcp

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedDnsSslSocketFactoryTest {
    @Test
    fun noArgSocketConnectsToOnlyThePinnedAddress() {
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, loopback).use { server ->
            val factory = PinnedDnsSslSocketFactory("mcp.example.invalid", listOf(loopback), 1_000)
            factory.createSocket().use { socket ->
                socket.connect(InetSocketAddress.createUnresolved("mcp.example.invalid", server.localPort), 1_000)
                server.accept().use {
                    assertTrue(socket.isConnected)
                    assertEquals(loopback, socket.inetAddress)
                }
            }
        }
    }

    @Test(expected = IOException::class)
    fun noArgSocketRejectsAnotherHostnameBeforeConnecting() {
        val loopback = InetAddress.getByName("127.0.0.1")
        val factory = PinnedDnsSslSocketFactory("mcp.example.invalid", listOf(loopback), 1_000)
        factory.createSocket().use { socket ->
            socket.connect(InetSocketAddress.createUnresolved("evil.example.invalid", 443), 1_000)
        }
    }
}
