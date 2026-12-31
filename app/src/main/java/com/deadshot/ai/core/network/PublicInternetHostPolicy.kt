package com.deadshot.ai.core.network

import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
 * Public-internet destination policy shared by browser and remote MCP transports.
 *
 * This policy rejects private, loopback, link-local, carrier-grade NAT,
 * documentation, benchmark, multicast and reserved address ranges. DNS is
 * checked immediately before a transport request; transports that resolve the
 * hostname again must still use a connection-level pinned resolver to eliminate
 * the remaining DNS-rebinding race.
 */
object PublicInternetHostPolicy {
    private val nonPublicSuffixes = setOf(
        "localhost", "local", "localdomain", "internal", "home.arpa",
        "lan", "test", "example", "invalid", "onion"
    )

    fun isAllowedHttpsUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.userInfo == null &&
            isPublicInternetHost(host)
    }

    fun isPublicInternetHost(rawHost: String): Boolean {
        val host = rawHost.removePrefix("[").removeSuffix("]")
            .trimEnd('.')
            .lowercase(Locale.ROOT)
        if (host.isBlank() || host.length > 253 || '%' in host) return false

        if (':' in host) return isPublicIpv6Literal(host)

        val numericAddress = host.all { it in '0'..'9' || it == '.' } ||
            host.startsWith("0x") ||
            host.matches(Regex("(?i)(?:0x[0-9a-f]+|[0-9]+)(?:\\.(?:0x[0-9a-f]+|[0-9]+))*"))
        if (numericAddress) return isPublicIpv4Literal(host)

        val labels = host.split('.')
        if (labels.size < 2 || labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    label.first() == '-' || label.last() == '-' ||
                    !label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
            }
        ) return false
        if (labels.last().all { it in '0'..'9' }) return false
        if (nonPublicSuffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }) return false
        return true
    }

    /**
     * Resolve on the caller's I/O thread and reject the hostname if any returned
     * address is non-public. This is a preflight, not connection pinning.
     */
    fun resolvePublicDnsAddresses(
        host: String,
        resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): List<InetAddress> {
        require(isPublicInternetHost(host)) { "The destination is not a public-internet host." }
        val addresses = resolver(host).toList()
        require(addresses.isNotEmpty() && addresses.all(::isPublicInternetAddress)) {
            "The destination resolved to a private, local or reserved network address."
        }
        return addresses
    }

    fun requirePublicDnsResolution(host: String) {
        resolvePublicDnsAddresses(host)
    }

    fun isPublicInternetAddress(address: InetAddress): Boolean {
        if (!address.isUsableUnicastAddress()) return false
        val bytes = address.address
        return when (address) {
            is Inet4Address -> isPublicIpv4Bytes(bytes)
            else -> isPublicIpv6Bytes(bytes)
        }
    }

    private fun InetAddress.isUsableUnicastAddress(): Boolean =
        !isAnyLocalAddress &&
            !isLoopbackAddress &&
            !isLinkLocalAddress &&
            !isSiteLocalAddress &&
            !isMulticastAddress

    private fun isPublicIpv4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { part ->
            if (part.isEmpty() || (part.length > 1 && part.startsWith('0'))) return false
            part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
        }
        return isPublicIpv4Bytes(ByteArray(4) { octets[it].toByte() })
    }

    private fun isPublicIpv4Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val a = bytes[0].toInt() and 0xff
        val b = bytes[1].toInt() and 0xff
        val c = bytes[2].toInt() and 0xff
        return when {
            a == 0 || a == 10 || a == 127 || a >= 224 -> false
            a == 100 && b in 64..127 -> false // RFC 6598 carrier-grade NAT
            a == 169 && b == 254 -> false // link-local / cloud metadata
            a == 172 && b in 16..31 -> false
            a == 192 && b == 0 && c in 0..2 -> false // IETF special-use and TEST-NET-1
            a == 192 && b == 88 && c == 99 -> false // deprecated 6to4 relay anycast
            a == 192 && b == 168 -> false
            a == 198 && b in 18..19 -> false // benchmarking
            a == 198 && b == 51 && c == 100 -> false // TEST-NET-2
            a == 203 && b == 0 && c == 113 -> false // TEST-NET-3
            a == 255 && b == 255 && c == 255 -> false
            else -> true
        }
    }

    private fun isPublicIpv6Literal(host: String): Boolean {
        if ('%' in host) return false // scoped/interface-local literals are never accepted
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return isPublicInternetAddress(address)
    }

    private fun isPublicIpv6Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        val third = bytes[2].toInt() and 0xff
        // Only global-unicast 2000::/3 is accepted. ULA, link-local,
        // loopback, IPv4-mapped and multicast ranges are outside this prefix.
        if ((first and 0xe0) != 0x20) return false
        // IANA IETF special-use 2001::/23 (conservatively reject the whole block,
        // including its more-specific assignments such as the 2001:2::/48 benchmarking range).
        if (first == 0x20 && second == 0x01 && third <= 0x01) return false
        // Documentation-only 2001:db8::/32 is not a public destination.
        if (first == 0x20 && second == 0x01 && third == 0x0d &&
            (bytes[3].toInt() and 0xff) == 0xb8
        ) return false
        // 6to4 can tunnel an otherwise private IPv4 destination.
        if (first == 0x20 && second == 0x02) return false
        // Documentation prefix 3fff::/20.
        if (first == 0x3f && second == 0xff && (bytes[2].toInt() and 0xf0) == 0) return false
        return true
    }
}
