package `in`.hridayan.ashell.shell.wifi_adb_shell.service

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import `in`.hridayan.ashell.shell.common.data.adb.AdbMdnsResolver
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

private const val TIRAMISU_EXT_MIN = 7

@RequiresApi(Build.VERSION_CODES.R)
class AdbMdnsDiscovery(
    private val context: Context,
    private val callback: AdbFoundCallback
) {
    companion object {
        private const val TAG = "AdbMdnsDiscovery"
        private const val RE_RESOLVE_WINDOW_MS = 180_000L
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
    }

    interface AdbFoundCallback {
        fun onPairingServiceFound(ipAddress: String, port: Int)
        fun onConnectServiceFound(ipAddress: String, port: Int)
        fun onPairingServiceLost() {}
        fun onConnectServiceLost() {}
        fun onDiscoveryFailed(serviceType: String, errorCode: Int) {}
        fun onDiscoveryStoppedUnexpectedly() {}
    }

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val resolvedServices: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val handler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    @Volatile
    private var stopResolving = false

    private val pairingListener = DiscoveryListener(TLS_PAIRING)
    private val connectListener = DiscoveryListener(TLS_CONNECT)
    private val serviceCallbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()

    @Volatile
    private var callbackExecutor: ExecutorService? = null

    private val stopResolvingRunnable = Runnable { stopResolving = true }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        callbackExecutor = AdbMdnsResolver.createDiscardOnShutdownExecutor()

        try {
            nsdManager.discoverServices(TLS_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener)
            nsdManager.discoverServices(TLS_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener)
            Log.d(TAG, "Started mDNS discovery for pairing and connect services")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting service discovery", e)
            running.set(false)
            shutdownExecutor()
            handler.post { callback.onDiscoveryFailed(TLS_PAIRING, NsdManager.FAILURE_INTERNAL_ERROR) }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return

        stopDiscoveryListener(pairingListener, "pairing")
        stopDiscoveryListener(connectListener, "connect")

        if (hasExtendedNsdSupport()) {
            serviceCallbacks.values.forEach { registered ->
                try {
                    nsdManager.unregisterServiceInfoCallback(registered)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to unregister service callback", e)
                }
            }
            serviceCallbacks.clear()
        }

        resolvedServices.clear()
        shutdownExecutor()
        handler.removeCallbacksAndMessages(null)
        stopResolving = false
        Log.d(TAG, "Stopped mDNS discovery")
    }

    private fun stopDiscoveryListener(listener: NsdManager.DiscoveryListener, label: String) {
        try {
            nsdManager.stopServiceDiscovery(listener)
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping $label discovery", e)
        }
    }

    private fun shutdownExecutor() {
        callbackExecutor?.shutdown()
        callbackExecutor = null
    }

    private inner class DiscoveryListener(private val serviceType: String) :
        NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.d(TAG, "Discovery started: $serviceType")
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            val resolvedType = serviceType.ifBlank { this@DiscoveryListener.serviceType }
            Log.e(TAG, "Start discovery failed: $resolvedType, errorCode: $errorCode")
            if (running.get()) {
                handler.post { callback.onDiscoveryFailed(resolvedType, errorCode) }
            }
        }

        override fun onDiscoveryStopped(serviceType: String) {
            val resolvedType = serviceType.ifBlank { this@DiscoveryListener.serviceType }
            Log.d(TAG, "Discovery stopped: $resolvedType")
            if (running.get() && AdbMdnsResolver.matchesAdbServiceType(resolvedType, TLS_PAIRING)) {
                handler.post { callback.onDiscoveryStoppedUnexpectedly() }
            }
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(TAG, "Stop discovery failed: $serviceType, errorCode: $errorCode")
        }

        override fun onServiceFound(info: NsdServiceInfo) {
            if (!running.get()) return
            val serviceKey = "${info.serviceName}:${info.serviceType}"
            if (hasExtendedNsdSupport()) {
                registerServiceCallback(serviceKey, info, serviceType)
            } else {
                resolveLegacyService(serviceKey, info, serviceType)
            }
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            if (!running.get()) return
            val host = extractIpAddress(info) ?: "unknown"
            val serviceKey = "${info.serviceName}:${info.serviceType}"
            resolvedServices.remove(serviceKey)

            if (hasExtendedNsdSupport()) {
                unregisterServiceCallback(serviceKey)
            }

            Log.d(TAG, "Service lost: $serviceKey ($host:${info.port})")
            notifyServiceLost(info.serviceType.ifBlank { serviceType })
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveLegacyService(serviceKey: String, info: NsdServiceInfo, serviceType: String) {
        if (!resolvedServices.contains(serviceKey)) {
            resolvedServices.add(serviceKey)
            nsdManager.resolveService(info, ResolveListener(serviceType))
            handler.removeCallbacks(stopResolvingRunnable)
            handler.postDelayed(stopResolvingRunnable, RE_RESOLVE_WINDOW_MS)
        } else if (!stopResolving) {
            nsdManager.resolveService(info, ResolveListener(serviceType))
        }
    }

    private inner class ResolveListener(private val serviceType: String) :
        NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.w(TAG, "Resolve failed for ${serviceInfo.serviceName}: errorCode $errorCode")
        }

        override fun onServiceResolved(resolvedService: NsdServiceInfo) {
            if (!running.get()) return
            val ipAddress = extractIpAddress(resolvedService) ?: return
            val portNumber = resolvedService.port
            Log.d(TAG, "Service resolved: $serviceType at $ipAddress:$portNumber")

            if (AdbMdnsResolver.isLocalNetworkAddress(ipAddress) &&
                AdbMdnsResolver.isPortInUse(ipAddress, portNumber)
            ) {
                Log.d(TAG, "Valid self-device service detected: $serviceType at $ipAddress:$portNumber")
                handler.post { callback.invokeCallback(serviceType, ipAddress, portNumber) }
            } else {
                Log.d(TAG, "Ignoring service: $serviceType at $ipAddress:$portNumber")
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 7)
    private fun registerServiceCallback(
        serviceKey: String,
        info: NsdServiceInfo,
        fallbackServiceType: String
    ) {
        val executor = callbackExecutor ?: return
        if (executor.isShutdown || serviceCallbacks.containsKey(serviceKey)) return

        val serviceCallback = createServiceInfoCallback(serviceKey, fallbackServiceType)
        if (serviceCallbacks.putIfAbsent(serviceKey, serviceCallback) != null) return

        try {
            nsdManager.registerServiceInfoCallback(info, executor, serviceCallback)
        } catch (e: Exception) {
            serviceCallbacks.remove(serviceKey, serviceCallback)
            Log.w(TAG, "Failed to register service callback: $serviceKey", e)
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 7)
    private fun createServiceInfoCallback(
        serviceKey: String,
        fallbackServiceType: String
    ): NsdManager.ServiceInfoCallback {
        return object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                serviceCallbacks.remove(serviceKey)
                Log.w(TAG, "ServiceInfoCallback registration failed: $serviceKey, errorCode: $errorCode")
            }

            override fun onServiceInfoCallbackUnregistered() {
                serviceCallbacks.remove(serviceKey)
                Log.d(TAG, "ServiceInfoCallback unregistered: $serviceKey")
            }

            override fun onServiceLost() {
                if (!running.get()) return
                Log.d(TAG, "Service lost (A13+): $serviceKey")
                resolvedServices.remove(serviceKey)
                notifyServiceLost(fallbackServiceType)
            }

            override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                handleServiceUpdated(serviceKey, updatedInfo, fallbackServiceType)
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 7)
    private fun handleServiceUpdated(
        serviceKey: String,
        updatedInfo: NsdServiceInfo,
        fallbackServiceType: String
    ) {
        if (!running.get()) return
        val ipAddress = AdbMdnsResolver.extractBestHostAddress(updatedInfo.hostAddresses) ?: return
        val portNumber = updatedInfo.port
        val resolvedType = updatedInfo.serviceType.ifBlank { fallbackServiceType }

        if (AdbMdnsResolver.isLocalNetworkAddress(ipAddress) &&
            AdbMdnsResolver.isPortInUse(ipAddress, portNumber)
        ) {
            Log.d(TAG, "Service updated (A13+): $serviceKey at $ipAddress:$portNumber")
            handler.post { callback.invokeCallback(resolvedType, ipAddress, portNumber) }
        } else {
            Log.d(TAG, "Ignoring updated service (A13+): $serviceKey at $ipAddress:$portNumber")
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 7)
    private fun unregisterServiceCallback(serviceKey: String) {
        val registered = serviceCallbacks.remove(serviceKey) ?: return
        try {
            nsdManager.unregisterServiceInfoCallback(registered)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister callback: $serviceKey", e)
        }
    }

    private fun notifyServiceLost(type: String) {
        if (!running.get()) return
        when {
            AdbMdnsResolver.matchesAdbServiceType(type, TLS_PAIRING) -> {
                handler.post { callback.onPairingServiceLost() }
            }

            AdbMdnsResolver.matchesAdbServiceType(type, TLS_CONNECT) -> {
                handler.post { callback.onConnectServiceLost() }
            }
        }
    }
}

private fun hasExtendedNsdSupport(): Boolean {
    return SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= TIRAMISU_EXT_MIN
}

private fun extractIpAddress(info: NsdServiceInfo): String? {
    return if (hasExtendedNsdSupport()) {
        AdbMdnsResolver.extractBestHostAddress(info.hostAddresses)
    } else {
        @Suppress("DEPRECATION")
        info.host?.hostAddress?.substringBefore('%')
    }
}

private fun AdbMdnsDiscovery.AdbFoundCallback.invokeCallback(type: String, ip: String, port: Int) {
    when {
        AdbMdnsResolver.matchesAdbServiceType(type, AdbMdnsDiscovery.TLS_PAIRING) -> {
            onPairingServiceFound(ip, port)
        }

        AdbMdnsResolver.matchesAdbServiceType(type, AdbMdnsDiscovery.TLS_CONNECT) -> {
            onConnectServiceFound(ip, port)
        }
    }
}
