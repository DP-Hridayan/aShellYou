package `in`.hridayan.ashell.logcat.data.emitter

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.model.LogcatWorkingMode
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuCommandRunner
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuServiceState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertSame
import org.junit.Test

private const val LEGACY_READ_LOGS_MODE = 0
private const val UNKNOWN_MODE = 99

private class FakeShizukuCommandRunner : ShizukuCommandRunner {
    override val state: StateFlow<ShizukuServiceState> = MutableStateFlow(ShizukuServiceState.Idle)

    override suspend fun start(
        command: Array<String>,
        environment: Array<String>?,
        workingDirectory: String?,
    ): Result<Process> = Result.failure(UnsupportedOperationException())

    override suspend fun warmUp(): Result<Unit> = Result.success(Unit)
}

private class FakeExternalDeviceShell : ExternalDeviceShell {
    override val isConnected: Boolean = false

    override fun execute(command: String): Flow<String> = emptyFlow()
}

class LogcatEmitterFactoryTest {

    private val shizuku = ShizukuLogcatEmitter(FakeShizukuCommandRunner())
    private val root = RootLogcatEmitter()
    private val wireless = WifiAdbOwnLogcatEmitter(FakeExternalDeviceShell())
    private val otg = OtgLogcatEmitter(FakeExternalDeviceShell())
    private val wifiAdb = WifiAdbLogcatEmitter(FakeExternalDeviceShell())
    private val internetAdb = InternetAdbLogcatEmitter(FakeExternalDeviceShell())
    private val factory = LogcatEmitterFactory(shizuku, root, wireless, otg, wifiAdb, internetAdb)

    @Test
    fun `forMode selects matching emitter for each supported mode`() {
        assertSame(shizuku, factory.forMode(LogcatWorkingMode.SHIZUKU))
        assertSame(root, factory.forMode(LogcatWorkingMode.ROOT))
        assertSame(wireless, factory.forMode(LogcatWorkingMode.WIRELESS))
    }

    @Test
    fun `forMode falls back to shizuku for legacy and unknown modes`() {
        assertSame(shizuku, factory.forMode(LEGACY_READ_LOGS_MODE))
        assertSame(shizuku, factory.forMode(-1))
        assertSame(shizuku, factory.forMode(UNKNOWN_MODE))
    }
}
