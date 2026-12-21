package `in`.hridayan.ashell.shell.common.data.channel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WifiAdbLanUdpBridgeTest {

    @Test
    fun `tcp header tracker detects split session meta and config packets accurately`() {
        val passthroughs = mutableListOf<ByteArray>()
        val epochs = mutableListOf<Int>()
        var configReadyEpoch = -1
        var configBytes = ByteArray(0)

        val tracker = ScrcpyTcpHeaderTracker(
            onHandshakeOrPassthrough = { passthroughs += it },
            onSessionMeta = { epoch, _ -> epochs += epoch },
            onConfigPacket = { epoch, bytes ->
                configReadyEpoch = epoch
                configBytes = bytes
            }
        )

        val handshake = ByteArray(69) { idx -> if (idx == 0) 0 else 0x55 }
        val sessionMeta = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
            .putLong(1L shl 63 or 720L).putInt(1280).array()
        val configPayload = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42)
        val configPkt = ByteBuffer.allocate(12 + configPayload.size).order(ByteOrder.BIG_ENDIAN)
            .putLong(1L shl 62).putInt(configPayload.size).put(configPayload).array()

        val wire = handshake + sessionMeta + configPkt
        // Feed in awkward tiny 17-byte slices to verify fragmentation safety
        var pos = 0
        while (pos < wire.size) {
            val end = minOf(wire.size, pos + 17)
            tracker.feed(wire.copyOfRange(pos, end))
            pos = end
        }

        val combinedPassthrough = passthroughs.reduce { acc, b -> acc + b }
        assertArrayEquals(handshake, combinedPassthrough)
        assertEquals(listOf(1), epochs)
        assertEquals(1, configReadyEpoch)
        assertArrayEquals(configPkt, configBytes)
    }
}
