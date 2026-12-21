package `in`.hridayan.ashell.internetadb.data.transport.stun

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class StunClientTest {

    private fun startMockStunServer(mappedPortToReport: Int): Pair<DatagramSocket, InetAddress> {
        val loopback = InetAddress.getByName("127.0.0.1")
        val server = DatagramSocket(0, loopback)
        return server to loopback
    }

    private fun serveOnce(server: DatagramSocket, reportedPort: Int) {
        val buf = ByteArray(256)
        val req = DatagramPacket(buf, buf.size)
        server.receive(req)
        val txId = buf.copyOfRange(8, 20)
        val resp = StunCodec.buildXorMappedSuccessResponse(
            txId,
            InetAddress.getByName("198.51.100.77"),
            reportedPort
        )
        server.send(DatagramPacket(resp, resp.size, req.socketAddress))
    }

    @Test
    fun `discoverPublicEndpoint detects cone NAT when both STUN servers agree on port`() = runTest {
        val (s1, host) = startMockStunServer(51000)
        val (s2, _) = startMockStunServer(51000)
        val clientSocket = DatagramSocket(0, host)
        try {
            val serverJob = async(Dispatchers.IO) {
                serveOnce(s1, 51000)
                serveOnce(s2, 51000)
            }
            val result = StunClient(Dispatchers.IO).discoverPublicEndpoint(
                socket = clientSocket,
                primaryHost = "127.0.0.1",
                primaryPort = s1.localPort,
                secondaryHost = "127.0.0.1",
                secondaryPort = s2.localPort
            ).getOrThrow()
            serverJob.await()

            assertFalse(result.likelySymmetricNat)
            assertEquals("198.51.100.77:51000", result.formatPublicAddress())
        } finally {
            clientSocket.close()
            s1.close()
            s2.close()
        }
    }

    @Test
    fun `discoverPublicEndpoint flags symmetric NAT when secondary port differs`() = runTest {
        val (s1, host) = startMockStunServer(51000)
        val (s2, _) = startMockStunServer(62000)
        val clientSocket = DatagramSocket(0, host)
        try {
            val serverJob = async(Dispatchers.IO) {
                serveOnce(s1, 51000)
                serveOnce(s2, 62000)
            }
            val result = StunClient(Dispatchers.IO).discoverPublicEndpoint(
                socket = clientSocket,
                primaryHost = "127.0.0.1",
                primaryPort = s1.localPort,
                secondaryHost = "127.0.0.1",
                secondaryPort = s2.localPort
            ).getOrThrow()
            serverJob.await()

            assertTrue(result.likelySymmetricNat)
        } finally {
            clientSocket.close()
            s1.close()
            s2.close()
        }
    }

    @Test
    fun `discoverAllNonSymmetricEndpoints skips symmetric NAT results cleanly`() = runTest {
        val (s1, host) = startMockStunServer(51000)
        val (s2, _) = startMockStunServer(62000)
        val clientSocket = DatagramSocket(0, host)
        try {
            val serverJob = async(Dispatchers.IO) {
                serveOnce(s1, 51000)
                serveOnce(s2, 62000)
            }
            val list = StunClient(Dispatchers.IO).discoverAllNonSymmetricEndpoints(
                socket = clientSocket,
                primaryHost = "127.0.0.1",
                primaryPort = s1.localPort,
                secondaryHost = "127.0.0.1",
                secondaryPort = s2.localPort
            )
            serverJob.await()

            assertTrue(list.isEmpty())
        } finally {
            clientSocket.close()
            s1.close()
            s2.close()
        }
    }

    @Test
    fun `closed socket returns empty results or clean failure instead of throwing SocketException`() = runTest {
        val host = InetAddress.getByName("127.0.0.1")
        val closedSocket = DatagramSocket(0, host)
        closedSocket.close()

        val endpoints = StunClient(Dispatchers.IO).discoverAllNonSymmetricEndpoints(
            socket = closedSocket,
            primaryHost = "127.0.0.1",
            primaryPort = 3478,
            secondaryHost = "127.0.0.1",
            secondaryPort = 19302
        )
        assertTrue(endpoints.isEmpty())

        val single = StunClient(Dispatchers.IO).querySingleServer(
            socket = closedSocket,
            host = "127.0.0.1",
            port = 3478
        )
        assertTrue(single.isFailure)
    }

    @Test
    fun `discoverAllNonSymmetricEndpoints returns cone NAT endpoint quickly`() = runTest {
        val (s1, host) = startMockStunServer(51000)
        val (s2, _) = startMockStunServer(51000)
        val clientSocket = DatagramSocket(0, host)
        try {
            val serverJob = async(Dispatchers.IO) {
                serveOnce(s1, 51000)
                serveOnce(s2, 51000)
            }
            val list = StunClient(Dispatchers.IO).discoverAllNonSymmetricEndpoints(
                socket = clientSocket,
                primaryHost = "127.0.0.1",
                primaryPort = s1.localPort,
                secondaryHost = "127.0.0.1",
                secondaryPort = s2.localPort
            )
            serverJob.await()

            assertEquals(1, list.size)
            assertEquals("198.51.100.77:51000", list.single().formatPublicAddress())
        } finally {
            clientSocket.close()
            s1.close()
            s2.close()
        }
    }

    @Test
    fun `discoverPunchCandidates retains asymmetric primary and sequential predicted symmetric ports`() = runTest {
        val (s1, host) = startMockStunServer(51000)
        val (s2, _) = startMockStunServer(51002)
        val clientSocket = DatagramSocket(0, host)
        try {
            val serverJob = async(Dispatchers.IO) {
                serveOnce(s1, 51000)
                serveOnce(s2, 51002)
            }
            val candidates = StunClient(Dispatchers.IO).discoverPunchCandidates(
                socket = clientSocket,
                primaryHost = "127.0.0.1",
                primaryPort = s1.localPort,
                secondaryHost = "127.0.0.1",
                secondaryPort = s2.localPort
            )
            serverJob.await()

            assertEquals(listOf("198.51.100.77:51002", "198.51.100.77:51004"), candidates)
        } finally {
            clientSocket.close()
            s1.close()
            s2.close()
        }
    }
}
