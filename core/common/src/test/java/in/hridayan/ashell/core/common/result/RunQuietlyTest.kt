package `in`.hridayan.ashell.core.common.result

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RunQuietlyTest {

    @Test
    fun `executes block normally when no exception is thrown`() {
        var executed = false

        runQuietly { executed = true }

        assertTrue(executed)
    }

    @Test
    fun `suppresses non-cancellation failures`() {
        runQuietly { throw IOException("stream already closed") }
        runQuietly { throw ExceptionInInitializerError("unmocked android binder") }
    }

    @Test(expected = CancellationException::class)
    fun `rethrows CancellationException instead of swallowing it`() {
        runQuietly { throw CancellationException("job cancelled") }
    }

    @Test
    fun `coroutine cancellation propagates cleanly out of runQuietly`() = runTest {
        var afterCleanup = false

        val deferred = async {
            runQuietly {
                awaitCancellation()
            }
            afterCleanup = true
        }

        testScheduler.advanceUntilIdle()
        deferred.cancel()
        testScheduler.advanceUntilIdle()

        assertTrue(deferred.isCancelled)
        assertTrue(!afterCleanup)
    }
}
