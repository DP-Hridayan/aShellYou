package `in`.hridayan.ashell.core.common.domain.model

/**
 * Working modes for the Logcat screen's "This Device" tab.
 *
 * Stored separately from [in.hridayan.ashell.core.common.domain.model.localadb.LocalAdbWorkingMode] so users can run logcat
 * in a different mode than the shell screen (e.g. Shizuku logcat + root shell).
 * [sanitize] ensures legacy or restored backup values outside [ALL] fall back to [DEFAULT].
 */
object LogcatWorkingMode {
    /** Shizuku; full system log, no extra permission. */
    const val SHIZUKU = 1

    /** Root `su`; full system log, no extra permission. */
    const val ROOT = 2

    /** Own device over Wireless Debugging; no extra permission. */
    const val WIRELESS = 3

    const val DEFAULT = SHIZUKU

    val ALL: List<Int> = listOf(SHIZUKU, ROOT, WIRELESS)

    fun sanitize(mode: Int): Int = if (mode in ALL) mode else DEFAULT
}
