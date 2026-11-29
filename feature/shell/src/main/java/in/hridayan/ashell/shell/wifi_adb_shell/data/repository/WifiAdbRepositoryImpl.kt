package `in`.hridayan.ashell.shell.wifi_adb_shell.data.repository

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.UNKNOWN_DEVICE
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbState
import `in`.hridayan.ashell.core.common.domain.repository.TcpIpAdbRepository
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.common.domain.shell.ShellOutputClassifier
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandParser
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.A17ExecutionCompat
import `in`.hridayan.ashell.shell.common.data.adb.AdbConnectionManager
import `in`.hridayan.ashell.shell.common.data.adb.AdbMdnsResolver
import `in`.hridayan.ashell.shell.common.data.adb.PmHelperDeployer
import `in`.hridayan.ashell.shell.common.data.adb.ShellProtocolV2
import `in`.hridayan.ashell.shell.common.data.adb.ShellV2OutputReader
import `in`.hridayan.ashell.shell.common.data.channel.WifiAdbDeviceChannel
import `in`.hridayan.ashell.shell.common.domain.shell.DirectoryResult
import `in`.hridayan.ashell.shell.common.domain.shell.ShellDirectory
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.AdbHostCommandExecutor
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.AdbReplyReader
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.AdbServiceExecutor
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.ReplyTimeouts
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.local.database.WifiAdbDeviceDao
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.local.mapper.toDomainList
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.local.mapper.toEntity
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommand
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.ConsumedPairingEndpointTracker
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.DiscoveredPairingService
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.UnsupportedHint
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.matchesQrPairingSession
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.repository.WifiAdbRepository
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.ParseAdbCommandUseCase
import `in`.hridayan.ashell.shell.wifi_adb_shell.service.AdbConnectionService
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import io.github.muntashirakon.adb.android.AndroidUtils.getHostIpAddress
import io.nayuki.qrcodegen.QrCode
import io.nayuki.qrcodegen.QrCode.Ecc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceListener
import kotlin.math.max

class WifiAdbRepositoryImpl(
    private val context: Context,
    private val deviceDao: WifiAdbDeviceDao,
    private val parseAdbCommandUseCase: ParseAdbCommandUseCase,
    private val adbServiceExecutor: AdbServiceExecutor,
    private val adbHostCommandExecutor: AdbHostCommandExecutor,
    private val pmHelperDeployer: PmHelperDeployer
) : WifiAdbRepository, TcpIpAdbRepository {
    companion object {
        private const val TAG = "WifiAdbRepositoryImpl"
        private const val TLS_CONNECT = "_adb-tls-connect._tcp"
        private const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        private const val MDNS_PAIRING_SERVICE_LOCAL = "_adb-tls-pairing._tcp.local."
        private const val LOOPBACK_HOST = "127.0.0.1"
        private const val JMDNS_CLOSE_TIMEOUT_MS = 2_000L
        private const val CONNECT_DISCOVERY_DELAY_SECONDS = 2L
        private const val PAIRING_FLOW_NONE = 0
        private const val PAIRING_FLOW_QR = 1
        private const val PAIRING_FLOW_CODE = 2
        private const val SHELL_READ_BUFFER_SIZE = 4096
        private const val SHELL_IDLE_TIMEOUT_MS = 500L
        private const val SHELL_POLL_INTERVAL_MS = 20L
        private const val KILL_TIMEOUT_MS = 2_000L
        private const val EXEC_SERVICE_PREFIX = "exec:"
        private const val SHELL_SERVICE_PREFIX = "shell:"
        private const val PROBE_FIRST_REPLY_TIMEOUT_MS = 5_000L
        private const val PROBE_IDLE_TIMEOUT_MS = 200L
        private const val TCPIP_SERVICE_PREFIX = "tcpip:"
        private const val RECONNECT_COMMAND_PREFIX = "adb connect "
        private const val GETPROP_SERIAL = "shell:getprop ro.serialno"
        private const val GETPROP_MODEL = "shell:getprop ro.product.model"
        private const val DEVICE_INFO_FIRST_REPLY_TIMEOUT_MS = 5_000L
        private const val DEVICE_INFO_IDLE_TIMEOUT_MS = 200L
        private const val DEVICE_INFO_POLL_INTERVAL_MS = 20L
    }

    private var adbShellStream: AdbStream? = null
    private val executor = Executors.newScheduledThreadPool(1)

    /**
     * Serialises mDNS setup and teardown away from [executor].
     *
     * Closing JmDNS sends goodbye packets and joins its own threads, which can take seconds. Running
     * that on the shared executor would delay connect, reconnect and their scheduled timeouts.
     */
    private val discoveryExecutor = Executors.newSingleThreadExecutor()

    /**
     * Runs the timeouts that rescue a stalled connect or discovery.
     *
     * These must not share a thread with the blocking work they supervise. On [executor] a connect
     * that parks the thread also parks the timeout meant to give up on it, so the caller waits
     * forever instead of failing.
     */
    private val timeoutScheduler = Executors.newScheduledThreadPool(1)

    private val probeReader = AdbReplyReader(
        ReplyTimeouts(
            firstReplyMs = PROBE_FIRST_REPLY_TIMEOUT_MS,
            idleMs = PROBE_IDLE_TIMEOUT_MS,
            pollIntervalMs = SHELL_POLL_INTERVAL_MS
        )
    )

    private val deviceInfoReader = AdbReplyReader(
        ReplyTimeouts(
            firstReplyMs = DEVICE_INFO_FIRST_REPLY_TIMEOUT_MS,
            idleMs = DEVICE_INFO_IDLE_TIMEOUT_MS,
            pollIntervalMs = DEVICE_INFO_POLL_INTERVAL_MS
        )
    )
    private var jmDns: JmDNS? = null
    private val pairingInProgress = mutableSetOf<String>()
    private val mainScope = CoroutineScope(Dispatchers.Main)
    private val ioScope = CoroutineScope(Dispatchers.IO)

    @Volatile
    private var isReconnectCancelled = false

    @Volatile
    private var currentReconnectingDeviceId: String? = null
    private var activeNsdManager: NsdManager? = null
    private var activeDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var activeReconnectTimeout: ScheduledFuture<*>? = null

    private var heartbeatJob: Job? = null

    @Volatile
    private var isHeartbeatRunning = false

    /**
     * Guards the mDNS discovery handles and the connect-port cache.
     *
     * These are reached from the discovery executor, from the connect executor by way of the
     * pairing-success handler, and from NSD callbacks on binder threads. They used to be safe only
     * because the QR flow happened to touch them from a single thread; that is not a property worth
     * depending on, so the lock makes it explicit.
     */
    private val discoveryLock = Any()

    private val cachedConnectPorts = mutableMapOf<String, Int>()
    private val consumedPairingEndpoints = ConsumedPairingEndpointTracker()
    private val jmDnsCloseExecutor = Executors.newSingleThreadExecutor()
    private var multicastLock: WifiManager.MulticastLock? = null
    private var pendingJmDnsClose: Future<*>? = null
    private var qrPairingSessionToken = 0L
    private var isQrPairingAttemptActive = false
    private var lastPairingAttemptFlow = PAIRING_FLOW_NONE
    private var qrPairingNsdManager: NsdManager? = null
    private var qrPairingNsdListener: NsdManager.DiscoveryListener? = null
    private var pairingNsdManager: NsdManager? = null
    private var pairingNsdDiscoveryListener: NsdManager.DiscoveryListener? = null

    init {
        observeConnectionStateForHeartbeat()
    }

    /**
     * Drives the connection-keeping foreground service from one place.
     *
     * This used to live in the ViewModel, which is resolved per navigation entry, so the number of
     * start and stop calls depended on how many pairing screens happened to be in the back stack.
     */
    private fun observeConnectionStateForHeartbeat() {
        ioScope.launch {
            WifiAdbConnection.state.collect { state ->
                when {
                    state.isConnected -> startHeartbeat()
                    state is WifiAdbState.Disconnected || state is WifiAdbState.Idle ->
                        stopHeartbeat()

                    else -> Unit
                }
            }
        }
    }

    private fun acquireMdnsLock() {
        val lock = multicastLock ?: run {
            val wifi =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifi.createMulticastLock("adb_mdns_lock").apply {
                setReferenceCounted(false)
                multicastLock = this
            }
        }
        if (!lock.isHeld) {
            lock.acquire()
        }
    }

    private fun releaseMdnsLock() {
        val lock = multicastLock ?: return
        if (lock.isHeld) {
            lock.release()
        }
    }

    private fun resolveMdnsBindAddress(): InetAddress? {
        val rawInterfaces = try {
            NetworkInterface.getNetworkInterfaces()
        } catch (e: IOException) {
            Log.w(TAG, "Failed to enumerate network interfaces", e)
            null
        } ?: return null

        val candidates = Collections.list(rawInterfaces)
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .sortedByDescending { iface ->
                val lower = iface.name.lowercase(Locale.ROOT)
                lower.contains("wlan") || lower.contains("wifi") || lower.contains("eth")
            }

        return candidates
            .flatMap { Collections.list(it.inetAddresses) }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
    }

    private data class QrDiscoveryRequest(
        val sessionId: String,
        val sessionToken: Long,
        val pairingCode: String,
        val autoPair: Boolean,
        val callback: MdnsDiscoveryCallback?
    )

    // region QR/Code Pairing Flow

    override fun pairingWithQr(
        pairingCode: String,
        autoPair: Boolean,
        callback: MdnsDiscoveryCallback?,
        sessionId: String
    ) {
        if (!LocalNetworkPermission.isGranted(context)) {
            Log.w(TAG, "Skipping QR pairing discovery without local network permission")
            callback?.onError(SecurityException("ACCESS_LOCAL_NETWORK not granted"))
            return
        }
        discoveryExecutor.submit {
            runQrPairingDiscovery(pairingCode, autoPair, callback, sessionId)
        }
    }

    private fun runQrPairingDiscovery(
        pairingCode: String,
        autoPair: Boolean,
        callback: MdnsDiscoveryCallback?,
        sessionId: String
    ) {
        try {
            stopQrMdnsResourcesOnly()
            awaitPendingJmDnsClose()
            val sessionToken = synchronized(discoveryLock) {
                isQrPairingAttemptActive = false
                ++qrPairingSessionToken
            }
            acquireMdnsLock()
            val request = QrDiscoveryRequest(sessionId, sessionToken, pairingCode, autoPair, callback)
            val instance = activateJmDnsSession(sessionToken) ?: return
            attachQrJmDnsListener(instance, request)
            startQrPairingNsdDiscovery(request)
            startParallelConnectDiscovery()
            Log.d(TAG, "Started QR mDNS/NSD discovery for session=$sessionId")
        } catch (e: Throwable) {
            releaseMdnsLock()
            Log.e(TAG, "mDNS discovery failed", e)
            callback?.onError(e)
        }
    }

    private fun activateJmDnsSession(sessionToken: Long): JmDNS? {
        val created = createJmDnsInstance()
        val isCurrent = synchronized(discoveryLock) {
            if (qrPairingSessionToken == sessionToken) {
                jmDns = created
                true
            } else {
                false
            }
        }
        if (!isCurrent) {
            submitJmDnsClose(created)
            return null
        }
        return created
    }

    private fun createJmDnsInstance(): JmDNS {
        val bindAddress = resolveMdnsBindAddress()
        return if (bindAddress != null) {
            JmDNS.create(bindAddress, bindAddress.hostAddress)
        } else {
            JmDNS.create()
        }
    }

    private fun attachQrJmDnsListener(
        instance: JmDNS,
        request: QrDiscoveryRequest
    ) {
        val listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) {
                if (!matchesQrPairingSession(event.name, request.sessionId)) return
                val isCurrent = synchronized(discoveryLock) {
                    qrPairingSessionToken == request.sessionToken
                }
                if (isCurrent) {
                    instance.requestServiceInfo(event.type, event.name, false)
                }
            }

            override fun serviceRemoved(event: ServiceEvent) {
                if (!matchesQrPairingSession(event.name, request.sessionId)) return
                val isCurrent = synchronized(discoveryLock) {
                    qrPairingSessionToken == request.sessionToken
                }
                if (isCurrent) {
                    request.callback?.onServiceLost(event.name)
                }
            }

            override fun serviceResolved(event: ServiceEvent) {
                val ip = event.info.inet4Addresses.firstOrNull()?.hostAddress ?: return
                handleResolvedQrService(event.name, ip, event.info.port, request)
            }
        }
        instance.addServiceListener(MDNS_PAIRING_SERVICE_LOCAL, listener)
    }

    private fun startQrPairingNsdDiscovery(
        request: QrDiscoveryRequest
    ) = synchronized(discoveryLock) {
        stopQrPairingNsdDiscoveryLocked()
        if (qrPairingSessionToken != request.sessionToken) return@synchronized
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val listener = createQrPairingNsdListener(nsdManager, request)
        qrPairingNsdManager = nsdManager
        qrPairingNsdListener = listener
        try {
            nsdManager.discoverServices(TLS_PAIRING, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting QR NSD discovery", e)
        }
    }

    private fun createQrPairingNsdListener(
        nsdManager: NsdManager,
        request: QrDiscoveryRequest
    ): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "QR NSD discovery start failed: $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

        override fun onServiceFound(info: NsdServiceInfo) {
            if (!matchesQrPairingSession(info.serviceName, request.sessionId)) return
            resolveQrNsdService(nsdManager, info, request)
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            if (!matchesQrPairingSession(info.serviceName, request.sessionId)) return
            val isCurrent = synchronized(discoveryLock) {
                qrPairingSessionToken == request.sessionToken
            }
            if (isCurrent) {
                request.callback?.onServiceLost(info.serviceName)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveQrNsdService(
        nsdManager: NsdManager,
        info: NsdServiceInfo,
        request: QrDiscoveryRequest
    ) {
        val isActive = synchronized(discoveryLock) { qrPairingSessionToken == request.sessionToken }
        if (!isActive) return
        nsdManager.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "QR NSD resolve failed: $errorCode")
                }

                override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                    val ip = extractNsdHostIp(resolvedService) ?: return
                    handleResolvedQrService(
                        serviceName = resolvedService.serviceName,
                        ip = ip,
                        port = resolvedService.port,
                        request = request
                    )
                }
            }
        )
    }

    private fun handleResolvedQrService(
        serviceName: String,
        ip: String,
        port: Int,
        request: QrDiscoveryRequest
    ) {
        if (!matchesQrPairingSession(serviceName, request.sessionId)) return
        val key = "$ip:$port"
        val accepted = synchronized(discoveryLock) {
            val validSession = qrPairingSessionToken == request.sessionToken &&
                !consumedPairingEndpoints.isConsumed(ip, port)
            if (!validSession) {
                false
            } else if (request.autoPair && !pairingInProgress.add(key)) {
                false
            } else {
                if (request.autoPair) {
                    isQrPairingAttemptActive = true
                    lastPairingAttemptFlow = PAIRING_FLOW_QR
                }
                true
            }
        }
        if (!accepted) return
        Log.d(TAG, "Found QR pairing service: $serviceName at $key")
        request.callback?.onServiceFound(serviceName, ip, port)
        if (request.autoPair) {
            disconnect(publishState = false)
            pairQrTarget(ip, port, key, request.pairingCode, request.callback)
        }
    }

    private fun pairQrTarget(
        ip: String,
        port: Int,
        key: String,
        pairingCode: String,
        callback: MdnsDiscoveryCallback?
    ) {
        pair(
            ip,
            port,
            pairingCode,
            object : PairingListener {
                override fun onPairingSuccess() {
                    handleQrPairingSucceeded(ip, port, key, callback)
                }

                override fun onPairingFailed() {
                    handleQrPairingFailed(ip, port, key, callback)
                }
            }
        )
    }

    private fun handleQrPairingSucceeded(
        ip: String,
        port: Int,
        key: String,
        callback: MdnsDiscoveryCallback?
    ) {
        val cachedPort = synchronized(discoveryLock) {
            pairingInProgress.remove(key)
            isQrPairingAttemptActive = false
            consumedPairingEndpoints.markConsumed(ip, port)
            cachedConnectPorts[ip]
        }
        Log.d(TAG, "Pairing succeeded for $key!")
        callback?.onPairingSuccess(ip, port)
        if (cachedPort != null) {
            connectQrCachedPort(ip, cachedPort, callback)
        } else {
            stopParallelConnectDiscovery()
            timeoutScheduler.schedule({
                mainScope.launch {
                    WifiAdbConnection.updateState(
                        WifiAdbState.Discovering("connect service discovery started")
                    )
                }
                discoverConnectService(callback, ip)
            }, CONNECT_DISCOVERY_DELAY_SECONDS, TimeUnit.SECONDS)
        }
    }

    private fun connectQrCachedPort(
        ip: String,
        cachedPort: Int,
        callback: MdnsDiscoveryCallback?
    ) {
        stopParallelConnectDiscovery()
        mainScope.launch {
            WifiAdbConnection.updateState(WifiAdbState.Connecting(address = "$ip:$cachedPort"))
        }
        connect(
            ip,
            cachedPort,
            object : ConnectionListener {
                override fun onConnectionSuccess() {
                    publishQrConnectedDevice(ip, cachedPort, callback)
                }

                override fun onConnectionFailed() {
                    clearCachedConnectPorts()
                    discoverConnectService(callback, ip)
                }
            }
        )
    }

    private fun publishQrConnectedDevice(
        ip: String,
        port: Int,
        callback: MdnsDiscoveryCallback?
    ) {
        val connectedDevice = WifiAdbDevice(
            ip = ip,
            port = port,
            deviceName = getDeviceName(),
            isPaired = true,
            lastConnected = System.currentTimeMillis(),
            serialNumber = getDeviceSerialNumber()
        )
        ioScope.launch { deviceDao.insertDevice(connectedDevice.toEntity()) }
        currentDevice = connectedDevice
        WifiAdbConnection.setCurrentDevice(connectedDevice)
        mainScope.launch {
            WifiAdbConnection.setDeviceConnected(connectedDevice.id, "$ip:$port")
            WifiAdbConnection.tryEmitEvent(WifiAdbEvent.ConnectSuccess(connectedDevice.id, "$ip:$port"))
        }
        clearCachedConnectPorts()
        callback?.onPairingSuccess(ip, port)
    }

    private fun handleQrPairingFailed(
        ip: String,
        port: Int,
        key: String,
        callback: MdnsDiscoveryCallback?
    ) {
        synchronized(discoveryLock) {
            pairingInProgress.remove(key)
            isQrPairingAttemptActive = false
        }
        stopParallelConnectDiscovery()
        clearCachedConnectPorts()
        Log.d(TAG, "Pairing failed for $key!")
        mainScope.launch {
            WifiAdbConnection.updateState(WifiAdbState.Idle)
            WifiAdbConnection.tryEmitEvent(WifiAdbEvent.PairingFailed("Pairing failed for $key"))
        }
        callback?.onPairingFailed(ip, port)
    }

    /**
     * Start NSD discovery for connect services in parallel with pairing.
     * Caches discovered connect ports by IP so they can be used immediately when pairing succeeds.
     */
    private fun startParallelConnectDiscovery() = synchronized(discoveryLock) {
        if (!LocalNetworkPermission.isGranted(context)) {
            Log.w(TAG, "Skipping parallel connect discovery without local network permission")
            return@synchronized
        }
        try {
            // Stop any existing parallel discovery
            stopParallelConnectDiscovery()

            val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
            pairingNsdManager = nsdManager

            pairingNsdDiscoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    Log.d(TAG, "Parallel connect discovery started: $serviceType")
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.e(TAG, "Parallel connect discovery start failed: errorCode=$errorCode")
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    Log.d(TAG, "Parallel connect discovery stopped: $serviceType")
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.e(TAG, "Parallel connect discovery stop failed: $errorCode")
                }

                override fun onServiceFound(info: NsdServiceInfo) {
                    Log.d(TAG, "Parallel: Found connect service: ${info.serviceName}")
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(
                        info,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(
                                serviceInfo: NsdServiceInfo,
                                errorCode: Int
                            ) {
                                Log.w(TAG, "Parallel: Resolve failed: errorCode=$errorCode")
                            }

                            override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                                val ip = extractNsdHostIp(resolvedService) ?: return
                                val port = resolvedService.port

                                Log.d(TAG, "Parallel: Cached connect port for $ip -> $port")
                                synchronized(discoveryLock) {
                                    cachedConnectPorts[ip] = port
                                }
                            }
                        }
                    )
                }

                override fun onServiceLost(info: NsdServiceInfo) {
                    Log.d(TAG, "Parallel: Connect service lost: ${info.serviceName}")
                }
            }

            nsdManager.discoverServices(
                TLS_CONNECT,
                NsdManager.PROTOCOL_DNS_SD,
                pairingNsdDiscoveryListener
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error starting parallel connect discovery", e)
        }
    }

    /**
     * Stop parallel connect discovery. Does NOT clear cached ports.
     */
    private fun stopParallelConnectDiscovery() = synchronized(discoveryLock) {
        try {
            pairingNsdDiscoveryListener?.let { listener ->
                pairingNsdManager?.stopServiceDiscovery(listener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping parallel connect discovery", e)
        }
        pairingNsdDiscoveryListener = null
        pairingNsdManager = null
    }

    /**
     * Clear cached connect ports.
     */
    private fun clearCachedConnectPorts() = synchronized(discoveryLock) {
        cachedConnectPorts.clear()
    }

    /**
     * After pairing, discover the normal adb-tls-connect service using NSD.
     * @param targetIp IP of device we just paired with - to match the correct service
     */
    @SuppressLint("DefaultLocale")
    private fun discoverConnectService(callback: MdnsDiscoveryCallback?, targetIp: String? = null) {
        if (!LocalNetworkPermission.isGranted(context)) {
            Log.w(TAG, "Skipping connect discovery without local network permission")
            mainScope.launch {
                WifiAdbConnection.updateState(WifiAdbState.Idle)
                WifiAdbConnection.tryEmitEvent(
                    WifiAdbEvent.PairConnectFailed(context.getString(R.string.local_network_access_denied))
                )
            }
            callback?.onPairingFailed(targetIp ?: "", 0)
            return
        }
        executor.submit {
            try {
                val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
                val connectionHandled = AtomicBoolean(false)
                var pairConnectDiscoveryListener: NsdManager.DiscoveryListener? = null

                Log.d(TAG, "Starting NSD discovery for ADB connect service (target: $targetIp)")

                // Set timeout for discovery
                val discoveryTimeout = timeoutScheduler.schedule({
                    if (!connectionHandled.compareAndSet(false, true)) return@schedule

                    Log.d(
                        TAG,
                        "NSD connect discovery timeout, trying direct connection fallback..."
                    )

                    try {
                        pairConnectDiscoveryListener?.let { nsdManager.stopServiceDiscovery(it) }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error stopping NSD discovery on timeout", e)
                    }

                    // Fallback to direct connection on common ports
                    if (targetIp != null) {
                        val portsToTry = listOf(5555, 37373, 42069, 5037)
                        var connected = false
                        val manager = AdbConnectionManager.getInstance(context)

                        for (port in portsToTry) {
                            if (connected) break

                            Log.d(TAG, "Trying direct connect to $targetIp:$port...")
                            mainScope.launch {
                                WifiAdbConnection.updateState(
                                    WifiAdbState.Connecting(address = "$targetIp:$port (direct)")
                                )
                            }

                            try {
                                val success = manager.connect(targetIp, port)
                                if (success) {
                                    connected = true

                                    val serial = getDeviceSerialNumber()
                                    val deviceName = getDeviceName()
                                    Log.d(
                                        TAG,
                                        "Device info (direct) - Serial: $serial, Name: $deviceName"
                                    )

                                    val connectedDevice = WifiAdbDevice(
                                        ip = targetIp,
                                        port = port,
                                        deviceName = deviceName,
                                        isPaired = true,
                                        lastConnected = System.currentTimeMillis(),
                                        serialNumber = serial
                                    )
                                    ioScope.launch { deviceDao.insertDevice(connectedDevice.toEntity()) }
                                    currentDevice = connectedDevice
                                    WifiAdbConnection.setCurrentDevice(connectedDevice)

                                    mainScope.launch {
                                        WifiAdbConnection.setDeviceConnected(
                                            connectedDevice.id,
                                            "$targetIp:$port"
                                        )
                                        WifiAdbConnection.tryEmitEvent(
                                            WifiAdbEvent.ConnectSuccess(
                                                connectedDevice.id,
                                                "$targetIp:$port"
                                            )
                                        )
                                    }
                                    Log.d(TAG, "Direct connection to $targetIp:$port succeeded!")
                                    callback?.onPairingSuccess(targetIp, port)
                                    break
                                }
                            } catch (e: Exception) {
                                Log.d(TAG, "Port $port failed: ${e.message}")
                            }
                        }

                        if (!connected) {
                            Log.e(TAG, "All direct connection attempts failed for $targetIp")
                            mainScope.launch {
                                WifiAdbConnection.updateState(WifiAdbState.Disconnected())
                                WifiAdbConnection.tryEmitEvent(
                                    WifiAdbEvent.PairConnectFailed(
                                        "Paired but connect failed - try Manual Pair with correct port"
                                    )
                                )
                            }
                            callback?.onPairingFailed(targetIp, 0)
                        }
                    } else {
                        mainScope.launch {
                            WifiAdbConnection.updateState(WifiAdbState.Idle)
                            WifiAdbConnection.tryEmitEvent(
                                WifiAdbEvent.PairConnectFailed("No target IP for connect discovery")
                            )
                        }
                    }
                }, 10, TimeUnit.SECONDS)

                pairConnectDiscoveryListener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) {
                        Log.d(TAG, "NSD connect discovery started: $serviceType")
                    }

                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        Log.e(TAG, "NSD connect discovery start failed: errorCode=$errorCode")
                        if (connectionHandled.compareAndSet(false, true)) {
                            discoveryTimeout.cancel(false)
                            mainScope.launch {
                                WifiAdbConnection.updateState(WifiAdbState.Idle)
                                WifiAdbConnection.tryEmitEvent(
                                    WifiAdbEvent.PairConnectFailed("Discovery failed (error $errorCode)")
                                )
                            }
                        }
                    }

                    override fun onDiscoveryStopped(serviceType: String) {
                        Log.d(TAG, "NSD connect discovery stopped: $serviceType")
                    }

                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                        Log.e(TAG, "NSD connect discovery stop failed: $errorCode")
                    }

                    override fun onServiceFound(info: NsdServiceInfo) {
                        if (connectionHandled.get()) return
                        Log.d(TAG, "NSD found service: ${info.serviceName}")
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(
                            info,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(
                                    serviceInfo: NsdServiceInfo,
                                    errorCode: Int
                                ) {
                                    Log.w(TAG, "NSD resolve failed: errorCode=$errorCode")
                                }

                                override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                                    if (connectionHandled.get()) return

                                    val ip = resolvedService.host?.hostAddress ?: return
                                    val port = resolvedService.port
                                    val key = "$ip:$port"

                                    Log.d(
                                        TAG,
                                        "NSD resolved service at $key (looking for: $targetIp)"
                                    )

                                    // If we have a target IP, only connect to that device
                                    if (targetIp != null && ip != targetIp) {
                                        Log.d(TAG, "Ignoring $key, not matching target $targetIp")
                                        return
                                    }

                                    // Found matching service - connect
                                    connectionHandled.set(true)
                                    discoveryTimeout.cancel(false)

                                    try {
                                        nsdManager.stopServiceDiscovery(pairConnectDiscoveryListener)
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Error stopping NSD discovery", e)
                                    }

                                    mainScope.launch {
                                        WifiAdbConnection.updateState(
                                            WifiAdbState.Connecting(
                                                address = key
                                            )
                                        )
                                    }

                                    connect(
                                        ip, port,
                                        object : ConnectionListener {
                                            override fun onConnectionSuccess() {
                                                val serial = getDeviceSerialNumber()
                                                val deviceName = getDeviceName()
                                                Log.d(
                                                    TAG,
                                                    "Device info - Serial: $serial, Name: $deviceName"
                                                )

                                                val connectedDevice = WifiAdbDevice(
                                                    ip = ip,
                                                    port = port,
                                                    deviceName = deviceName,
                                                    isPaired = true,
                                                    lastConnected = System.currentTimeMillis(),
                                                    serialNumber = serial
                                                )
                                                ioScope.launch {
                                                    deviceDao.insertDevice(
                                                        connectedDevice.toEntity()
                                                    )
                                                }
                                                currentDevice = connectedDevice
                                                WifiAdbConnection.setCurrentDevice(connectedDevice)

                                                mainScope.launch {
                                                    WifiAdbConnection.setDeviceConnected(
                                                        connectedDevice.id, key
                                                    )
                                                    WifiAdbConnection.tryEmitEvent(
                                                        WifiAdbEvent.ConnectSuccess(
                                                            connectedDevice.id,
                                                            key
                                                        )
                                                    )
                                                }
                                                Log.d(TAG, "Connected successfully to $ip:$port")
                                                callback?.onPairingSuccess(ip, port)
                                            }

                                            override fun onConnectionFailed() {
                                                mainScope.launch {
                                                    WifiAdbConnection.updateState(WifiAdbState.Disconnected())
                                                    WifiAdbConnection.tryEmitEvent(
                                                        WifiAdbEvent.PairConnectFailed(key)
                                                    )
                                                }
                                                Log.e(TAG, "Failed to connect to $ip:$port")
                                                callback?.onPairingFailed(ip, port)
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }

                    override fun onServiceLost(info: NsdServiceInfo) {
                        Log.d(TAG, "NSD service lost: ${info.serviceName}")
                    }
                }

                nsdManager.discoverServices(
                    TLS_CONNECT,
                    NsdManager.PROTOCOL_DNS_SD,
                    pairConnectDiscoveryListener
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error in NSD connect discovery", e)
                mainScope.launch {
                    WifiAdbConnection.updateState(WifiAdbState.Idle)
                    WifiAdbConnection.tryEmitEvent(
                        WifiAdbEvent.PairConnectFailed("Discovery error: ${e.message}")
                    )
                }
            }
        }
    }

    // region Low-Level Connection

    override fun pair(ip: String, port: Int, pairingCode: String, listener: PairingListener?) {
        executor.submit {
            try {
                val manager = AdbConnectionManager.getInstance(context)
                val status = manager.pair(ip, port, pairingCode)
                if (status) {
                    listener?.onPairingSuccess()
                } else {
                    listener?.onPairingFailed()
                }
            } catch (e: Throwable) {
                Log.e(TAG, "pair() failed", e)
                listener?.onPairingFailed()
            }
        }
    }

    override fun connect(ip: String?, port: Int, callback: ConnectionListener?) {
        executor.submit {
            try {
                val manager = AdbConnectionManager.getInstance(context)
                val actualIp = ip ?: getHostIpAddress(context)
                val connected = manager.connect(actualIp, port)
                if (connected) {
                    // Retrieve device serial and name for proper identification
                    val serial = getDeviceSerialNumber()
                    val deviceName = getDeviceName()
                    Log.d(TAG, "Connected! Device info - Serial: $serial, Name: $deviceName")

                    // Save device with serial number
                    val connectedDevice = WifiAdbDevice(
                        ip = actualIp,
                        port = port,
                        deviceName = deviceName,
                        isPaired = true,
                        lastConnected = System.currentTimeMillis(),
                        serialNumber = serial
                    )
                    ioScope.launch { deviceDao.insertDevice(connectedDevice.toEntity()) }
                    currentDevice = connectedDevice
                    WifiAdbConnection.setCurrentDevice(connectedDevice)
                    Log.d(TAG, "Saved device: ${connectedDevice.id}")

                    callback?.onConnectionSuccess()
                } else {
                    callback?.onConnectionFailed()
                }
            } catch (e: Throwable) {
                Log.e(TAG, "connect() failed", e)
                callback?.onConnectionFailed()
            }
        }
    }

    override fun connect(
        ip: String?,
        port: Int,
        callback: TcpIpAdbRepository.TcpIpConnectionListener?
    ) {
        executor.submit {
            try {
                val manager = AdbConnectionManager.getInstance(context)
                val actualIp = ip ?: getHostIpAddress(context)
                val connected = manager.connect(actualIp, port)
                if (connected) {
                    callback?.onConnectionSuccess()
                } else {
                    callback?.onConnectionFailed()
                }
            } catch (e: Throwable) {
                Log.e(TAG, "connect() failed", e)
                callback?.onConnectionFailed()
            }
        }
    }

    // region Device Info Utilities

    /**
     * Retrieves the device serial number by running 'getprop ro.serialno'
     * Returns null if unable to retrieve
     */
    private fun getDeviceSerialNumber(): String? = readDeviceProperty(GETPROP_SERIAL)

    /**
     * Reads one device property, giving up rather than waiting forever.
     *
     * These calls sit between a connection being established and that connection being published to
     * the UI. A blocking read here left the pairing screen on Connecting indefinitely and took the
     * connect executor thread with it, so the timeouts meant to rescue the attempt could not run
     * either. The bounded reader turns a silent daemon into a missing property instead.
     */
    private fun readDeviceProperty(service: String): String? {
        val manager = runCatching { AdbConnectionManager.getInstance(context) }.getOrNull()
        if (manager == null || !manager.isConnected) return null

        var stream: AdbStream? = null
        return try {
            val opened = manager.openStream(service)
            stream = opened
            deviceInfoReader
                .lines(opened.openInputStream()) { opened.isClosed }
                .firstOrNull()
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read device property via $service", e)
            null
        } finally {
            closeStreamQuietly(stream)
        }
    }

    private fun closeStreamQuietly(stream: AdbStream?) {
        try {
            stream?.close()
        } catch (e: Exception) {
            Log.d(TAG, "Stream already gone: ${e.message}")
        }
    }

    /**
     * Retrieves or generates a device name by getting the device model
     */
    private fun getDeviceName(): String = readDeviceProperty(GETPROP_MODEL) ?: UNKNOWN_DEVICE

    // region Shell Execution

    @Volatile
    private var isAborted = false

    /** The shell running the current v2 command, so an abort can stop its whole process group. */
    @Volatile
    private var shellProcessId: Int? = null

    private var currentDir = "/storage/emulated/0/"
    private val wifiDeviceChannel by lazy { WifiAdbDeviceChannel(context) }

    /**
     * Applies a `cd` by asking the device, and returns what is left to run.
     *
     * @return the command to execute, or null when there is nothing left, either because the input
     * was only a `cd` or because the directory was refused. The refusal is reported through [emit],
     * and a compound such as `cd /x && ls` does not run its remainder when the directory is bad.
     */
    private suspend fun applyDirectoryChange(
        commandText: String,
        emit: suspend (OutputLine) -> Unit
    ): String? {
        val target = ShellDirectory.targetOf(commandText) ?: return commandText

        val candidate = ShellDirectory.candidate(currentDir, target)
        val output = probeOnce(ShellDirectory.probeCommand(candidate))

        return when (val result = ShellDirectory.interpret(output)) {
            is DirectoryResult.Moved -> {
                currentDir = result.path
                emit(OutputLine(context.getString(R.string.changed_directory_to, result.path)))
                ShellDirectory.remainderOf(commandText)
            }

            is DirectoryResult.Rejected -> {
                val reason = result.reason
                    ?: context.getString(R.string.no_such_directory, candidate)
                emit(OutputLine(reason, isError = true))
                null
            }
        }
    }

    /** Runs a short command and returns everything it printed, or null when it could not run. */
    /** Runs a short command and returns everything it printed, or null when it could not run. */
    private fun probeOnce(command: String): String? = try {
        val manager = AdbConnectionManager.getInstance(context)
        if (manager.isConnected) readProbe(manager, command) else null
    } catch (e: Exception) {
        Log.e(TAG, "Directory probe failed", e)
        null
    }

    private fun readProbe(manager: AbsAdbConnectionManager, command: String): String {
        val stream = manager.openStream(SHELL_SERVICE_PREFIX + command)
        return try {
            probeReader.lines(stream.openInputStream()) { stream.isClosed }.joinToString("\n")
        } finally {
            closeProbeStream(stream)
        }
    }

    private fun closeProbeStream(stream: AdbStream) {
        try {
            stream.close()
        } catch (e: Exception) {
            Log.d(TAG, "Probe stream already closed: ${e.message}")
        }
    }

    /**
     * Build command with cd prefix if not in root.
     */
    private fun buildWifiAdbCommand(commandText: String): String {
        return if (currentDir != "/") {
            "cd '$currentDir' && $commandText"
        } else {
            commandText
        }
    }

    override fun execute(commandText: String): Flow<OutputLine> =
        when (val command = parseAdbCommandUseCase(commandText)) {
            is AdbCommand.Shell -> executeShell(command.command)
            is AdbCommand.Exec -> executeService(EXEC_SERVICE_PREFIX + command.command, false)
            is AdbCommand.DeviceService -> executeService(command.service, command.restartsDaemon)
            is AdbCommand.Host -> adbHostCommandExecutor.execute(command, this)
            is AdbCommand.Unsupported -> unsupportedFlow(command)
            is AdbCommand.InvalidUsage -> invalidUsageFlow(command)
        }.flowOn(Dispatchers.IO)

    private fun executeService(service: String, restartsDaemon: Boolean): Flow<OutputLine> =
        adbServiceExecutor.execute(
            service = service,
            restartsDaemon = restartsDaemon,
            reconnectCommand = reconnectCommandOrNull(service),
            onStreamOpened = { adbShellStream = it },
            onDaemonRestarted = { handleDaemonRestart() }
        ).onCompletion { adbShellStream = null }

    private fun reconnectCommandOrNull(service: String): String? {
        if (!service.startsWith(TCPIP_SERVICE_PREFIX)) return null
        val port = service.removePrefix(TCPIP_SERVICE_PREFIX)
        val ip = currentDevice?.ip ?: return null
        return "$RECONNECT_COMMAND_PREFIX$ip:$port"
    }

    private fun handleDaemonRestart() {
        adbShellStream = null
        disconnect()
    }

    private fun unsupportedFlow(command: AdbCommand.Unsupported): Flow<OutputLine> = flow {
        emit(
            OutputLine(
                context.getString(R.string.adb_unsupported_command, command.subcommand),
                isError = true
            )
        )
        hintResIdOrNull(command.hint)?.let { emit(OutputLine(context.getString(it), isError = false)) }
    }

    private fun hintResIdOrNull(hint: UnsupportedHint): Int? = when (hint) {
        UnsupportedHint.NONE -> null
        UnsupportedHint.USE_FILE_BROWSER -> R.string.adb_hint_use_file_browser
        UnsupportedHint.USE_SIDELOAD_SCREEN -> R.string.adb_hint_use_sideload
        UnsupportedHint.USE_PM_UNINSTALL -> R.string.adb_hint_use_pm_uninstall
        UnsupportedHint.HOST_ONLY -> R.string.adb_hint_host_only
        UnsupportedHint.INTERACTIVE_SHELL -> R.string.adb_hint_interactive_shell
    }

    private fun invalidUsageFlow(command: AdbCommand.InvalidUsage): Flow<OutputLine> = flow {
        emit(OutputLine(context.getString(R.string.adb_usage, command.usage), isError = true))
    }

    private fun executeShell(commandText: String): Flow<OutputLine> = flow {
        val normalized = ShellCommandNormalizer.normalize(commandText)
        val actualCommand = applyDirectoryChange(normalized) { emit(it) } ?: return@flow
        val manager = AdbConnectionManager.getInstance(context)
        if (!manager.isConnected) {
            emit(OutputLine("ADB not connected", isError = true))
            return@flow
        }
        val singleSpec = UninstallCommandParser.parse(actualCommand)
        if (singleSpec != null) {
            runWifiSingleUninstall(manager, actualCommand, singleSpec) { emit(it) }
            return@flow
        }
        val effective = prepareWifiCompoundCommand(actualCommand)
        val captured = mutableListOf<OutputLine>()
        executeRawWifiShell(manager, buildWifiAdbCommand(effective)) { line ->
            captured += line
            emit(line)
        }
        A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false) {
            emit(it)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun runWifiSingleUninstall(
        manager: AbsAdbConnectionManager,
        actualCommand: String,
        spec: UninstallCommandSpec,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val captured = mutableListOf<OutputLine>()
        executeRawWifiShell(manager, buildWifiAdbCommand(actualCommand)) { captured += it }
        val wasBlocked = captured.any { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
        if (!wasBlocked) {
            captured.forEach { emitLine(it) }
            A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false, emitLine)
            return
        }
        val classpath = resolveWifiHelperClasspath()
        if (classpath == null) {
            captured.forEach { emitLine(it) }
            return
        }
        captured
            .filterNot { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
            .forEach { emitLine(it) }
        val helperCmd = A17ExecutionCompat.buildDirectUninstallCommand(classpath, spec)
        executeRawWifiShell(manager, buildWifiAdbCommand(helperCmd), emitLine)
    }

    private suspend fun prepareWifiCompoundCommand(actualCommand: String): String {
        if (!UninstallCommandParser.mayInvokeUninstall(actualCommand)) return actualCommand
        val classpath = resolveWifiHelperClasspath() ?: return actualCommand
        return A17ExecutionCompat.prepareCommand(actualCommand, classpath)
    }

    private suspend fun resolveWifiHelperClasspath(): String? {
        val isOwnOrLoopback = currentDevice == null || currentDevice?.isOwnDevice == true
        return if (isOwnOrLoopback) {
            runCatching { context.applicationInfo?.sourceDir }.getOrNull()?.takeIf { it.isNotBlank() }
        } else if (pmHelperDeployer.deploy(wifiDeviceChannel).isSuccess) {
            ShellCompatConstants.PM_HELPER_REMOTE_PATH
        } else {
            null
        }
    }

    private suspend fun executeRawWifiShell(
        manager: AbsAdbConnectionManager,
        fullCommand: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val collector = FlowCollector<OutputLine> { line -> emitLine(line) }
        isAborted = false
        try {
            closeActiveShellStream()
            if (ShellProtocolV2.supportedBy(manager.adbConnection?.banner.orEmpty())) {
                collector.readShellV2(manager, fullCommand)
            } else {
                collector.readLegacyShell(manager, fullCommand)
            }
            Log.d(TAG, "Command completed. Aborted: $isAborted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isAborted) {
                emitLine(OutputLine(context.getString(R.string.shell_connection_lost), isError = true))
                Log.e("WifiAdbShell", "execute() failed", e)
            } else {
                Log.d(TAG, "Command was aborted, ignoring exception: ${e.message}")
            }
        } finally {
            closeActiveShellStream()
            adbShellStream = null
            Log.d(TAG, "Shell stream cleaned up")
        }
    }

    private fun closeActiveShellStream() {
        try {
            adbShellStream?.close()
        } catch (_: Exception) {
        }
    }

    /**
     * Runs [fullCommand] on the legacy `shell:` service, for devices without shell v2. The command runs
     * in a terminal there and nothing marks its end, so it is taken to have finished after a quiet
     * spell.
     */
    private suspend fun FlowCollector<OutputLine>.readLegacyShell(
        manager: AbsAdbConnectionManager,
        fullCommand: String
    ) {
        val stream = manager.openStream("shell:$fullCommand")
        adbShellStream = stream

        val input = stream.openInputStream()
        val lineBuffer = StringBuilder()
        val rawBuffer = ByteArray(SHELL_READ_BUFFER_SIZE)
        var lastDataTimeMs = System.currentTimeMillis()

        while (!isAborted) {
            val available = availableOrEnd(input, stream) ?: break
            if (available > 0) {
                val bytesRead = input.read(rawBuffer, 0, minOf(available, rawBuffer.size))
                if (bytesRead < 0) break
                lastDataTimeMs = System.currentTimeMillis()
                lineBuffer.append(String(rawBuffer, 0, bytesRead, StandardCharsets.UTF_8))
                var newlineIdx: Int
                while (lineBuffer.indexOf('\n').also { newlineIdx = it } >= 0) {
                    emit(
                        OutputLine(
                            lineBuffer.substring(0, newlineIdx).trimEnd('\r'),
                            isError = false
                        )
                    )
                    lineBuffer.delete(0, newlineIdx + 1)
                }
            } else {
                if (System.currentTimeMillis() - lastDataTimeMs >= SHELL_IDLE_TIMEOUT_MS) {
                    break
                }
                Thread.sleep(SHELL_POLL_INTERVAL_MS)
            }
        }

        if (lineBuffer.isNotEmpty()) {
            emit(OutputLine(lineBuffer.toString().trimEnd('\r'), isError = false))
        }
    }

    /**
     * Runs [fullCommand] without a terminal, so output is not reformatted for one, and ends on the
     * daemon's exit packet rather than on a quiet spell.
     */
    private suspend fun FlowCollector<OutputLine>.readShellV2(
        manager: AbsAdbConnectionManager,
        fullCommand: String
    ) {
        val stream = manager.openStream(
            ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.withPidPreamble(fullCommand)
        )
        adbShellStream = stream
        stream.openOutputStream().apply {
            write(ShellProtocolV2.closeStdinPacket())
            flush()
        }

        val reader = ShellV2OutputReader()
        val input = stream.openInputStream()
        val buffer = ByteArray(SHELL_READ_BUFFER_SIZE)

        try {
            while (!isAborted && !reader.isFinished) {
                val chunk = readChunk(input, stream, buffer) ?: break
                reader.feed(chunk).forEach { emit(it) }
                shellProcessId = reader.processId
            }
            reader.finish().forEach { emit(it) }
        } finally {
            shellProcessId = null
        }
    }

    /**
     * Stops what an aborted v2 command left running. Closing its stream only signals the shell, so a
     * silent child such as `sleep` would otherwise outlive the abort.
     */
    private fun killShellProcessGroup(pid: Int) {
        try {
            val manager = AdbConnectionManager.getInstance(context)
            if (!manager.isConnected) return

            val stream = manager.openStream(
                ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.killCommand(pid)
            )
            try {
                awaitShellExit(stream)
            } finally {
                stream.close()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not stop the aborted command's process group", e)
        }
    }

    private fun awaitShellExit(stream: AdbStream) {
        val reader = ShellV2OutputReader()
        val input = stream.openInputStream()
        val buffer = ByteArray(SHELL_READ_BUFFER_SIZE)
        val deadline = System.currentTimeMillis() + KILL_TIMEOUT_MS

        while (!reader.isFinished && System.currentTimeMillis() < deadline) {
            reader.feed(readChunk(input, stream, buffer) ?: return)
        }
    }

    /**
     * @return the bytes that arrived, an empty array after a short wait when none had, or null once the
     * stream has ended.
     */
    private fun readChunk(input: InputStream, stream: AdbStream, buffer: ByteArray): ByteArray? {
        val available = availableOrEnd(input, stream) ?: return null
        if (available == 0) {
            Thread.sleep(SHELL_POLL_INTERVAL_MS)
            return ByteArray(0)
        }
        val bytesRead = input.read(buffer, 0, minOf(available, buffer.size))
        return if (bytesRead < 0) null else buffer.copyOf(bytesRead)
    }

    /**
     * @return the bytes waiting, or null once the peer closed the stream, which is how a finished
     * command ends.
     *
     * The stream throws from [java.io.InputStream.available] the moment it is closed. Letting that
     * reach the outer catch reported a finished command as `Error: Stream closed.`, and skipped the
     * flush that emits a final line with no trailing newline. Whether it was a close or a genuine
     * failure is decided by the stream itself rather than by the message text, which is not fixed.
     */
    private fun availableOrEnd(input: InputStream, stream: AdbStream): Int? = try {
        input.available()
    } catch (e: IOException) {
        if (stream.isClosed) null else throw e
    }

    override fun abortShell() {
        Log.d(TAG, "abortShell() called")
        isAborted = true
        shellProcessId?.let { pid -> ioScope.launch { killShellProcessGroup(pid) } }
        try {
            adbShellStream?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing adbShellStream", e)
        }
        adbShellStream = null
    }

    override fun stopMdnsDiscovery() {
        discoveryExecutor.submit { stopMdnsDiscoveryInternal() }
    }

    private fun stopMdnsDiscoveryInternal() {
        val hadActiveQrPairing = stopQrMdnsResourcesOnly()
        clearCachedConnectPorts()
        mainScope.launch {
            val currentState = WifiAdbConnection.currentState
            val isQrOwnedPairing = synchronized(discoveryLock) {
                lastPairingAttemptFlow == PAIRING_FLOW_QR
            }
            val shouldResetPairing =
                currentState is WifiAdbState.Pairing && hadActiveQrPairing && isQrOwnedPairing
            if (currentState is WifiAdbState.Discovering || shouldResetPairing) {
                WifiAdbConnection.updateState(WifiAdbState.Idle)
            }
        }
    }

    private fun stopQrMdnsResourcesOnly(): Boolean {
        val closingJmDns: JmDNS?
        val hadActiveQrPairing: Boolean
        synchronized(discoveryLock) {
            qrPairingSessionToken += 1
            closingJmDns = jmDns
            jmDns = null
            hadActiveQrPairing = isQrPairingAttemptActive
            isQrPairingAttemptActive = false
            stopQrPairingNsdDiscoveryLocked()
        }
        stopParallelConnectDiscovery()
        releaseMdnsLock()
        if (closingJmDns != null) {
            submitJmDnsClose(closingJmDns)
        }
        return hadActiveQrPairing
    }

    private fun stopQrPairingNsdDiscoveryLocked() {
        try {
            qrPairingNsdListener?.let { listener ->
                qrPairingNsdManager?.stopServiceDiscovery(listener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping QR NSD discovery", e)
        }
        qrPairingNsdListener = null
        qrPairingNsdManager = null
    }

    private fun submitJmDnsClose(instance: JmDNS) {
        val closeFuture = jmDnsCloseExecutor.submit {
            try {
                instance.close()
            } catch (e: IOException) {
                Log.e(TAG, "Error closing JmDNS", e)
            }
        }
        synchronized(discoveryLock) {
            pendingJmDnsClose = closeFuture
        }
    }

    private fun awaitPendingJmDnsClose() {
        val pending = synchronized(discoveryLock) {
            pendingJmDnsClose.also { pendingJmDnsClose = null }
        } ?: return
        try {
            pending.get(JMDNS_CLOSE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            Log.w(TAG, "Timed out waiting for previous JmDNS close", e)
        } catch (e: ExecutionException) {
            Log.w(TAG, "Previous JmDNS close failed", e)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    // region Device CRUD

    override fun getSavedDevicesFlow(): Flow<List<WifiAdbDevice>> =
        deviceDao.getAllDevices().map { entities ->
            entities.toDomainList().filter { it.ip != LOOPBACK_HOST }
        }

    override suspend fun saveDevice(device: WifiAdbDevice) {
        deviceDao.insertDevice(device.toEntity())
    }

    override suspend fun updateDevice(device: WifiAdbDevice) {
        deviceDao.updateDevice(device.toEntity())
    }

    override suspend fun removeDevice(device: WifiAdbDevice) {
        deviceDao.deleteDevice(device.toEntity())
    }

    // region Reconnection Flow

    private var currentDevice: WifiAdbDevice? = null

    override fun cancelReconnect() {
        Log.d(TAG, "cancelReconnect() called")
        isReconnectCancelled = true
        currentReconnectingDeviceId = null

        // Cancel scheduled timeout
        activeReconnectTimeout?.let { future ->
            future.cancel(false)
            Log.d(TAG, "Cancelled reconnect timeout")
        }
        activeReconnectTimeout = null

        // Cancel serial match job
        serialMatchJob?.cancel()
        serialMatchJob = null

        // Stop NSD discovery
        activeDiscoveryListener?.let { listener ->
            try {
                activeNsdManager?.stopServiceDiscovery(listener)
                Log.d(TAG, "Stopped NSD discovery")
            } catch (e: Exception) {
                // May throw if discovery already stopped
                Log.d(TAG, "Error stopping NSD discovery (may already be stopped): ${e.message}")
            }
        }
        activeDiscoveryListener = null
        activeNsdManager = null

        // Only reset state if not currently connected - preserve existing connection
        mainScope.launch {
            val currentState = WifiAdbConnection.currentState
            if (!currentState.isConnected) {
                WifiAdbConnection.updateState(WifiAdbState.Idle)
            }
        }
    }

    override fun reconnect(device: WifiAdbDevice, listener: ReconnectListener?) {
        // Cancel any ongoing reconnect to a different device
        val previousDeviceId = currentReconnectingDeviceId
        if (previousDeviceId != null && previousDeviceId != device.id) {
            Log.d(
                TAG,
                "Cancelling previous reconnect to $previousDeviceId, starting reconnect to ${device.id}"
            )
            // Cancel previous reconnect resources silently (don't update state to None)
            activeReconnectTimeout?.cancel(false)
            activeReconnectTimeout = null
            activeDiscoveryListener?.let { listener ->
                try {
                    activeNsdManager?.stopServiceDiscovery(listener)
                } catch (e: Exception) {
                    // Ignore - may already be stopped
                }
            }
            activeDiscoveryListener = null
            activeNsdManager = null
        }

        // Set current reconnecting device ID and reset cancellation flag
        currentReconnectingDeviceId = device.id
        isReconnectCancelled = false

        executor.submit {
            try {
                val manager = AdbConnectionManager.getInstance(context)

                // Check if already connected to this device
                if (manager.isConnected && currentDevice?.id == device.id) {
                    Log.d(TAG, "Already connected to ${device.id}")
                    currentReconnectingDeviceId = null
                    listener?.onReconnectSuccess()
                    return@submit
                }

                // Disconnect any existing connection first
                if (manager.isConnected) {
                    Log.d(TAG, "Disconnecting existing connection before reconnect...")
                    try {
                        manager.disconnect()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error disconnecting before reconnect", e)
                    }
                }

                mainScope.launch {
                    WifiAdbConnection.updateState(WifiAdbState.Reconnecting(device.id))
                }

                // For own device, get current local IP since it might have changed
                val targetIp = if (device.isOwnDevice) {
                    val wifi =
                        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    val currentIp = getLocalIpAddress(wifi)
                    if (currentIp != null) {
                        Log.d(TAG, "Own device reconnect - using current local IP: $currentIp")
                        currentIp
                    } else {
                        Log.d(TAG, "Could not get current local IP, using saved: ${device.ip}")
                        device.ip
                    }
                } else {
                    device.ip
                }

                Log.d(TAG, "Attempting direct connect to $targetIp:${device.port}")

                // Try direct connect first with current IP and stored port
                try {
                    val connected = manager.connect(targetIp, device.port)
                    if (connected) {
                        Log.d(TAG, "Direct connect succeeded for ${device.id}")
                        // Update device with current IP in case it changed
                        currentDevice = device.copy(
                            ip = targetIp, lastConnected = System.currentTimeMillis()
                        )
                        ioScope.launch { deviceDao.updateDevice(currentDevice!!.toEntity()) }
                        WifiAdbConnection.setCurrentDevice(currentDevice)
                        mainScope.launch {
                            WifiAdbConnection.setDeviceConnected(
                                device.id,
                                "$targetIp:${device.port}"
                            )
                            WifiAdbConnection.tryEmitEvent(
                                WifiAdbEvent.ReconnectSuccess(device.id)
                            )
                        }
                        listener?.onReconnectSuccess()
                        return@submit
                    } else {
                        Log.d(TAG, "Direct connect returned false for ${device.id}")
                    }
                } catch (e: AdbPairingRequiredException) {
                    // Device needs re-pairing - public key not saved on target
                    Log.d(TAG, "Device requires re-pairing: ${device.id}")
                    mainScope.launch {
                        WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                        WifiAdbConnection.tryEmitEvent(
                            WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = true)
                        )
                    }
                    listener?.onReconnectFailed(requiresPairing = true)
                    return@submit
                } catch (e: Exception) {
                    Log.d(TAG, "Direct connect failed for ${device.id}: ${e.message}")
                }

                // Direct connect failed, try mDNS discovery for new port
                Log.d(TAG, "Direct connect failed, trying mDNS discovery for $targetIp...")
                discoverConnectServiceForReconnect(device, listener)
            } catch (e: Throwable) {
                Log.e(TAG, "reconnect() failed", e)
                mainScope.launch {
                    WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                    WifiAdbConnection.tryEmitEvent(
                        WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                    )
                }
                listener?.onReconnectFailed(requiresPairing = false)
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("DefaultLocale")
    private fun discoverConnectServiceForReconnect(
        device: WifiAdbDevice,
        listener: ReconnectListener?
    ) {
        if (!LocalNetworkPermission.isGranted(context)) {
            Log.w(TAG, "Skipping reconnect discovery without local network permission")
            mainScope.launch {
                WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                WifiAdbConnection.tryEmitEvent(
                    WifiAdbEvent.LocalNetworkPermissionDenied(device.ip)
                )
            }
            listener?.onReconnectFailed(requiresPairing = false)
            return
        }
        try {
            val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager

            // Get current local IP for own device
            val wifi =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val currentLocalIp = getLocalIpAddress(wifi)

            // For own device, use current local IP since it might change between sessions
            val targetIp = if (device.isOwnDevice && currentLocalIp != null) {
                Log.d(TAG, "Own device reconnect - using current local IP: $currentLocalIp")
                currentLocalIp
            } else {
                Log.d(TAG, "Other device reconnect - using saved IP: ${device.ip}")
                device.ip
            }
            // Track state
            val connectionHandled = AtomicBoolean(false)

            // Check if already cancelled before starting
            if (isReconnectCancelled) {
                Log.d(TAG, "Reconnect was cancelled before NSD discovery started")
                return
            }

            // Track the device ID we're reconnecting to for this attempt
            val reconnectDeviceId = device.id

            // Set timeout for discovery
            activeReconnectTimeout = timeoutScheduler.schedule({
                // Only update state if we're still reconnecting to the same device
                if (connectionHandled.get() || isReconnectCancelled || currentReconnectingDeviceId != reconnectDeviceId) {
                    Log.d(
                        TAG,
                        "Ignoring timeout - handled: ${connectionHandled.get()}, cancelled: $isReconnectCancelled, currentDevice: $currentReconnectingDeviceId, thisDevice: $reconnectDeviceId"
                    )
                    return@schedule
                }
                connectionHandled.set(true)

                Log.d(TAG, "NsdManager discovery timeout for reconnect")

                try {
                    activeDiscoveryListener?.let { nsdManager.stopServiceDiscovery(it) }
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping discovery on timeout", e)
                }
                activeDiscoveryListener = null
                activeNsdManager = null
                activeReconnectTimeout = null

                // For own device, timeout likely means wireless debugging is off
                if (device.isOwnDevice) {
                    currentReconnectingDeviceId = null
                    mainScope.launch {
                        WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                        WifiAdbConnection.tryEmitEvent(WifiAdbEvent.WirelessDebuggingOff(device.id))
                    }
                    listener?.onReconnectFailed(requiresPairing = false)
                } else if (!device.serialNumber.isNullOrBlank()) {
                    // Try serial matching as fallback for devices with saved serial
                    // Keep currentReconnectingDeviceId set - serial matching needs it!
                    Log.d(TAG, "Port discovery timeout, trying serial matching for ${device.id}")
                    discoverAndMatchBySerial(device, listener)
                } else {
                    currentReconnectingDeviceId = null
                    mainScope.launch {
                        WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                        WifiAdbConnection.tryEmitEvent(
                            WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                        )
                    }
                    listener?.onReconnectFailed(requiresPairing = false)
                }
            }, 6, TimeUnit.SECONDS)

            activeDiscoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    Log.d(TAG, "Reconnect mDNS discovery started: $serviceType")
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.e(TAG, "Reconnect discovery start failed: $errorCode")
                    if (!isReconnectCancelled && connectionHandled.compareAndSet(false, true)) {
                        activeReconnectTimeout?.cancel(false)
                        activeReconnectTimeout = null
                        activeDiscoveryListener = null
                        activeNsdManager = null
                        listener?.onReconnectFailed(requiresPairing = false)
                    }
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    Log.d(TAG, "Reconnect discovery stopped: $serviceType")
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.e(TAG, "Reconnect discovery stop failed: $errorCode")
                }

                override fun onServiceFound(info: NsdServiceInfo) {
                    if (connectionHandled.get() || isReconnectCancelled) return
                    nsdManager.resolveService(
                        info,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(
                                serviceInfo: NsdServiceInfo,
                                errorCode: Int
                            ) {
                                Log.w(TAG, "Resolve failed: errorCode $errorCode")
                            }

                            override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                                if (connectionHandled.get() || isReconnectCancelled) return

                                val ip = resolvedService.host?.hostAddress ?: return
                                val port = resolvedService.port

                                Log.d(
                                    TAG,
                                    "Reconnect: Found service at $ip:$port (looking for $targetIp)"
                                )

                                // Match IP for own device (check against all network interfaces)
                                // or exact IP match for other devices
                                val isMatch = if (device.isOwnDevice) {
                                    isMatchingLocalNetwork(ip)
                                } else {
                                    ip == targetIp
                                }

                                if (!isMatch) {
                                    Log.d(TAG, "Reconnect: Ignoring service at $ip (not matching)")
                                    return
                                }

                                // Found matching service - connect!
                                connectionHandled.set(true)
                                activeReconnectTimeout?.cancel(false)
                                activeReconnectTimeout = null

                                try {
                                    nsdManager.stopServiceDiscovery(activeDiscoveryListener)
                                } catch (e: Exception) {
                                    Log.e(TAG, "Error stopping discovery after finding service", e)
                                }
                                activeDiscoveryListener = null
                                activeNsdManager = null

                                // Final check for cancellation before connecting
                                if (isReconnectCancelled) {
                                    Log.d(TAG, "Reconnect cancelled just before connect")
                                    return
                                }

                                Log.d(TAG, "Reconnect: Connecting to $ip:$port")

                                val key = "$ip:$port"
                                mainScope.launch {
                                    WifiAdbConnection.updateState(
                                        WifiAdbState.Connecting(address = key, deviceId = device.id)
                                    )
                                }

                                connect(
                                    ip, port,
                                    object : ConnectionListener {
                                        override fun onConnectionSuccess() {
                                            // Clear reconnecting device ID on success
                                            currentReconnectingDeviceId = null
                                            // Update device with new IP/port if they changed
                                            currentDevice = device.copy(
                                                ip = ip,
                                                port = port,
                                                lastConnected = System.currentTimeMillis()
                                            )
                                            ioScope.launch { deviceDao.updateDevice(currentDevice!!.toEntity()) }
                                            WifiAdbConnection.setCurrentDevice(currentDevice)
                                            mainScope.launch {
                                                WifiAdbConnection.setDeviceConnected(device.id, key)
                                                WifiAdbConnection.tryEmitEvent(
                                                    WifiAdbEvent.ReconnectSuccess(device.id)
                                                )
                                            }
                                            listener?.onReconnectSuccess()
                                        }

                                        override fun onConnectionFailed() {
                                            // Try serial matching for devices with saved serial
                                            if (!device.serialNumber.isNullOrBlank()) {
                                                Log.d(
                                                    TAG,
                                                    "Connection failed, trying serial matching for ${device.id}"
                                                )
                                                discoverAndMatchBySerial(device, listener)
                                            } else {
                                                // No serial available, emit failure
                                                currentReconnectingDeviceId = null
                                                mainScope.launch {
                                                    WifiAdbConnection.updateState(
                                                        WifiAdbState.Disconnected(
                                                            device.id
                                                        )
                                                    )
                                                    WifiAdbConnection.tryEmitEvent(
                                                        WifiAdbEvent.ReconnectFailed(
                                                            device.id,
                                                            requiresPairing = false
                                                        )
                                                    )
                                                }
                                                // Only call listener if still relevant
                                                if (reconnectDeviceId == device.id) {
                                                    listener?.onReconnectFailed(requiresPairing = false)
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    )
                }

                override fun onServiceLost(info: NsdServiceInfo) {
                    Log.d(TAG, "Reconnect: Service lost - ${info.serviceName}")
                }
            }

            activeNsdManager = nsdManager
            nsdManager.discoverServices(
                TLS_CONNECT,
                NsdManager.PROTOCOL_DNS_SD,
                activeDiscoveryListener
            )
            Log.d(TAG, "Started NsdManager discovery for reconnect to $targetIp")
        } catch (e: Exception) {
            Log.e(TAG, "Error discovering connect service for reconnect", e)
            currentReconnectingDeviceId = null
            mainScope.launch {
                WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                WifiAdbConnection.tryEmitEvent(
                    WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                )
            }
            listener?.onReconnectFailed(requiresPairing = false)
        }
    }

    // Job for serial matching to enable cancellation
    private var serialMatchJob: Job? = null

    /**
     * Step 3 of reconnect: Discover ALL connect services on the network,
     * match by service name (which contains serial), and connect.
     * Service name format: adb-{serial}-{random}
     */
    @Suppress("DEPRECATION")
    @SuppressLint("DefaultLocale")
    private fun discoverAndMatchBySerial(
        device: WifiAdbDevice,
        listener: ReconnectListener?
    ) {
        // Only proceed if device has a saved serial number
        if (device.serialNumber.isNullOrBlank()) {
            Log.d(TAG, "Serial matching skipped - no saved serial for ${device.id}")
            currentReconnectingDeviceId = null
            mainScope.launch {
                WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                WifiAdbConnection.tryEmitEvent(
                    WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                )
            }
            listener?.onReconnectFailed(requiresPairing = false)
            return
        }

        Log.d(
            TAG,
            "Starting serial matching discovery for ${device.id} (serial: ${device.serialNumber})"
        )

        // Cancel any previous serial match job
        serialMatchJob?.cancel()

        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        var matchFound = false
        val reconnectDeviceId = device.id
        val targetSerial = device.serialNumber

        // Set a timeout for discovery
        val discoveryTimeout = timeoutScheduler.schedule({
            if (!matchFound && !isReconnectCancelled && currentReconnectingDeviceId == reconnectDeviceId) {
                Log.d(TAG, "Serial matching discovery timeout - device not found")

                try {
                    activeDiscoveryListener?.let { nsdManager.stopServiceDiscovery(it) }
                } catch (e: Exception) {
                    // Ignore
                }
                activeDiscoveryListener = null
                activeNsdManager = null

                currentReconnectingDeviceId = null
                mainScope.launch {
                    WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                    WifiAdbConnection.tryEmitEvent(
                        WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                    )
                }
                listener?.onReconnectFailed(requiresPairing = false)
            }
        }, 10, TimeUnit.SECONDS)

        activeDiscoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                Log.d(TAG, "Serial matching discovery started")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(TAG, "Serial matching discovery start failed: $errorCode")
                discoveryTimeout.cancel(false)
                currentReconnectingDeviceId = null
                mainScope.launch {
                    WifiAdbConnection.updateState(WifiAdbState.Disconnected(device.id))
                    WifiAdbConnection.tryEmitEvent(
                        WifiAdbEvent.ReconnectFailed(device.id, requiresPairing = false)
                    )
                }
                listener?.onReconnectFailed(requiresPairing = false)
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "Serial matching discovery stopped")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(TAG, "Serial matching discovery stop failed: $errorCode")
            }

            override fun onServiceFound(info: NsdServiceInfo) {
                if (matchFound || isReconnectCancelled) return

                val serviceName = info.serviceName
                Log.d(TAG, "Serial matching: Found service $serviceName")

                // Check if service name contains our serial
                // Service name format: adb-{serial}-{random}
                if (targetSerial != null && serviceName.contains(targetSerial, ignoreCase = true)) {
                    Log.d(TAG, "Serial matching: Service name matches! Resolving $serviceName")

                    nsdManager.resolveService(
                        info,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(
                                serviceInfo: NsdServiceInfo,
                                errorCode: Int
                            ) {
                                Log.e(
                                    TAG,
                                    "Serial matching: Resolve failed for matching service: $errorCode"
                                )
                            }

                            override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                                if (matchFound || isReconnectCancelled) return

                                val ip = resolvedService.host?.hostAddress ?: return
                                val port = resolvedService.port

                                Log.d(TAG, "Serial matching: Matched device at $ip:$port")
                                matchFound = true
                                discoveryTimeout.cancel(false)

                                // Stop discovery
                                try {
                                    nsdManager.stopServiceDiscovery(activeDiscoveryListener)
                                } catch (e: Exception) {
                                    // Ignore
                                }
                                activeDiscoveryListener = null
                                activeNsdManager = null

                                // Try to connect to the matched device
                                ioScope.launch {
                                    try {
                                        val manager = AdbConnectionManager.getInstance(context)

                                        // Disconnect any existing connection
                                        if (manager.isConnected) {
                                            try {
                                                manager.disconnect()
                                            } catch (e: Exception) {
                                            }
                                        }

                                        Log.d(
                                            TAG,
                                            "Serial matching: Connecting to matched device at $ip:$port"
                                        )
                                        val connected = manager.connect(ip, port)

                                        if (connected) {
                                            Log.d(TAG, "Serial matching: Connection successful!")

                                            // Update device with new IP and port
                                            currentDevice = device.copy(
                                                ip = ip,
                                                port = port,
                                                lastConnected = System.currentTimeMillis()
                                            )
                                            deviceDao.updateDevice(currentDevice!!.toEntity())
                                            WifiAdbConnection.setCurrentDevice(currentDevice)

                                            currentReconnectingDeviceId = null
                                            mainScope.launch {
                                                WifiAdbConnection.setDeviceConnected(
                                                    device.id,
                                                    "$ip:$port"
                                                )
                                                WifiAdbConnection.tryEmitEvent(
                                                    WifiAdbEvent.ReconnectSuccess(device.id)
                                                )
                                            }
                                            listener?.onReconnectSuccess()
                                        } else {
                                            Log.e(
                                                TAG,
                                                "Serial matching: Connection to matched device failed"
                                            )
                                            currentReconnectingDeviceId = null
                                            mainScope.launch {
                                                WifiAdbConnection.updateState(
                                                    WifiAdbState.Disconnected(
                                                        device.id
                                                    )
                                                )
                                                WifiAdbConnection.tryEmitEvent(
                                                    WifiAdbEvent.ReconnectFailed(
                                                        device.id,
                                                        requiresPairing = false
                                                    )
                                                )
                                            }
                                            listener?.onReconnectFailed(requiresPairing = false)
                                        }
                                    } catch (e: AdbPairingRequiredException) {
                                        Log.e(TAG, "Serial matching: Device requires re-pairing")
                                        currentReconnectingDeviceId = null
                                        mainScope.launch {
                                            WifiAdbConnection.updateState(
                                                WifiAdbState.Disconnected(
                                                    device.id
                                                )
                                            )
                                            WifiAdbConnection.tryEmitEvent(
                                                WifiAdbEvent.ReconnectFailed(
                                                    device.id,
                                                    requiresPairing = true
                                                )
                                            )
                                        }
                                        listener?.onReconnectFailed(requiresPairing = true)
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Serial matching: Connection error", e)
                                        currentReconnectingDeviceId = null
                                        mainScope.launch {
                                            WifiAdbConnection.updateState(
                                                WifiAdbState.Disconnected(
                                                    device.id
                                                )
                                            )
                                            WifiAdbConnection.tryEmitEvent(
                                                WifiAdbEvent.ReconnectFailed(
                                                    device.id,
                                                    requiresPairing = false
                                                )
                                            )
                                        }
                                        listener?.onReconnectFailed(requiresPairing = false)
                                    }
                                }
                            }
                        }
                    )
                }
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                Log.d(TAG, "Serial matching: Service lost ${info.serviceName}")
            }
        }

        activeNsdManager = nsdManager
        nsdManager.discoverServices(
            TLS_CONNECT,
            NsdManager.PROTOCOL_DNS_SD,
            activeDiscoveryListener
        )
        Log.d(TAG, "Started serial matching discovery for ${device.id}")
    }

    /**
     * Check if an IP matches any of our local network interfaces.
     */
    private fun isMatchingLocalNetwork(ip: String): Boolean {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            for (networkInterface in Collections.list(interfaces)) {
                if (networkInterface.isUp) {
                    for (inetAddress in Collections.list(networkInterface.inetAddresses)) {
                        if (ip == inetAddress.hostAddress) {
                            Log.d(TAG, "IP $ip matches network interface ${networkInterface.name}")
                            return true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking network interfaces", e)
        }
        return false
    }

    /**
     * Get current local IP address using NetworkInterface (more reliable).
     */
    @Suppress("DEPRECATION")
    @SuppressLint("DefaultLocale")
    private fun getLocalIpAddress(wifi: WifiManager): String? {
        // Method 1: Use NetworkInterface enumeration (most reliable)
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                if (networkInterface.isLoopback || !networkInterface.isUp) continue

                val name = networkInterface.name.lowercase()
                if (name.contains("wlan") || name.contains("wifi") || name.contains("eth")) {
                    val addresses = networkInterface.inetAddresses
                    while (addresses.hasMoreElements()) {
                        val address = addresses.nextElement()
                        if (!address.isLoopbackAddress && address is Inet4Address) {
                            return address.hostAddress
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting IP via NetworkInterface", e)
        }

        // Method 2: Fallback to WifiManager
        try {
            val wifiInfo = wifi.connectionInfo
            if (wifiInfo.ipAddress != 0) {
                return String.format(
                    "%d.%d.%d.%d",
                    wifiInfo.ipAddress and 0xff,
                    wifiInfo.ipAddress shr 8 and 0xff,
                    wifiInfo.ipAddress shr 16 and 0xff,
                    wifiInfo.ipAddress shr 24 and 0xff
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting IP via WifiManager", e)
        }

        return null
    }

    override fun disconnect() = disconnect(publishState = true)

    /**
     * @param publishState false while a pairing flow owns the connection state. Dropping an existing
     * connection before pairing must not announce `Disconnected`, because that would overwrite the
     * `Pairing` the flow just set and leave the screen with no sign anything is happening.
     */
    override fun disconnect(publishState: Boolean) {
        executor.submit {
            try {
                val manager = AdbConnectionManager.getInstance(context)
                val disconnectedDevice = currentDevice
                manager.disconnect()
                abortShell()
                currentDevice = null
                WifiAdbConnection.setCurrentDevice(null)
                if (publishState) {
                    mainScope.launch {
                        val deviceId = disconnectedDevice?.id
                        WifiAdbConnection.updateState(WifiAdbState.Disconnected(deviceId))
                    }
                }
                Log.d(TAG, "Disconnected from ADB")
            } catch (e: Exception) {
                Log.e(TAG, "disconnect() failed", e)
            }
        }
    }

    override fun isConnected(): Boolean {
        return try {
            AdbConnectionManager.getInstance(context).isConnected
        } catch (e: Exception) {
            false
        }
    }

    override fun getCurrentDevice(): WifiAdbDevice? = currentDevice

    override fun forgetDevice(device: WifiAdbDevice) {
        // If currently connected to this device, disconnect first
        val currentDev = currentDevice
        if (currentDev != null && currentDev.id == device.id && isConnected()) {
            Log.d(TAG, "Forget device: Disconnecting from ${device.deviceName} first")
            disconnect()
        }
        ioScope.launch { deviceDao.deleteDevice(device.toEntity()) }
    }

    override suspend fun generatePairingQR(
        sessionId: String,
        pairingCode: String,
        size: Int
    ): Bitmap = withContext(Dispatchers.Default) {
        val content = "WIFI:T:ADB;S:$sessionId;P:$pairingCode;;"

        val qr = QrCode.encodeText(content, Ecc.MEDIUM)

        val qrSize = qr.size
        val scale = max(1, size / qrSize)

        val bitmap = createBitmap(qrSize * scale, qrSize * scale)
        for (y in 0 until qrSize) {
            for (x in 0 until qrSize) {
                val color = if (qr.getModule(x, y)) Color.BLACK else Color.WHITE
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        bitmap[x * scale + dx, y * scale + dy] = color
                    }
                }
            }
        }

        bitmap
    }

    override fun startHeartbeat() {
        if (isHeartbeatRunning) {
            Log.d(TAG, "Heartbeat already running")
            return
        }

        isHeartbeatRunning = true
        Log.d(TAG, "Starting connection heartbeat")

        // Start foreground service to keep connection alive in background
        AdbConnectionService.start(context)

        heartbeatJob = ioScope.launch {
            while (isHeartbeatRunning) {
                try {
                    delay(5000) // Check every 5 seconds

                    if (!isHeartbeatRunning) break

                    val device = currentDevice ?: run {
                        Log.d(TAG, "Heartbeat: No current device, stopping")
                        stopHeartbeat()
                        return@launch
                    }

                    // Simple isConnected check (foreground service keeps process alive)
                    val isStillConnected = try {
                        val manager = AdbConnectionManager.getInstance(context)
                        manager.isConnected
                    } catch (e: Exception) {
                        Log.d(TAG, "Heartbeat check failed: ${e.message}")
                        false
                    }

                    if (!isStillConnected && isHeartbeatRunning) {
                        Log.d(TAG, "Heartbeat detected disconnection for device: ${device.id}")
                        stopHeartbeat()

                        // Update per-device state on main thread
                        mainScope.launch {
                            WifiAdbConnection.setDeviceDisconnected(device.id)
                            WifiAdbConnection.setCurrentDevice(null)
                        }
                        currentDevice = null
                        return@launch
                    }
                } catch (e: CancellationException) {
                    Log.d(TAG, "Heartbeat cancelled")
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Heartbeat error", e)
                }
            }
        }
    }

    override fun stopHeartbeat() {
        if (!isHeartbeatRunning && heartbeatJob == null) return

        Log.d(TAG, "Stopping connection heartbeat")
        isHeartbeatRunning = false
        heartbeatJob?.cancel()
        heartbeatJob = null

        // Stop foreground service
        AdbConnectionService.stop(context)
    }

    // region Listener Interfaces

    interface PairingListener {
        fun onPairingSuccess()
        fun onPairingFailed()
    }

    interface ConnectionListener {
        fun onConnectionSuccess()
        fun onConnectionFailed()
    }

    interface ReconnectListener {
        fun onReconnectSuccess()
        fun onReconnectFailed(requiresPairing: Boolean)
    }

    interface MdnsDiscoveryCallback {
        fun onServiceFound(name: String, ip: String, port: Int)
        fun onServiceLost(name: String)
        fun onPairingSuccess(ip: String, port: Int)
        fun onPairingFailed(ip: String, port: Int)
        fun onError(e: Throwable)
    }

    // region Code Pairing Discovery

    private var codePairingNsdManager: NsdManager? = null
    private var codePairingDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var codePairingSessionToken = 0L

    /**
     * This function is only to discover the ip and port for Pairing with pairing code
     */
    override fun startCodePairingDiscovery(
        onPairingServiceFound: (DiscoveredPairingService) -> Unit,
        onPairingServiceLost: (serviceName: String) -> Unit
    ) {
        if (!LocalNetworkPermission.isGranted(context)) {
            Log.w(TAG, "Skipping code pairing discovery without local network permission")
            return
        }
        discoveryExecutor.submit {
            startCodePairingDiscoveryInternal(onPairingServiceFound, onPairingServiceLost)
        }
    }

    private fun startCodePairingDiscoveryInternal(
        onPairingServiceFound: (DiscoveredPairingService) -> Unit,
        onPairingServiceLost: (serviceName: String) -> Unit
    ) = synchronized(discoveryLock) {
        stopCodePairingDiscoveryInternal()
        val sessionToken = ++codePairingSessionToken
        Log.d(TAG, "Starting Code Pairing discovery (dual: pairing + connect)")

        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        codePairingNsdManager = nsdManager

        startParallelConnectDiscovery()

        val listener = createCodePairingDiscoveryListener(
            nsdManager = nsdManager,
            sessionToken = sessionToken,
            onPairingServiceFound = onPairingServiceFound,
            onPairingServiceLost = onPairingServiceLost
        )
        codePairingDiscoveryListener = listener

        try {
            nsdManager.discoverServices(
                TLS_PAIRING,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error starting code pairing discovery", e)
        }
    }

    private fun createCodePairingDiscoveryListener(
        nsdManager: NsdManager,
        sessionToken: Long,
        onPairingServiceFound: (DiscoveredPairingService) -> Unit,
        onPairingServiceLost: (serviceName: String) -> Unit
    ): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.d(TAG, "Code pairing discovery started: $serviceType")
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(TAG, "Code pairing discovery start failed: $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.d(TAG, "Code pairing discovery stopped: $serviceType")
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(TAG, "Code pairing discovery stop failed: $errorCode")
        }

        override fun onServiceFound(info: NsdServiceInfo) {
            Log.d(TAG, "Code pairing: Found pairing service: ${info.serviceName}")
            resolveCodePairingService(
                nsdManager = nsdManager,
                info = info,
                sessionToken = sessionToken,
                onPairingServiceFound = onPairingServiceFound
            )
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            Log.d(TAG, "Code pairing: Pairing service lost: ${info.serviceName}")
            mainScope.launch {
                val isCurrentSession = synchronized(discoveryLock) {
                    codePairingSessionToken == sessionToken
                }
                if (isCurrentSession) {
                    onPairingServiceLost(info.serviceName)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveCodePairingService(
        nsdManager: NsdManager,
        info: NsdServiceInfo,
        sessionToken: Long,
        onPairingServiceFound: (DiscoveredPairingService) -> Unit
    ) {
        val isActive = synchronized(discoveryLock) { codePairingSessionToken == sessionToken }
        if (!isActive) return
        nsdManager.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "Code pairing: Resolve failed: $errorCode")
                }

                override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                    handleResolvedCodePairingService(
                        resolvedService = resolvedService,
                        sessionToken = sessionToken,
                        onPairingServiceFound = onPairingServiceFound
                    )
                }
            }
        )
    }

    private fun handleResolvedCodePairingService(
        resolvedService: NsdServiceInfo,
        sessionToken: Long,
        onPairingServiceFound: (DiscoveredPairingService) -> Unit
    ) {
        val ip = extractNsdHostIp(resolvedService) ?: return
        val port = resolvedService.port
        val name = resolvedService.serviceName
        val shouldEmit = synchronized(discoveryLock) {
            codePairingSessionToken == sessionToken && !consumedPairingEndpoints.isConsumed(ip, port)
        }
        if (!shouldEmit) {
            Log.d(TAG, "Ignoring stale or consumed pairing service $name at $ip:$port")
            return
        }
        Log.d(TAG, "Code pairing: Resolved service $name at $ip:$port")
        val service = DiscoveredPairingService(
            serviceName = name,
            ip = ip,
            port = port,
            deviceName = name
        )
        mainScope.launch {
            val isStillEmitEligible = synchronized(discoveryLock) {
                codePairingSessionToken == sessionToken &&
                    !consumedPairingEndpoints.isConsumed(ip, port)
            }
            if (isStillEmitEligible) {
                onPairingServiceFound(service)
            }
        }
    }

    override fun stopCodePairingDiscovery() {
        discoveryExecutor.submit { stopCodePairingDiscoveryInternal() }
    }

    private fun stopCodePairingDiscoveryInternal() = synchronized(discoveryLock) {
        codePairingSessionToken += 1
        try {
            codePairingDiscoveryListener?.let { listener ->
                codePairingNsdManager?.stopServiceDiscovery(listener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping code pairing discovery", e)
        }
        codePairingDiscoveryListener = null
        stopParallelConnectDiscovery()
        clearCachedConnectPorts()
        codePairingNsdManager = null
    }

    override fun pairAndConnect(
        ip: String,
        pairingPort: Int,
        pairingCode: String,
        callback: MdnsDiscoveryCallback?
    ) {
        executor.submit {
            synchronized(discoveryLock) {
                isQrPairingAttemptActive = false
                lastPairingAttemptFlow = PAIRING_FLOW_CODE
            }
            Log.d(TAG, "Starting pair and connect for $ip:$pairingPort")

            val currentDev = currentDevice
            if (currentDev != null && currentDev.ip == ip && isConnected()) {
                Log.d(TAG, "Device $ip is already connected")
                mainScope.launch {
                    WifiAdbConnection.setDeviceConnected(
                        currentDev.id,
                        "${currentDev.ip}:${currentDev.port}"
                    )
                    WifiAdbConnection.tryEmitEvent(WifiAdbEvent.AlreadyConnected(currentDev.id))
                }
                return@submit
            }

            pair(
                ip,
                pairingPort,
                pairingCode,
                object : PairingListener {
                    override fun onPairingSuccess() {
                        synchronized(discoveryLock) {
                            consumedPairingEndpoints.markConsumed(ip, pairingPort)
                        }
                        Log.d(
                            TAG,
                            "Pairing succeeded for $ip:$pairingPort, looking up connect port..."
                        )

                        // Look up cached connect port for this IP
                        val connectPort =
                            synchronized(discoveryLock) { cachedConnectPorts[ip] }

                        if (connectPort != null) {
                            Log.d(TAG, "Using cached connect port $connectPort for $ip")

                            mainScope.launch {
                                WifiAdbConnection.updateState(WifiAdbState.Connecting(address = "$ip:$connectPort"))
                            }

                            connect(
                                ip,
                                connectPort,
                                object : ConnectionListener {
                                    override fun onConnectionSuccess() {
                                        val serial = getDeviceSerialNumber()
                                        val deviceName = getDeviceName()
                                        Log.d(
                                            TAG,
                                            "Device info - Serial: $serial, Name: $deviceName"
                                        )

                                        val connectedDevice = WifiAdbDevice(
                                            ip = ip,
                                            port = connectPort,
                                            deviceName = deviceName,
                                            isPaired = true,
                                            lastConnected = System.currentTimeMillis(),
                                            serialNumber = serial
                                        )
                                        ioScope.launch { deviceDao.insertDevice(connectedDevice.toEntity()) }
                                        currentDevice = connectedDevice
                                        WifiAdbConnection.setCurrentDevice(connectedDevice)

                                        mainScope.launch {
                                            WifiAdbConnection.setDeviceConnected(
                                                connectedDevice.id,
                                                "$ip:$connectPort"
                                            )
                                            WifiAdbConnection.tryEmitEvent(
                                                WifiAdbEvent.ConnectSuccess(
                                                    connectedDevice.id,
                                                    "$ip:$connectPort"
                                                )
                                            )
                                        }
                                        Log.d(TAG, "Connection successful to $ip:$connectPort")
                                        clearCachedConnectPorts()
                                        callback?.onPairingSuccess(ip, connectPort)
                                    }

                                    override fun onConnectionFailed() {
                                        Log.e(TAG, "Connection failed to $ip:$connectPort")
                                        clearCachedConnectPorts()
                                        mainScope.launch {
                                            WifiAdbConnection.updateState(WifiAdbState.Disconnected())
                                            WifiAdbConnection.tryEmitEvent(
                                                WifiAdbEvent.PairConnectFailed("Connection failed")
                                            )
                                        }
                                        callback?.onPairingFailed(ip, connectPort)
                                    }
                                }
                            )
                        } else {
                            // No cached port -  fallback to discovery
                            Log.w(
                                TAG,
                                "No cached connect port for $ip, using discovery fallback..."
                            )
                            discoverConnectService(callback, ip)
                        }
                    }

                    override fun onPairingFailed() {
                        Log.e(TAG, "Pairing failed for $ip:$pairingPort")
                        clearCachedConnectPorts()
                        mainScope.launch {
                            WifiAdbConnection.updateState(WifiAdbState.Idle)
                            WifiAdbConnection.tryEmitEvent(
                                WifiAdbEvent.PairingFailed("Pairing failed")
                            )
                        }
                        callback?.onPairingFailed(ip, pairingPort)
                    }
                }
            )
        }
    }
}

private const val TIRAMISU_EXT_MIN = 7

@Suppress("DEPRECATION")
private fun extractNsdHostIp(info: NsdServiceInfo): String? {
    return if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= TIRAMISU_EXT_MIN
    ) {
        AdbMdnsResolver.extractBestHostAddress(info.hostAddresses)
    } else {
        info.host?.hostAddress?.substringBefore('%')
    }
}
