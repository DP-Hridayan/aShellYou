@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package `in`.hridayan.ashell.shell.internetadbshell.data.repository

import android.content.ContextWrapper
import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.RemoteFileStat
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.shell.AdbDuplexShellRunner
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.PmHelperDeployer
import `in`.hridayan.ashell.shell.common.data.adb.StringLookup
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.ParseAdbCommandUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class InternetAdbShellRepositoryTest {

    @Test
    fun `ls runs inside default storage directory using shell v2 non-pty output`() = runTest {
        val channel = FakeInternetChannel(supportsShellV2 = true) { _ ->
            v2Response(
                stdout = "__ASHELL_PID__101\nAlarms\nAndroid\nDCIM\n",
                stderr = "ls: restricted: Permission denied\n"
            )
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler))

        val lines = repo.execute("ls").toList()

        assertEquals(
            listOf("shell,v2,raw:echo __ASHELL_PID__\$\$; cd '/storage/emulated/0/' && ls"),
            channel.openedServices
        )
        assertEquals(
            listOf(
                OutputLine("Alarms", isError = false),
                OutputLine("Android", isError = false),
                OutputLine("DCIM", isError = false),
                OutputLine("ls: restricted: Permission denied", isError = true)
            ),
            lines
        )
    }

    @Test
    fun `cd probes remote directory persists state and resets on disconnect`() = runTest {
        val channel = FakeInternetChannel(supportsShellV2 = true) { service ->
            when {
                service.contains("__ASHELL_CD__") -> v2Response(stdout = "__ASHELL_PID__10\n__ASHELL_CD__/sdcard/DCIM\n")
                else -> v2Response(stdout = "__ASHELL_PID__11\nCamera\n")
            }
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler))

        val cdLines = repo.execute("cd /sdcard/DCIM").toList()
        val lsLines = repo.execute("ls").toList()

        assertEquals(listOf(OutputLine("Changed directory to: /sdcard/DCIM")), cdLines)
        assertEquals(listOf(OutputLine("Camera")), lsLines)
        assertEquals(
            "shell,v2,raw:echo __ASHELL_PID__\$\$; cd '/sdcard/DCIM' && ls",
            channel.openedServices.last()
        )

        // Switching to a new peer resets currentDir back to /storage/emulated/0/
        channel.connectionState.value = ExternalDeviceState.Connected("peer-2", "Pixel 9")
        repo.execute("ls").toList()
        assertEquals(
            "shell,v2,raw:echo __ASHELL_PID__\$\$; cd '/storage/emulated/0/' && ls",
            channel.openedServices.last()
        )
    }

    @Test
    fun `adb exec-out uses raw exec service without cd prefix`() = runTest {
        val channel = FakeInternetChannel(supportsShellV2 = true) { _ ->
            rawTextResponse("first\r\nsecond\n")
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler))

        val lines = repo.execute("adb exec-out screencap").toList()

        assertEquals(listOf("exec:screencap"), channel.openedServices)
        assertEquals(listOf(OutputLine("first"), OutputLine("second")), lines)
    }

    @Test
    fun `adb devices and unsupported commands follow Wi-Fi ADB formatting`() = runTest {
        val channel = FakeInternetChannel(supportsShellV2 = true) { _ -> v2Response("") }
        val internetRepo = FakeInternetRepository().apply {
            currentDevice.value = InternetAdbDevice(
                peerId = "PEER-ABC",
                deviceName = "Pixel 8 Pro",
                serialNumber = "ABC123"
            )
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler), internetRepo)

        val devices = repo.execute("adb devices -l").toList()
        val push = repo.execute("adb push a b").toList()

        assertEquals(
            listOf(
                OutputLine("List of devices attached"),
                OutputLine("ABC123\tdevice model:Pixel_8_Pro transport_id:1")
            ),
            devices
        )
        assertEquals(
            listOf(
                OutputLine("adb push is not supported over this connection", isError = true),
                OutputLine("Use the File Browser to transfer files.", isError = false)
            ),
            push
        )
    }

    @Test
    fun `pm uninstall deploys helper and retries when Android 17 blocks system uninstall`() = runTest {
        val helperJar = ByteArray(16) { 7 }
        val channel = FakeInternetChannel(supportsShellV2 = true) { service ->
            when {
                service.contains("app_process") -> v2Response(stdout = "__ASHELL_PID__31\nSuccess\n")
                else -> v2Response(
                    stdout = "__ASHELL_PID__30\nFailure [${ShellCompatConstants.ANDROID17_SYSTEM_UNINSTALL_BLOCK}]\n"
                )
            }
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler), helperJar = helperJar)

        val lines = repo.execute("pm uninstall --user 0 com.example.app").toList()

        assertEquals(listOf("/data/local/tmp/ashell-pm-helper-test.jar"), channel.pushedPaths)
        assertEquals(listOf(OutputLine("Success")), lines)
    }

    @Test
    fun `abortShell terminates active v2 stream without connection lost error`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val channel = FakeInternetChannel(supportsShellV2 = true) { service ->
            if (service.contains("kill -s HUP")) {
                v2Response("")
            } else {
                BlockingSecondReadDuplexStream(
                    firstChunk = v2Packet(ID_STDOUT, "__ASHELL_PID__654\nline1\n"),
                    gate = gate
                )
            }
        }
        val repo = createRepository(channel, StandardTestDispatcher(testScheduler))
        val lines = mutableListOf<OutputLine>()

        val job = launch { repo.execute("ping 127.0.0.1").toList(lines) }
        advanceUntilIdle()
        repo.abortShell()
        gate.complete(Unit)
        advanceUntilIdle()
        job.join()

        assertEquals(listOf(OutputLine("line1")), lines)
        assertTrue(channel.openedServices.any { it.contains("kill -s HUP -- -654") })
    }

    private fun createRepository(
        channel: FakeInternetChannel,
        dispatcher: TestDispatcher,
        internetRepo: FakeInternetRepository = FakeInternetRepository(),
        helperJar: ByteArray = ByteArray(8)
    ): InternetAdbShellRepository = InternetAdbShellRepository(
        context = ContextWrapper(null),
        channel = channel,
        internetAdbRepository = internetRepo,
        parseAdbCommandUseCase = ParseAdbCommandUseCase(),
        pmHelperDeployer = PmHelperDeployer(
            jarSource = { helperJar },
            remotePath = "/data/local/tmp/ashell-pm-helper-test.jar",
            remotePrefix = "/data/local/tmp/ashell-pm-helper",
            ioDispatcher = dispatcher
        ),
        ioDispatcher = dispatcher,
        probeTimeoutMs = 1_000L,
        runner = AdbDuplexShellRunner(dispatcher),
        strings = testStrings()
    )

    private class FakeInternetChannel(
        override val supportsShellV2: Boolean,
        private val streamFactory: (String) -> AdbDuplexStream
    ) : ExternalDeviceChannel {
        val openedServices = mutableListOf<String>()
        val pushedPaths = mutableListOf<String>()
        override var isConnected: Boolean = true
        override val connectionState = MutableStateFlow<ExternalDeviceState>(
            ExternalDeviceState.Connected("peer-1", "Pixel")
        )

        override suspend fun openStream(
            service: String,
            ioDispatcher: CoroutineDispatcher
        ): Result<AdbDuplexStream> {
            openedServices += service
            return Result.success(streamFactory(service))
        }

        override suspend fun stat(remotePath: String): Result<RemoteFileStat> =
            Result.success(RemoteFileStat(exists = false, sizeBytes = 0L))

        override suspend fun push(source: InputStream, remotePath: String, mode: Int): Result<Unit> {
            pushedPaths += remotePath
            return Result.success(Unit)
        }
    }

    private class FakeInternetRepository : InternetAdbRepository {
        override val state = MutableStateFlow<InternetAdbState>(InternetAdbState.Idle)
        override val currentDevice = MutableStateFlow<InternetAdbDevice?>(null)
        override suspend fun startHostSession(relayUrl: String, preferDirectP2p: Boolean) = error("unused")
        override suspend fun rotateHostPin() = error("unused")
        override suspend fun stopHostSession() = Unit
        override suspend fun connectWithSessionAndPin(
            sessionId: String,
            pinCode: String,
            relayUrl: String,
            transportPreference: InternetAdbTransportMode,
            saveAsTrusted: Boolean
        ) = error("unused")
        override suspend fun connectWithInvite(
            invite: InternetAdbInvite,
            transportPreference: InternetAdbTransportMode,
            saveAsTrusted: Boolean
        ) = error("unused")
        override suspend fun reconnectTrustedDevice(peerId: String) = error("unused")
        override suspend fun disconnectClient() = Unit
        override suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth> = error("unused")
        override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> = emptyFlow()
        override fun resetErrorState() = Unit
    }

    private fun testStrings(): StringLookup = object : StringLookup {
        override fun get(resId: Int): String = when (resId) {
            R.string.adb_not_connected -> "ADB not connected"
            R.string.shell_connection_lost -> "Connection to the device was lost"
            R.string.adb_hint_use_file_browser -> "Use the File Browser to transfer files."
            else -> "res#$resId"
        }

        override fun get(resId: Int, arg: Any): String = when (resId) {
            R.string.changed_directory_to -> "Changed directory to: $arg"
            R.string.no_such_directory -> "No such directory: $arg"
            R.string.adb_unsupported_command -> "adb $arg is not supported over this connection"
            else -> "res#$resId:$arg"
        }
    }

    private class BlockingSecondReadDuplexStream(
        private val firstChunk: ByteArray,
        private val gate: CompletableDeferred<Unit>
    ) : AdbDuplexStream {
        private var sentFirst = false
        private var closedFlag = false
        override val isClosed: Boolean get() = closedFlag

        override suspend fun read(): ByteArray {
            if (!sentFirst) {
                sentFirst = true
                return firstChunk
            }
            gate.await()
            closedFlag = true
            throw IOException("Aborted")
        }

        override suspend fun write(data: ByteArray) = Unit
        override fun close() {
            closedFlag = true
        }
    }

    private companion object {
        const val ID_STDOUT: Byte = 1
        const val ID_STDERR: Byte = 2
        const val ID_EXIT: Byte = 3

        fun v2Response(stdout: String, stderr: String = ""): AdbDuplexStream {
            val payload = v2Packet(ID_STDOUT, stdout) +
                (if (stderr.isNotEmpty()) v2Packet(ID_STDERR, stderr) else ByteArray(0)) +
                byteArrayOf(ID_EXIT, 1, 0, 0, 0, 0)
            return OneShotDuplexStream(payload)
        }

        fun rawTextResponse(text: String): AdbDuplexStream = OneShotDuplexStream(text.toByteArray())

        fun v2Packet(id: Byte, text: String): ByteArray {
            val payload = text.toByteArray()
            val size = payload.size
            return byteArrayOf(
                id,
                (size and 0xFF).toByte(),
                (size shr 8 and 0xFF).toByte(),
                (size shr 16 and 0xFF).toByte(),
                (size shr 24 and 0xFF).toByte()
            ) + payload
        }
    }

    private class OneShotDuplexStream(private val payload: ByteArray) : AdbDuplexStream {
        private var readOnce = false
        private var closedFlag = false
        override val isClosed: Boolean get() = closedFlag

        override suspend fun read(): ByteArray {
            if (!readOnce) {
                readOnce = true
                return payload
            }
            closedFlag = true
            throw IOException("EOF")
        }

        override suspend fun write(data: ByteArray) = Unit
        override fun close() {
            closedFlag = true
        }
    }
}
