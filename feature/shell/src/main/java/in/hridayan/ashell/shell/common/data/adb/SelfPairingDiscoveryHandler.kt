package `in`.hridayan.ashell.shell.common.data.adb

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.wifi_adb_shell.service.AdbMdnsDiscovery
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@RequiresApi(Build.VERSION_CODES.R)
class SelfPairingDiscoveryHandler(
    private val context: Context,
    private val executorProvider: () -> ScheduledExecutorService?,
    private val isProcessing: () -> Boolean,
    private val isPairingDone: () -> Boolean,
    private val isConnected: () -> Boolean,
    private val onPairingFound: () -> Unit,
    private val onPairingCleared: () -> Unit,
    private val onConnectReady: (ip: String, port: Int) -> Unit,
    private val onTerminalFailure: (messageRes: Int) -> Unit
) {
    companion object {
        private const val TAG = "SelfPairingDiscovery"
        private const val DISCOVERY_TIMEOUT_MINUTES = 2L
        private const val SERVICE_LOST_DEBOUNCE_SECONDS = 3L
    }

    private var mdnsDiscovery: AdbMdnsDiscovery? = null
    private var discoveryTimeout: ScheduledFuture<*>? = null

    @Volatile
    var discoveredPairingIp: String? = null
        private set

    @Volatile
    var discoveredPairingPort: Int? = null
        private set

    @Volatile
    var discoveredConnectPort: Int? = null
        private set

    fun start() {
        Log.d(TAG, "Starting NsdManager-based mDNS discovery...")
        mdnsDiscovery?.stop()
        mdnsDiscovery = AdbMdnsDiscovery(context, createCallback())
        mdnsDiscovery?.start()

        discoveryTimeout = executorProvider()?.schedule({
            if (discoveredPairingPort == null) {
                Log.d(TAG, "Discovery timeout - no self device pairing service found")
                failDiscoveryAndStop()
            }
        }, DISCOVERY_TIMEOUT_MINUTES, TimeUnit.MINUTES)
    }

    fun stop() {
        discoveryTimeout?.cancel(true)
        discoveryTimeout = null
        mdnsDiscovery?.stop()
        mdnsDiscovery = null
    }

    fun reset() {
        stop()
        discoveredPairingIp = null
        discoveredPairingPort = null
        discoveredConnectPort = null
    }

    private fun createCallback(): AdbMdnsDiscovery.AdbFoundCallback {
        return object : AdbMdnsDiscovery.AdbFoundCallback {
            override fun onPairingServiceFound(ipAddress: String, port: Int) {
                handlePairingServiceFound(ipAddress, port)
            }

            override fun onPairingServiceLost() {
                handlePairingServiceLost()
            }

            override fun onConnectServiceFound(ipAddress: String, port: Int) {
                handleConnectServiceFound(ipAddress, port)
            }

            override fun onDiscoveryFailed(serviceType: String, errorCode: Int) {
                handleDiscoveryFailed(serviceType, errorCode)
            }

            override fun onDiscoveryStoppedUnexpectedly() {
                handleDiscoveryStoppedUnexpectedly()
            }
        }
    }

    private fun handlePairingServiceFound(ipAddress: String, port: Int) {
        if (isPairingDone() || isProcessing()) return
        Log.d(TAG, "Pairing service detected at $ipAddress:$port")
        discoveredPairingIp = ipAddress
        discoveredPairingPort = port
        discoveryTimeout?.cancel(false)
        onPairingFound()
    }

    private fun handlePairingServiceLost() {
        if (isPairingDone() || isProcessing()) return
        Log.d(TAG, "Pairing service lost - scheduling state clear after delay")
        executorProvider()?.schedule({
            if (!isPairingDone() && !isProcessing() && discoveredPairingIp != null) {
                Log.d(TAG, "Clearing stale pairing state after debounce")
                discoveredPairingIp = null
                discoveredPairingPort = null
                onPairingCleared()
            }
        }, SERVICE_LOST_DEBOUNCE_SECONDS, TimeUnit.SECONDS)
    }

    private fun handleConnectServiceFound(ipAddress: String, port: Int) {
        if (isConnected()) return
        val expectedIp = discoveredPairingIp
        if (expectedIp != null && expectedIp != ipAddress) {
            Log.d(TAG, "Ignoring connect service at $ipAddress:$port (expected $expectedIp)")
            return
        }
        Log.d(TAG, "Connect service detected at $ipAddress:$port - storing for later use")
        discoveredConnectPort = port
        if (isPairingDone()) {
            Log.d(TAG, "Pairing already done, connecting now...")
            onConnectReady(ipAddress, port)
        }
    }

    private fun handleDiscoveryFailed(serviceType: String, errorCode: Int) {
        if (isPairingDone() || isProcessing()) return
        if (!AdbMdnsResolver.matchesAdbServiceType(serviceType, AdbMdnsDiscovery.TLS_PAIRING)) return
        Log.e(TAG, "mDNS discovery failed for $serviceType with error $errorCode")
        failDiscoveryAndStop()
    }

    private fun handleDiscoveryStoppedUnexpectedly() {
        if (isPairingDone() || isProcessing()) return
        Log.w(TAG, "mDNS discovery stopped unexpectedly before pairing completed")
        failDiscoveryAndStop()
    }

    private fun failDiscoveryAndStop() {
        discoveryTimeout?.cancel(false)
        mdnsDiscovery?.stop()
        mdnsDiscovery = null
        val messageRes = if (LocalNetworkPermission.isGranted(context)) {
            R.string.self_pair_timeout
        } else {
            R.string.local_network_access_denied
        }
        onTerminalFailure(messageRes)
    }
}
