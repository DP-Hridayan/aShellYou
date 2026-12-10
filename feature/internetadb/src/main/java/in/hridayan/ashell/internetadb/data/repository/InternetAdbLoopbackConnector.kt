package `in`.hridayan.ashell.internetadb.data.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.adb.InternetAdbConnectionManager
import `in`.hridayan.ashell.internetadb.data.tunnel.EncryptedTunnelMux
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

private const val TAG = "InternetAdbClient"
private const val LOOPBACK_HOST = "127.0.0.1"
private const val REMOTE_ERROR_SETTLE_MS = 60L
private const val LOOPBACK_RETRY_DELAY_MS = 120L
private const val METADATA_QUERY_TIMEOUT_MS = 4_000L
private const val METADATA_LINE_COUNT = 3
private const val SHELL_METADATA_CMD =
    "shell:getprop ro.product.model; getprop ro.build.version.release; getprop ro.serialno"

internal data class RemoteDeviceMetadata(
    val model: String = "",
    val androidVersion: String = "",
    val serialNumber: String? = null
)

internal class InternetAdbLoopbackConnector(
    private val adbManager: InternetAdbConnectionManager,
    private val appLogger: AppLogger,
    private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun connect(port: Int, mux: EncryptedTunnelMux): InternetAdbError? =
        withContext(ioDispatcher) {
            val firstError = attemptLoopbackConnect(port, mux)
            val canRetry = firstError != null &&
                firstError is InternetAdbError.TransportDisconnected &&
                !mux.isClosed.value &&
                mux.lastRemoteError.value == null
            if (!canRetry) return@withContext firstError
            appLogger.w(TAG, "Retrying loopback ADB connect once on $LOOPBACK_HOST:$port after transient reset")
            delay(LOOPBACK_RETRY_DELAY_MS)
            attemptLoopbackConnect(port, mux)
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun attemptLoopbackConnect(port: Int, mux: EncryptedTunnelMux): InternetAdbError? {
        val started = System.currentTimeMillis()
        return try {
            if (adbManager.isConnected) adbManager.disconnect()
            appLogger.d(TAG, "Loopback ADB connect $LOOPBACK_HOST:$port timeoutMs=${adbManager.timeout}")
            val ok = adbManager.connect(LOOPBACK_HOST, port)
            appLogger.d(TAG, "Loopback ADB ok=$ok ms=${System.currentTimeMillis() - started}")
            if (ok) null else unresolvedAuthError(mux)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AdbAuthenticationFailedException) {
            appLogger.w(TAG, "ADB auth failed on $LOOPBACK_HOST:$port", e)
            InternetAdbError.AuthenticationFailed(
                detail = "USB debugging authorization was rejected on the host device."
            )
        } catch (e: Exception) {
            appLogger.w(TAG, "Loopback ADB connect failed on $LOOPBACK_HOST:$port", e)
            delay(REMOTE_ERROR_SETTLE_MS)
            runQuietly { adbManager.disconnect() }
            val detail = e.message.orEmpty().ifBlank { e::class.java.simpleName }
            mux.lastRemoteError.value ?: InternetAdbError.TransportDisconnected(detail)
        }
    }

    suspend fun readDeviceMetadata(): RemoteDeviceMetadata =
        withTimeoutOrNull(METADATA_QUERY_TIMEOUT_MS) {
            withContext(ioDispatcher) { queryMetadataOnce() }
        } ?: parseBannerMetadata(adbManager.adbConnection?.banner.orEmpty())

    private fun queryMetadataOnce(): RemoteDeviceMetadata = try {
        val stream = adbManager.openStream(SHELL_METADATA_CMD)
        BufferedReader(InputStreamReader(stream.openInputStream())).use { reader ->
            val lines = List(METADATA_LINE_COUNT) { reader.readLine().orEmpty() }
            try {
                stream.close()
            } catch (_: IOException) {
            }
            parseShellMetadata(lines, adbManager.adbConnection?.banner.orEmpty())
        }
    } catch (_: IOException) {
        parseBannerMetadata(adbManager.adbConnection?.banner.orEmpty())
    }

    internal companion object {
        fun parseShellMetadata(lines: List<String>, banner: String): RemoteDeviceMetadata {
            val fallback = parseBannerMetadata(banner)
            val model = lines.getOrNull(0)?.trim().orEmpty().ifBlank { fallback.model }
            val version = lines.getOrNull(1)?.trim().orEmpty()
            val serial = lines.getOrNull(2)?.trim().orEmpty().ifBlank { null }
            return RemoteDeviceMetadata(model = model, androidVersion = version, serialNumber = serial)
        }

        fun parseBannerMetadata(banner: String): RemoteDeviceMetadata {
            val modelToken = banner.split(';')
                .firstOrNull { it.startsWith("ro.product.model=") }
                ?.substringAfter('=')
                ?.trim()
                .orEmpty()
            return RemoteDeviceMetadata(model = modelToken)
        }
    }

    private fun unresolvedAuthError(mux: EncryptedTunnelMux): InternetAdbError =
        mux.lastRemoteError.value ?: InternetAdbError.AuthenticationFailed(
            detail = "Allow the \"Allow USB debugging?\" prompt on the host device, then reconnect."
        )
}
