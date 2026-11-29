package `in`.hridayan.ashell.qstiles.data.executor

import org.junit.Assert.assertEquals
import org.junit.Test

class RootExecutorTest {

    @Test
    fun `normalizes adb shell prefixes and adb uninstall for root execution`() {
        val executor = RootExecutor()

        assertEquals("id", executor.normalizeForRoot("adb -s emulator-5554 shell id"))
        assertEquals(
            "pm uninstall -k --user 0 com.example.app",
            executor.normalizeForRoot("adb uninstall -k --user 0 com.example.app")
        )
    }
}
