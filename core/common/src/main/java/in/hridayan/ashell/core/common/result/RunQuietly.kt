package `in`.hridayan.ashell.core.common.result

import kotlinx.coroutines.CancellationException

/**
 * Executes [block] for its side effects and suppresses any non-cancellation [Throwable],
 * rethrowing [CancellationException] so structured concurrency cancellation is preserved.
 */
@Suppress("TooGenericExceptionCaught")
inline fun runQuietly(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
    }
}
