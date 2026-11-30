package `in`.hridayan.ashell.qstiles.data.executor

import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuCommandRunner
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuServiceState
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuUninstallOutcome
import `in`.hridayan.ashell.qstiles.domain.model.TileErrorType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

class ShizukuExecutorTest {

    @Test
    fun `strips adb transport flags and executes inner command`() = runTest {
        var executed = ""
        val runner = FakeShizukuRunner { cmd ->
            executed = cmd.last()
            FakeProcess(exitCode = 0, stdout = "ok\n")
        }
        val executor = ShizukuExecutor(runner).apply {
            appApkPathProvider = { "/data/app/base.apk" }
        }

        val result = executor.execute("adb -s emulator-5554 shell echo ok")

        assertTrue(result.isSuccess)
        assertEquals("echo ok", executed)
        assertEquals("ok", result.output)
    }

    @Test
    fun `transparently falls back to Binder uninstall when Android 17 blocks system app uninstall`() = runTest {
        val uninstArgs = mutableListOf<Any>()
        val runner = FakeShizukuRunner(
            onUninstall = { pkg, userId, keepData, versionCode ->
                uninstArgs.addAll(listOf(pkg, userId, keepData, versionCode))
                Result.success(ShizukuUninstallOutcome(true, "Success"))
            },
            onStart = {
                FakeProcess(
                    exitCode = 1,
                    stdout = "Failure [${ShellCompatConstants.ANDROID17_SYSTEM_UNINSTALL_BLOCK}]\n"
                )
            }
        )
        val executor = ShizukuExecutor(runner).apply {
            appApkPathProvider = { "/data/app/base.apk" }
        }

        val result = executor.execute("pm uninstall -k --user 0 com.google.android.calendar")

        assertTrue(result.isSuccess)
        assertEquals(TileErrorType.NONE, result.errorType)
        assertEquals("Success", result.output)
        assertEquals(listOf("com.google.android.calendar", 0, true, -1L), uninstArgs)
    }

    @Test
    fun `wraps compound script referencing pm uninstall and handles adb uninstall`() = runTest {
        val capturedCommands = mutableListOf<String>()
        val runner = FakeShizukuRunner(
            onStart = { cmd ->
                capturedCommands += cmd.last()
                FakeProcess(exitCode = 0, stdout = "Success\nDONE\n")
            }
        )
        val executor = ShizukuExecutor(runner).apply {
            appApkPathProvider = { "/data/app/base.apk" }
        }

        val compound = executor.execute("for p in com.a; do pm uninstall --user 0 \$p; done")
        assertTrue(compound.isSuccess)
        assertTrue(capturedCommands.last().contains("pm() {"))

        val adbUninst = executor.execute("adb uninstall --user 0 com.a")
        assertTrue(adbUninst.isSuccess)
        assertEquals("pm uninstall --user 0 com.a", capturedCommands.last())
    }

    @Test
    fun `appends non-root hint when pm hide hits MANAGE_USERS denial`() = runTest {
        val runner = FakeShizukuRunner {
            FakeProcess(
                exitCode = 1,
                stderr = "java.lang.SecurityException: requires android.permission.MANAGE_USERS"
            )
        }
        val executor = ShizukuExecutor(runner)

        val result = executor.execute("pm hide com.google.android.calendar")

        assertFalse(result.isSuccess)
        assertTrue(result.output.contains("pm disable-user --user 0"))
    }

    private class FakeShizukuRunner(
        private val onUninstall: (String, Int, Boolean, Long) -> Result<ShizukuUninstallOutcome> = { _, _, _, _ ->
            Result.success(ShizukuUninstallOutcome(true, "Success"))
        },
        private val onStart: (Array<String>) -> Process
    ) : ShizukuCommandRunner {
        override val state: StateFlow<ShizukuServiceState> = MutableStateFlow(ShizukuServiceState.Ready(2000))

        override suspend fun start(
            command: Array<String>,
            environment: Array<String>?,
            workingDirectory: String?
        ): Result<Process> = Result.success(onStart(command))

        override suspend fun warmUp(): Result<Unit> = Result.success(Unit)

        override suspend fun uninstallPackage(
            packageName: String,
            userId: Int,
            keepData: Boolean,
            versionCode: Long
        ): Result<ShizukuUninstallOutcome> = onUninstall(packageName, userId, keepData, versionCode)
    }

    private class FakeProcess(
        private val exitCode: Int,
        stdout: String = "",
        stderr: String = ""
    ) : Process() {
        private val input = ByteArrayInputStream(stdout.toByteArray())
        private val error = ByteArrayInputStream(stderr.toByteArray())
        private val output = ByteArrayOutputStream()

        override fun getOutputStream(): OutputStream = output
        override fun getInputStream(): InputStream = input
        override fun getErrorStream(): InputStream = error
        override fun waitFor(): Int = exitCode
        override fun exitValue(): Int = exitCode
        override fun destroy() = Unit
    }
}
