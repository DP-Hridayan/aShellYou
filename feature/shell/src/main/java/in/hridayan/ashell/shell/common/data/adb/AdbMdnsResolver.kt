package `in`.hridayan.ashell.shell.common.data.adb

import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val NO_KEEP_ALIVE_MS = 0L

object AdbMdnsResolver {
    fun selectBestHostAddress(addresses: List<InetAddress>): InetAddress? {
        val nonLoopback = addresses.filter { !it.isLoopbackAddress }
        return nonLoopback.firstOrNull { it is Inet4Address }
            ?: nonLoopback.firstOrNull { it is Inet6Address && !it.isLinkLocalAddress }
            ?: nonLoopback.firstOrNull()
    }

    fun extractBestHostAddress(addresses: List<InetAddress>): String? {
        return selectBestHostAddress(addresses)?.hostAddress?.substringBefore('%')
    }

    fun normalizeServiceType(serviceType: String): String {
        return serviceType
            .trim()
            .lowercase()
            .removeSuffix(".")
            .removeSuffix(".local")
            .removeSuffix(".")
            .removePrefix(".")
    }

    fun matchesAdbServiceType(actualType: String, expectedType: String): Boolean {
        val normalizedActual = normalizeServiceType(actualType)
        val normalizedExpected = normalizeServiceType(expectedType)
        return normalizedActual.isNotEmpty() &&
            normalizedExpected.isNotEmpty() &&
            (normalizedActual == normalizedExpected || normalizedActual.startsWith("$normalizedExpected."))
    }

    fun isLocalNetworkAddress(serviceHost: String): Boolean {
        return try {
            val localAddresses = NetworkInterface.getNetworkInterfaces()
                ?.let { Collections.list(it) }
                .orEmpty()
                .filter { it.isUp }
                .flatMap { Collections.list(it.inetAddresses) }
                .mapNotNull { it.hostAddress?.substringBefore('%') }
            serviceHost in localAddresses
        } catch (_: IOException) {
            false
        }
    }

    fun isPortInUse(ipAddress: String, port: Int): Boolean {
        return try {
            ServerSocket().use { socket ->
                socket.bind(InetSocketAddress(ipAddress, port), 1)
                false
            }
        } catch (_: IOException) {
            true
        }
    }

    fun createDiscardOnShutdownExecutor(): ExecutorService {
        return ThreadPoolExecutor(
            1,
            1,
            NO_KEEP_ALIVE_MS,
            TimeUnit.MILLISECONDS,
            LinkedBlockingQueue(),
            ThreadPoolExecutor.DiscardPolicy()
        )
    }

    fun createDiscardOnShutdownScheduledExecutor(poolSize: Int): ScheduledExecutorService {
        return ScheduledThreadPoolExecutor(poolSize, ThreadPoolExecutor.DiscardPolicy()).apply {
            executeExistingDelayedTasksAfterShutdownPolicy = false
        }
    }
}
