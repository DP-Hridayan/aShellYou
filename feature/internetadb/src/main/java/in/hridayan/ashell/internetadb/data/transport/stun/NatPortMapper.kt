package `in`.hridayan.ashell.internetadb.data.transport.stun

import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val NAT_PMP_PORT = 5351
private const val SSDP_MULTICAST_HOST = "239.255.255.250"
private const val SSDP_PORT = 1900
private const val PORT_MAP_TIMEOUT_MS = 350L
private const val NAT_PMP_SOCKET_TIMEOUT_MS = 180
private const val UPNP_HTTP_TIMEOUT_MS = 250
private const val DEFAULT_MAPPING_LEASE_SEC = 900
private const val NAT_PMP_OP_EXTERNAL_ADDR: Byte = 0
private const val NAT_PMP_OP_UDP_MAP: Byte = 1

internal data class PortMappingLease(
    val externalEndpoint: String,
    private val cleanupAction: () -> Unit
) {
    fun release() = runQuietly { cleanupAction() }
}

/**
 * Pure-Kotlin best-effort UPnP IGD & NAT-PMP (RFC 6886) router port mapper bounded to <= 350 ms
 * so home routers open deterministic inbound UDP pinholes without slowing cellular connections.
 */
internal class NatPortMapper(
    private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun tryMapUdpPort(localPort: Int): PortMappingLease? {
        if (localPort !in 1..65_535) return null
        return withTimeoutOrNull(PORT_MAP_TIMEOUT_MS) {
            withContext(ioDispatcher) {
                tryNatPmp(localPort) ?: tryUpnpIgd(localPort)
            }
        }
    }

    private fun tryNatPmp(localPort: Int): PortMappingLease? {
        val localInfo = discoverPrimaryLanIpv4() ?: return null
        val gateways = candidateGatewaysFor(localInfo.first, localInfo.second)
        if (gateways.isEmpty()) return null
        val sock = runCatching { DatagramSocket() }.getOrNull() ?: return null
        return try {
            sock.soTimeout = NAT_PMP_SOCKET_TIMEOUT_MS
            for (gateway in gateways) {
                val mappedPort = sendNatPmpMap(sock, gateway, localPort, DEFAULT_MAPPING_LEASE_SEC) ?: continue
                val externalIp = queryNatPmpExternalIp(sock, gateway) ?: continue
                val endpoint = "$externalIp:$mappedPort"
                return PortMappingLease(endpoint) {
                    runQuietly {
                        DatagramSocket().use { cleanupSock ->
                            sendNatPmpMap(cleanupSock, gateway, localPort, 0)
                        }
                    }
                }
            }
            null
        } catch (_: IOException) {
            null
        } finally {
            runQuietly { sock.close() }
        }
    }

    private fun sendNatPmpMap(
        socket: DatagramSocket,
        gateway: InetAddress,
        localPort: Int,
        lifetimeSec: Int
    ): Int? {
        val req = ByteBuffer.allocate(12)
            .order(ByteOrder.BIG_ENDIAN)
            .put(0)
            .put(NAT_PMP_OP_UDP_MAP)
            .putShort(0)
            .putShort(localPort.toShort())
            .putShort(localPort.toShort())
            .putInt(lifetimeSec)
            .array()
        socket.send(DatagramPacket(req, req.size, gateway, NAT_PMP_PORT))
        if (lifetimeSec == 0) return null
        val rx = ByteArray(16)
        val pkt = DatagramPacket(rx, rx.size)
        socket.receive(pkt)
        if (pkt.length < 16) return null
        val buf = ByteBuffer.wrap(pkt.data, 0, pkt.length).order(ByteOrder.BIG_ENDIAN)
        buf.get()
        val op = buf.get().toInt() and 0xFF
        val result = buf.short.toInt() and 0xFFFF
        if (op != (128 or NAT_PMP_OP_UDP_MAP.toInt()) || result != 0) return null
        buf.int
        buf.short
        return buf.short.toInt() and 0xFFFF
    }

    private fun queryNatPmpExternalIp(socket: DatagramSocket, gateway: InetAddress): String? {
        val req = byteArrayOf(0, NAT_PMP_OP_EXTERNAL_ADDR)
        socket.send(DatagramPacket(req, req.size, gateway, NAT_PMP_PORT))
        val rx = ByteArray(12)
        val pkt = DatagramPacket(rx, rx.size)
        socket.receive(pkt)
        if (pkt.length < 12) return null
        val buf = ByteBuffer.wrap(pkt.data, 0, pkt.length).order(ByteOrder.BIG_ENDIAN)
        buf.get()
        val op = buf.get().toInt() and 0xFF
        val result = buf.short.toInt() and 0xFFFF
        if (op != 128 || result != 0) return null
        buf.int
        val ipBytes = ByteArray(4).also { buf.get(it) }
        return InetAddress.getByAddress(ipBytes).hostAddress?.takeIf { it.isNotBlank() }
    }

    private fun tryUpnpIgd(localPort: Int): PortMappingLease? {
        val localIp = discoverPrimaryLanIpv4()?.first?.hostAddress ?: return null
        val locationUrl = discoverIgdLocationUrl() ?: return null
        val descriptor = httpGet(locationUrl) ?: return null
        val (serviceType, controlPath) = extractWanService(descriptor) ?: return null
        val controlUrl = resolveUrl(locationUrl, controlPath) ?: return null
        val externalIp = soapGetExternalIp(controlUrl, serviceType) ?: return null
        if (!soapAddPortMapping(controlUrl, serviceType, localIp, localPort)) return null
        return PortMappingLease("$externalIp:$localPort") {
            soapDeletePortMapping(controlUrl, serviceType, localPort)
        }
    }

    private fun discoverIgdLocationUrl(): String? {
        val sock = runCatching { DatagramSocket() }.getOrNull() ?: return null
        return try {
            sock.soTimeout = NAT_PMP_SOCKET_TIMEOUT_MS
            val search = ("M-SEARCH * HTTP/1.1\r\n" +
                "HOST: $SSDP_MULTICAST_HOST:$SSDP_PORT\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 1\r\n" +
                "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n")
                .toByteArray(Charsets.US_ASCII)
            sock.send(DatagramPacket(search, search.size, InetAddress.getByName(SSDP_MULTICAST_HOST), SSDP_PORT))
            val rx = ByteArray(1024)
            val pkt = DatagramPacket(rx, rx.size)
            sock.receive(pkt)
            val text = pkt.data.decodeToString(0, pkt.length)
            text.lineSequence()
                .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { it.startsWith("http", ignoreCase = true) }
        } catch (_: IOException) {
            null
        } finally {
            runQuietly { sock.close() }
        }
    }

    private fun httpGet(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = UPNP_HTTP_TIMEOUT_MS
            readTimeout = UPNP_HTTP_TIMEOUT_MS
        }
        try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().readText() else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun extractWanService(xml: String): Pair<String, String>? {
        val candidates = listOf(
            "urn:schemas-upnp-org:service:WANIPConnection:2",
            "urn:schemas-upnp-org:service:WANIPConnection:1",
            "urn:schemas-upnp-org:service:WANPPPConnection:1"
        )
        for (serviceType in candidates) {
            val typeIdx = xml.indexOf(serviceType)
            if (typeIdx < 0) continue
            val blockEnd = xml.indexOf("</service>", typeIdx).takeIf { it > typeIdx } ?: continue
            val block = xml.substring(typeIdx, blockEnd)
            val startTag = "<controlURL>"
            val endTag = "</controlURL>"
            val s = block.indexOf(startTag)
            val e = if (s >= 0) block.indexOf(endTag, s + startTag.length) else -1
            if (s >= 0 && e > s) {
                return serviceType to block.substring(s + startTag.length, e).trim()
            }
        }
        return null
    }

    private fun resolveUrl(base: String, relative: String): String? = runCatching {
        URL(URL(base), relative).toString()
    }.getOrNull()

    private fun soapGetExternalIp(controlUrl: String, serviceType: String): String? {
        val body = """<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body><u:GetExternalIPAddress xmlns:u="$serviceType"/></s:Body>
</s:Envelope>"""
        val resp = soapCall(controlUrl, "\"$serviceType#GetExternalIPAddress\"", body) ?: return null
        val start = resp.indexOf("<NewExternalIPAddress>")
        val end = if (start >= 0) resp.indexOf("</NewExternalIPAddress>", start) else -1
        return if (start >= 0 && end > start) {
            resp.substring(start + "<NewExternalIPAddress>".length, end).trim().takeIf { it.isNotBlank() }
        } else {
            null
        }
    }

    private fun soapAddPortMapping(
        controlUrl: String,
        serviceType: String,
        internalIp: String,
        port: Int
    ): Boolean {
        val body = """<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body><u:AddPortMapping xmlns:u="$serviceType">
    <NewRemoteHost></NewRemoteHost>
    <NewExternalPort>$port</NewExternalPort>
    <NewProtocol>UDP</NewProtocol>
    <NewInternalPort>$port</NewInternalPort>
    <NewInternalClient>$internalIp</NewInternalClient>
    <NewEnabled>1</NewEnabled>
    <NewPortMappingDescription>aShellYouP2P</NewPortMappingDescription>
    <NewLeaseDuration>$DEFAULT_MAPPING_LEASE_SEC</NewLeaseDuration>
  </u:AddPortMapping></s:Body>
</s:Envelope>"""
        return soapCall(controlUrl, "\"$serviceType#AddPortMapping\"", body) != null
    }

    private fun soapDeletePortMapping(controlUrl: String, serviceType: String, port: Int) {
        val body = """<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body><u:DeletePortMapping xmlns:u="$serviceType">
    <NewRemoteHost></NewRemoteHost>
    <NewExternalPort>$port</NewExternalPort>
    <NewProtocol>UDP</NewProtocol>
  </u:DeletePortMapping></s:Body>
</s:Envelope>"""
        soapCall(controlUrl, "\"$serviceType#DeletePortMapping\"", body)
    }

    private fun soapCall(controlUrl: String, soapAction: String, xmlBody: String): String? = runCatching {
        val bytes = xmlBody.toByteArray(Charsets.UTF_8)
        val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = UPNP_HTTP_TIMEOUT_MS
            readTimeout = UPNP_HTTP_TIMEOUT_MS
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPAction", soapAction)
        }
        try {
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().readText() else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun discoverPrimaryLanIpv4(): Pair<InetAddress, Short>? = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.interfaceAddresses }
            .firstNotNullOfOrNull { ia ->
                val addr = ia.address as? Inet4Address ?: return@firstNotNullOfOrNull null
                if (!addr.isSiteLocalAddress || addr.isLoopbackAddress) return@firstNotNullOfOrNull null
                addr to ia.networkPrefixLength
            }
    }.getOrNull()

    private fun candidateGatewaysFor(localIp: InetAddress, prefixLen: Short): List<InetAddress> {
        val bytes = localIp.address
        if (bytes.size != 4 || prefixLen !in 8..30) return emptyList()
        val mask = (-1 shl (32 - prefixLen.toInt()))
        val raw = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).int
        val gwInt = (raw and mask) or 1
        val gwBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(gwInt).array()
        return listOf(InetAddress.getByAddress(gwBytes))
    }
}
