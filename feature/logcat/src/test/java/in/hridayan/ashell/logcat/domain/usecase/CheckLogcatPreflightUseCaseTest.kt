package `in`.hridayan.ashell.logcat.domain.usecase

import `in`.hridayan.ashell.core.common.domain.model.LogcatWorkingMode
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbDevice
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.logcat.domain.model.LogcatPreflightResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

private const val LEGACY_READ_LOGS_MODE = 0
private const val ADB_PORT = 5555

private class FakeShellRepository(
    private val shizukuPermission: Boolean = false,
    private val rootAccess: Boolean = false,
) : ShellRepository {
    override fun hasShizukuPermission(): Boolean = shizukuPermission
    override fun shizukuPermissionState(): StateFlow<Boolean> = MutableStateFlow(shizukuPermission)
    override fun requestShizukuPermission() = Unit
    override fun refreshShizukuPermission() = Unit
    override fun hasRootAccess(): Boolean = rootAccess
    override suspend fun executeBasicCommand(command: String): Flow<OutputLine> = emptyFlow()
    override suspend fun executeRootCommand(command: String): Flow<OutputLine> = emptyFlow()
    override suspend fun executeShizukuCommand(command: String): Flow<OutputLine> = emptyFlow()
    override fun stopCommand() = Unit
}

class CheckLogcatPreflightUseCaseTest {

    @Before
    fun setUp() {
        WifiAdbConnection.reset()
    }

    @After
    fun tearDown() {
        WifiAdbConnection.reset()
    }

    @Test
    fun `shizuku mode reports ShizukuUnavailable when binder is down`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository()) { false }
        assertEquals(LogcatPreflightResult.ShizukuUnavailable, useCase.check(LogcatWorkingMode.SHIZUKU))
    }

    @Test
    fun `shizuku mode reports ShizukuPermissionDenied when permission is missing`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository(shizukuPermission = false)) { true }
        assertEquals(LogcatPreflightResult.ShizukuPermissionDenied, useCase.check(LogcatWorkingMode.SHIZUKU))
    }

    @Test
    fun `shizuku mode reports Ready when binder is alive and permission is granted`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository(shizukuPermission = true)) { true }
        assertEquals(LogcatPreflightResult.Ready, useCase.check(LogcatWorkingMode.SHIZUKU))
    }

    @Test
    fun `root mode reports Ready when root is available`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository(rootAccess = true)) { false }
        assertEquals(LogcatPreflightResult.Ready, useCase.check(LogcatWorkingMode.ROOT))
    }

    @Test
    fun `root mode reports RootUnavailable when su is unavailable`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository(rootAccess = false)) { false }
        assertEquals(LogcatPreflightResult.RootUnavailable, useCase.check(LogcatWorkingMode.ROOT))
    }

    @Test
    fun `wireless mode reports WirelessNotConnected when own device is disconnected`() = runTest {
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository()) { false }
        assertEquals(LogcatPreflightResult.WirelessNotConnected, useCase.check(LogcatWorkingMode.WIRELESS))
    }

    @Test
    fun `wireless mode reports Ready when own device is connected`() = runTest {
        val device = WifiAdbDevice(ip = "127.0.0.1", port = ADB_PORT, isOwnDevice = true)
        WifiAdbConnection.setCurrentDevice(device)
        WifiAdbConnection.setDeviceConnected(device.id, "${device.ip}:${device.port}")
        val useCase = CheckLogcatPreflightUseCase(FakeShellRepository()) { false }
        assertEquals(LogcatPreflightResult.Ready, useCase.check(LogcatWorkingMode.WIRELESS))
    }

    @Test
    fun `legacy mode 0 routes to Shizuku preflight instead of returning Ready`() = runTest {
        val unavailableUseCase = CheckLogcatPreflightUseCase(FakeShellRepository()) { false }
        assertEquals(LogcatPreflightResult.ShizukuUnavailable, unavailableUseCase.check(LEGACY_READ_LOGS_MODE))

        val deniedUseCase = CheckLogcatPreflightUseCase(FakeShellRepository(shizukuPermission = false)) { true }
        assertEquals(LogcatPreflightResult.ShizukuPermissionDenied, deniedUseCase.check(LEGACY_READ_LOGS_MODE))
    }
}
