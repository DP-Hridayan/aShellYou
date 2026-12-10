package `in`.hridayan.ashell.mirror.data.decoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamCountersTest {

    @Test
    fun `one-way queueing tracker stays clean across idle gaps and measures standing backlog`() {
        var nowMs = 10_000L
        val counters = StreamCounters(clockMs = { nowMs })
        counters.onSessionStarted()

        // Warmup frames + clean baseline
        counters.onPacketArrival(isConfig = false, ptsMicros = 1_000_000L)
        nowMs += 33L
        counters.onPacketArrival(isConfig = false, ptsMicros = 1_033_000L)
        nowMs += 33L
        counters.onPacketArrival(isConfig = false, ptsMicros = 1_066_000L)

        // Idle screen pause of 500ms: both PTS and arrival advance by 500ms -> zero queuing delay
        nowMs += 500L
        counters.onPacketArrival(isConfig = false, ptsMicros = 1_566_000L)
        assertEquals(0L, counters.drain().queueDelayMs)

        // Network bufferbloat: PTS advanced only 33ms while arrival took 240ms (+207ms standing queue)
        nowMs += 240L
        counters.onPacketArrival(isConfig = false, ptsMicros = 1_599_000L)
        assertTrue(counters.drain().queueDelayMs >= 200L)
    }
}
