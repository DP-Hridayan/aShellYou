package `in`.hridayan.ashell.ai.domain.tool.builtin

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.cgutman.adblib.AdbConnection
import `in`.hridayan.ashell.ai.domain.repository.CommandPermissionRepository
import `in`.hridayan.ashell.ai.domain.tool.CommandExecutionManager
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.localadb.LocalAdbWorkingMode
import `in`.hridayan.ashell.core.common.domain.repository.AiConnectionStateProvider
import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecuteCommandToolTest {

    @Test
    fun `tcpip mode executes through executeTcpIpCommand instead of executeWifiCommand`() = runTest {
        val aiProvider = RecordingAiConnectionStateProvider(
            tcpIpResult = flowOf(OutputLine("Success", isError = false))
        )
        val tool = createTool(mode = LocalAdbWorkingMode.TCPIP, aiProvider = aiProvider)

        val result = tool.execute(buildJsonObject { put("command", "ls /sdcard") })

        assertEquals("ls /sdcard", aiProvider.lastTcpIpCommand)
        assertNull(aiProvider.lastWifiCommand)
        assertTrue(result.contains("Success"))
    }

    @Test
    fun `normalizes adb shell prefix and adb uninstall before executing in tcpip and shizuku`() = runTest {
        val aiProvider = RecordingAiConnectionStateProvider(
            tcpIpResult = flowOf(OutputLine("Success", isError = false))
        )
        val shellRepo = RecordingShellRepository()

        val tcpipTool = createTool(
            mode = LocalAdbWorkingMode.TCPIP,
            aiProvider = aiProvider,
            shellRepo = shellRepo
        )
        tcpipTool.execute(buildJsonObject { put("command", "adb -s emulator-5554 shell ls") })
        assertEquals("ls", aiProvider.lastTcpIpCommand)

        val shizukuTool = createTool(
            mode = LocalAdbWorkingMode.SHIZUKU,
            aiProvider = aiProvider,
            shellRepo = shellRepo
        )
        shizukuTool.execute(
            buildJsonObject { put("command", "adb uninstall --user 0 com.google.android.calendar") }
        )
        assertEquals("pm uninstall --user 0 com.google.android.calendar", shellRepo.lastShizukuCommand)
    }

    private fun createTool(
        mode: Int,
        aiProvider: AiConnectionStateProvider = RecordingAiConnectionStateProvider(),
        shellRepo: ShellRepository = RecordingShellRepository()
    ): ExecuteCommandTool {
        val permRepo = object : CommandPermissionRepository {
            override suspend fun isCommandAlwaysAllowed(command: String): Boolean = true
            override suspend fun setCommandAlwaysAllowed(command: String, isAllowed: Boolean) = Unit
            override suspend fun clearPermission(command: String) = Unit
        }
        val otgRepo = object : OtgRepository {
            override fun searchDevices() = Unit
            override fun disconnect() = Unit
            override fun runOtgCommand(command: String): Flow<OutputLine> = emptyFlow()
            override fun stopCommand() = Unit
            override fun isConnected(): Boolean = false
            override fun getAdbConnection(): AdbConnection? = null
        }
        val settingsRepo = object : SettingsRepository {
            override val preferences: Flow<Preferences> = flowOf(emptyPreferences())
            override fun getBoolean(key: SettingsKeys<Boolean>): Flow<Boolean> = flowOf(key.default)
            override suspend fun setBoolean(key: SettingsKeys<Boolean>, value: Boolean) = Unit
            override suspend fun toggleSetting(key: SettingsKeys<Boolean>) = Unit
            override fun getInt(key: SettingsKeys<Int>): Flow<Int> =
                flowOf(if (key == SettingsKeys.LocalAdbWorkingMode) mode else key.default)
            override suspend fun setInt(key: SettingsKeys<Int>, value: Int) = Unit
            override fun getFloat(key: SettingsKeys<Float>): Flow<Float> = flowOf(key.default)
            override suspend fun setFloat(key: SettingsKeys<Float>, value: Float) = Unit
            override fun getString(key: SettingsKeys<String>): Flow<String> = flowOf(key.default)
            override suspend fun setString(key: SettingsKeys<String>, value: String) = Unit
            override fun getAllDefaultSettings(): Map<String, Any?> = emptyMap()
            override fun getPreserveKeys(): Set<String> = emptySet()
            override suspend fun getCurrentSettings(): Map<String, Any?> = emptyMap()
            override suspend fun resetAndRestoreDefaults(): Boolean = true
        }
        return ExecuteCommandTool(
            commandExecutionManager = CommandExecutionManager(permRepo),
            shellRepository = shellRepo,
            settingsRepository = settingsRepo,
            otgRepository = otgRepo,
            aiConnectionStateProvider = aiProvider
        )
    }

    private class RecordingShellRepository : ShellRepository {
        var lastShizukuCommand: String? = null

        override fun hasShizukuPermission(): Boolean = true
        override fun shizukuPermissionState(): StateFlow<Boolean> = MutableStateFlow(true)
        override fun requestShizukuPermission() = Unit
        override fun refreshShizukuPermission() = Unit
        override fun hasRootAccess(): Boolean = false

        override suspend fun executeBasicCommand(command: String): Flow<OutputLine> =
            flowOf(OutputLine("basic", isError = false))

        override suspend fun executeRootCommand(command: String): Flow<OutputLine> =
            flowOf(OutputLine("root", isError = false))

        override suspend fun executeShizukuCommand(command: String): Flow<OutputLine> {
            lastShizukuCommand = command
            return flowOf(OutputLine("Success", isError = false))
        }

        override fun stopCommand() = Unit
    }

    private class RecordingAiConnectionStateProvider(
        private val tcpIpResult: Flow<OutputLine> = emptyFlow()
    ) : AiConnectionStateProvider {
        var lastWifiCommand: String? = null
        var lastTcpIpCommand: String? = null

        override fun getWifiConnectedDeviceName(): String? = null
        override fun isWifiOwnDevice(): Boolean = false
        override fun getWifiPairedDevices(): List<String> = emptyList()
        override fun executeWifiCommand(command: String): Flow<OutputLine> {
            lastWifiCommand = command
            return emptyFlow()
        }
        override fun stopWifiCommand() = Unit
        override fun executeTcpIpCommand(command: String): Flow<OutputLine> {
            lastTcpIpCommand = command
            return tcpIpResult
        }
        override fun stopTcpIpCommand() = Unit
    }
}
