package `in`.hridayan.ashell.internetadb.data.session

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.utils.TcpIpUtils
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

private const val LOOPBACK_HOST = "127.0.0.1"
private const val PORT_PROBE_TIMEOUT_MS = 350
private const val DAEMON_RESTART_DELAY_MS = 650L
private const val CMD_ENABLE_TCPIP = "setprop service.adb.tcp.port 5555 && stop adbd && start adbd"
private const val CMD_REVERT_USB = "setprop service.adb.tcp.port -1 && stop adbd && start adbd"

/**
 * Probes and manages local `127.0.0.1:5555` ADB daemon readiness on a Host device so mobile-data
 * Internet ADB hosting works only when explicitly enabled and offers 1-tap revert to USB mode.
 */
@Singleton
class HostTcpIpHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val shellRepository: ShellRepository
) {

    fun isDebuggingRestrictedByPolicy(): Boolean = TcpIpUtils.isDebuggingRestrictedByPolicy(context)

    fun resolveTcpIpPreconditionEvent(): WifiAdbEvent? = TcpIpUtils.resolveUnavailableEvent(context)

    suspend fun isLocalTcpPortOpen(port: Int = InternetAdbConst.HOST_TCP_PORT): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(LOOPBACK_HOST, port), PORT_PROBE_TIMEOUT_MS)
                    true
                }
            } catch (_: IOException) {
                false
            }
        }

    fun hasPrivilegedShell(): Boolean =
        shellRepository.hasShizukuPermission() || shellRepository.hasRootAccess()

    suspend fun enableTcpIp5555(): Result<Boolean> {
        if (isLocalTcpPortOpen()) return Result.success(true)
        val ran = runPrivilegedCommand(CMD_ENABLE_TCPIP)
        if (!ran) {
            return Result.failure(
                InternetAdbException(InternetAdbError.HostAdbdUnavailable(tcpIpSupported = false))
            )
        }
        delay(DAEMON_RESTART_DELAY_MS)
        return if (isLocalTcpPortOpen()) {
            Result.success(true)
        } else {
            Result.failure(
                InternetAdbException(InternetAdbError.HostAdbdUnavailable(tcpIpSupported = true))
            )
        }
    }

    suspend fun revertToUsbMode(): Result<Boolean> {
        val ran = runPrivilegedCommand(CMD_REVERT_USB)
        if (!ran) {
            return Result.failure(
                InternetAdbException(InternetAdbError.HostAdbdUnavailable(tcpIpSupported = false))
            )
        }
        delay(DAEMON_RESTART_DELAY_MS)
        return Result.success(!isLocalTcpPortOpen())
    }

    private suspend fun runPrivilegedCommand(command: String): Boolean = when {
        shellRepository.hasShizukuPermission() -> {
            shellRepository.executeShizukuCommand(command).collect()
            true
        }

        shellRepository.hasRootAccess() -> {
            shellRepository.executeRootCommand(command).collect()
            true
        }

        else -> false
    }
}
