package `in`.hridayan.ashell.core.common.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val LEGACY_READ_LOGS_MODE = 0

class LogcatWorkingModeTest {

    @Test
    fun `default is Shizuku and belongs to offered modes`() {
        assertEquals(LogcatWorkingMode.SHIZUKU, LogcatWorkingMode.DEFAULT)
        assertTrue(LogcatWorkingMode.DEFAULT in LogcatWorkingMode.ALL)
    }

    @Test
    fun `every offered mode sanitizes to itself`() {
        LogcatWorkingMode.ALL.forEach { mode ->
            assertEquals(mode, LogcatWorkingMode.sanitize(mode))
        }
    }

    @Test
    fun `legacy and unknown modes fall back to default`() {
        listOf(LEGACY_READ_LOGS_MODE, -1, 4, Int.MAX_VALUE, Int.MIN_VALUE).forEach { mode ->
            assertEquals(LogcatWorkingMode.DEFAULT, LogcatWorkingMode.sanitize(mode))
        }
    }
}
