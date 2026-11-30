package `in`.hridayan.ashell.core.shizuku.domain

import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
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

class ShizukuA17FallbackTest {

    private val spec = UninstallCommandSpec(
        packageName = "com.google.android.calendar",
        userId = 0,
        userArg = "0",
        keepData = true,
        versionCode = -1L,
        isExplicitUser = true
    )

    @Test
    fun `prefers Binder uninstallPackage and skips app_process start`() = runTest {
        var startCalled = false
        val runner = FakeRunner(
            uninstallResult = Result.success(ShizukuUninstallOutcome(true, "Success")),
            onStart = {
                startCalled = true
                Result.failure(IllegalStateException("should not run"))
            }
        )

        val outcome = ShizukuA17Fallback.resolveUninstall(runner, spec, "/data/app/base.apk")

        assertEquals(ShizukuUninstallOutcome(true, "Success"), outcome)
        assertFalse(startCalled)
    }

    @Test
    fun `falls back to app_process via base apk when Binder uninstall fails`() = runTest {
        var startedCommand: List<String> = emptyList()
        val runner = FakeRunner(
            uninstallResult = Result.failure(ShizukuServiceError.ProcessStartFailed(null)),
            onStart = { cmd ->
                startedCommand = cmd.toList()
                Result.success(FakeOutputProcess(exitCode = 0, stdout = "Success\n"))
            }
        )

        val outcome = ShizukuA17Fallback.resolveUninstall(runner, spec, "/data/app/base.apk")

        assertEquals(ShizukuUninstallOutcome(true, "Success"), outcome)
        assertEquals("sh", startedCommand[0])
        assertEquals("-c", startedCommand[1])
        assertTrue(startedCommand[2].contains("CLASSPATH='/data/app/base.apk'"))
        assertTrue(startedCommand[2].contains("--user 0"))
        assertTrue(startedCommand[2].contains("-k"))
        assertTrue(startedCommand[2].contains("com.google.android.calendar"))
    }

    @Test
    fun `returns internal error when both Binder uninstall and apkPath are unavailable`() = runTest {
        val runner = FakeRunner(
            uninstallResult = Result.failure(ShizukuServiceError.BinderMissing),
            onStart = { Result.failure(ShizukuServiceError.BinderMissing) }
        )

        val outcome = ShizukuA17Fallback.resolveUninstall(runner, spec, "")

        assertFalse(outcome.succeeded)
        assertTrue(outcome.message.contains("Failure"))
    }

    private class FakeRunner(
        private val uninstallResult: Result<ShizukuUninstallOutcome>,
        private val onStart: (Array<String>) -> Result<Process>
    ) : ShizukuCommandRunner {
        override val state: StateFlow<ShizukuServiceState> = MutableStateFlow(ShizukuServiceState.Idle)

        override suspend fun start(
            command: Array<String>,
            environment: Array<String>?,
            workingDirectory: String?
        ): Result<Process> = onStart(command)

        override suspend fun warmUp(): Result<Unit> = Result.success(Unit)

        override suspend fun uninstallPackage(
            packageName: String,
            userId: Int,
            keepData: Boolean,
            versionCode: Long
        ): Result<ShizukuUninstallOutcome> = uninstallResult
    }

    private class FakeOutputProcess(
        private val exitCode: Int,
        stdout: String
    ) : Process() {
        private val input = ByteArrayInputStream(stdout.toByteArray())
        private val error = ByteArrayInputStream(ByteArray(0))
        private val output = ByteArrayOutputStream()

        override fun getOutputStream(): OutputStream = output
        override fun getInputStream(): InputStream = input
        override fun getErrorStream(): InputStream = error
        override fun waitFor(): Int = exitCode
        override fun exitValue(): Int = exitCode
        override fun destroy() = Unit
    }
}
