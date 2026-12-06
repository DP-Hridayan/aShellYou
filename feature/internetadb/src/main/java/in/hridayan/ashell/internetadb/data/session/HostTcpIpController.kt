package `in`.hridayan.ashell.internetadb.data.session

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst

/**
 * Probes and manages local loopback ADB TCP (`127.0.0.1:5555`) readiness on a Host device.
 */
interface HostTcpIpController {
    fun isDebuggingRestrictedByPolicy(): Boolean
    fun isDeveloperOptionsEnabled(): Boolean
    suspend fun isLocalTcpPortOpen(port: Int = InternetAdbConst.HOST_TCP_PORT): Boolean
    fun hasPrivilegedShell(): Boolean
    suspend fun enableTcpIp5555(): Result<Boolean>
    suspend fun revertToUsbMode(): Result<Boolean>
}
