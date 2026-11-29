package `in`.hridayan.ashell.shell.wifi_adb_shell.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbState
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.AdbConnectionManager
import `in`.hridayan.ashell.shell.common.data.adb.AdbMdnsResolver
import `in`.hridayan.ashell.shell.common.data.adb.SelfPairingDiscoveryHandler
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.repository.WifiAdbRepositoryImpl
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.repository.WifiAdbRepository
import `in`.hridayan.ashell.shell.wifi_adb_shell.notification.SelfPairingNotificationHelper
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Foreground service for pairing with the device the app is running on (self/own device).
 *
 * Uses Android's native NsdManager (via AdbMdnsDiscovery) for reliable mDNS discovery.
 *
 * Flow:
 * 1. User clicks Developer Options → Service starts and shows "Searching..." notification
 * 2. NsdManager discovers pairing service (filtered by matching network interfaces)
 * 3. Shows "Enter code" notification with input field
 * 4. User enters pairing code
 * 5. Pairs using existing WifiAdbRepository logic
 * 6. NsdManager discovers connect service
 * 7. Connects and saves device with isOwnDevice=true
 */
@RequiresApi(Build.VERSION_CODES.R)
class SelfPairingService : Service() {

    companion object {
        private const val TAG = "SelfPairingService"

        fun start(context: Context) {
            val intent = Intent(context, SelfPairingService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SelfPairingService::class.java))
        }
    }

    // Hilt EntryPoint for service injection
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SelfPairingServiceEntryPoint {
        fun wifiAdbRepository(): WifiAdbRepository
    }

    // Dependencies
    private lateinit var notificationHelper: SelfPairingNotificationHelper
    private lateinit var repository: WifiAdbRepository
    private val mainScope = CoroutineScope(Dispatchers.Main)

    private lateinit var discoveryHandler: SelfPairingDiscoveryHandler
    private var executor: ScheduledExecutorService? = null

    @Volatile
    private var isProcessing = false

    @Volatile
    private var isPairingDone = false

    @Volatile
    private var isConnected = false

    override fun onCreate() {
        super.onCreate()
        notificationHelper = SelfPairingNotificationHelper(this)

        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            SelfPairingServiceEntryPoint::class.java
        )
        repository = entryPoint.wifiAdbRepository()
        executor = AdbMdnsResolver.createDiscardOnShutdownScheduledExecutor(2)
        discoveryHandler = SelfPairingDiscoveryHandler(
            context = this,
            executorProvider = { executor },
            isProcessing = { isProcessing },
            isPairingDone = { isPairingDone },
            isConnected = { isConnected },
            onPairingFound = {
                notificationHelper.showEnterCodeNotification(SelfPairingService::class.java)
            },
            onPairingCleared = {
                notificationHelper.showSearchingNotification(SelfPairingService::class.java)
            },
            onConnectReady = { ip, port -> connectAndSave(ip, port) },
            onTerminalFailure = { messageRes ->
                notificationHelper.showFailureNotification(getString(messageRes))
                stopSelfDelayed()
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SelfPairingNotificationHelper.ACTION_SUBMIT_PAIRING_CODE -> handlePairingCodeSubmission(intent)

            SelfPairingNotificationHelper.ACTION_CANCEL -> {
                cleanup()
                stopSelf()
            }

            else -> {
                resetState()
                val notification = notificationHelper.showSearchingNotification(SelfPairingService::class.java)
                ServiceCompat.startForeground(
                    this,
                    SelfPairingNotificationHelper.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
                if (LocalNetworkPermission.isGranted(this)) {
                    discoveryHandler.start()
                } else {
                    Log.w(TAG, "Local network permission not granted; stopping self pairing service")
                    notificationHelper.showFailureNotification(getString(R.string.local_network_access_denied))
                    stopSelfDelayed()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        cleanup()
    }

    private fun resetState() {
        Log.d(TAG, "Resetting state for fresh pairing attempt")
        discoveryHandler.reset()

        try {
            val manager = AdbConnectionManager.getInstance(this)
            if (manager.isConnected) {
                Log.d(TAG, "Disconnecting existing connection before pairing")
                manager.disconnect()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting", e)
        }

        isProcessing = false
        isPairingDone = false
        isConnected = false
    }

    private fun cleanup() {
        Log.d(TAG, "Cleaning up service")
        discoveryHandler.stop()
        executor?.shutdown()
        executor = null
    }

    private fun handlePairingCodeSubmission(intent: Intent) {
        val remoteInput = RemoteInput.getResultsFromIntent(intent)
        val code = remoteInput?.getCharSequence(SelfPairingNotificationHelper.KEY_PAIRING_CODE)
            ?.toString()?.trim()

        if (!code.isNullOrBlank()) {
            // Validate that code contains only digits (6 digit pairing code)
            if (code.all { it.isDigit() } && code.length == 6) {
                onPairingCodeReceived(code)
            } else {
                // Invalid format - show error and keep listening
                Log.d(TAG, "Invalid pairing code format: $code")
                notificationHelper.showFailureNotification(getString(R.string.self_pair_wrong_code))
                executor?.schedule({
                    notificationHelper.showEnterCodeNotification(SelfPairingService::class.java)
                }, 2, TimeUnit.SECONDS)
            }
        }
    }

    private fun onPairingCodeReceived(code: String) {
        if (isProcessing) {
            Log.d(TAG, "Already processing, ignoring duplicate code submission")
            return
        }
        isProcessing = true

        Log.d(TAG, "Pairing code received: $code")

        val ip = discoveryHandler.discoveredPairingIp
        val port = discoveryHandler.discoveredPairingPort

        if (ip == null || port == null) {
            Log.e(TAG, "Cannot pair - IP or port is null")
            notificationHelper.showFailureNotification(getString(R.string.self_pair_pairing_not_found))
            stopSelfDelayed()
            return
        }

        notificationHelper.showPairingInProgressNotification()

        mainScope.launch {
            WifiAdbConnection.updateState(WifiAdbState.Pairing())
        }

        // Use repository for pairing
        repository.pair(
            ip,
            port,
            code,
            object : WifiAdbRepositoryImpl.PairingListener {
                override fun onPairingSuccess() {
                    Log.d(TAG, "Pairing succeeded!")
                    isPairingDone = true
                    mainScope.launch {
                        WifiAdbConnection.tryEmitEvent(WifiAdbEvent.PairingSuccess(ip))
                    }

                    val connectPort = discoveryHandler.discoveredConnectPort
                    if (connectPort != null) {
                        Log.d(TAG, "Using previously discovered connect port: $connectPort")
                        connectAndSave(ip, connectPort)
                    } else {
                        Log.d(TAG, "Waiting for connect service discovery...")
                        executor?.schedule({
                            if (!isConnected) {
                                val port = discoveryHandler.discoveredConnectPort
                                if (port != null) {
                                    Log.d(TAG, "Connect port discovered during wait: $port")
                                    connectAndSave(ip, port)
                                } else {
                                    Log.d(
                                        TAG,
                                        "Connect service not found via mDNS, trying direct connect..."
                                    )
                                    tryDirectConnect(ip)
                                }
                            }
                        }, 3, TimeUnit.SECONDS)
                    }
                }

                override fun onPairingFailed() {
                    Log.e(TAG, "Pairing failed - wrong code")
                    isProcessing = false
                    mainScope.launch {
                        WifiAdbConnection.updateState(WifiAdbState.Idle)
                        WifiAdbConnection.tryEmitEvent(WifiAdbEvent.PairingFailed("Pairing failed"))
                    }
                    // Show error and let user try again
                    notificationHelper.showFailureNotification(getString(R.string.self_pair_wrong_code))
                    executor?.schedule({
                        notificationHelper.showEnterCodeNotification(SelfPairingService::class.java)
                    }, 2, TimeUnit.SECONDS)
                }
            }
        )
    }

    private fun connectAndSave(ip: String, port: Int) {
        if (isConnected) return

        executor?.submit {
            try {
                val adbManager = AdbConnectionManager.getInstance(this)

                if (adbManager.connect(ip, port)) {
                    Log.d(TAG, "Connected to self device at $ip:$port")
                    isConnected = true
                    saveOwnDeviceAndFinish(ip, port)
                } else {
                    Log.e(TAG, "Connection failed, trying fallback ports")
                    tryDirectConnect(ip)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Connection error", e)
                tryDirectConnect(ip)
            }
        }
    }

    private fun tryDirectConnect(ip: String) {
        if (isConnected) return

        val ports = listOf(5555, 37373, 42069, 5037)

        for (port in ports) {
            Log.d(TAG, "Trying direct connect to $ip:$port")
            try {
                val adbManager = AdbConnectionManager.getInstance(this)

                if (adbManager.connect(ip, port)) {
                    Log.d(TAG, "Direct connect succeeded on port $port")
                    isConnected = true
                    saveOwnDeviceAndFinish(ip, port)
                    return
                }
            } catch (e: Exception) {
                Log.d(TAG, "Port $port failed: ${e.message}")
            }
        }

        Log.e(TAG, "All direct connect attempts failed")
        notificationHelper.showFailureNotification(getString(R.string.self_pair_connection_failed))
        stopSelfDelayed()
    }

    @SuppressLint("DefaultLocale")
    private fun saveOwnDeviceAndFinish(ip: String, port: Int) {
        try {
            val adbManager = AdbConnectionManager.getInstance(this)

            // Get device serial number
            val serial = getDeviceProperty(adbManager, "ro.serialno")

            // Get device model name
            val deviceName =
                getDeviceProperty(adbManager, "ro.product.model") ?: getString(R.string.this_device)

            val ownDevice = WifiAdbDevice(
                ip = ip,
                port = port,
                deviceName = deviceName,
                isPaired = true,
                lastConnected = System.currentTimeMillis(),
                serialNumber = serial,
                isOwnDevice = true
            )

            CoroutineScope(Dispatchers.IO).launch {
                repository.saveDevice(ownDevice)
            }
            Log.d(TAG, "Saved self device: ${ownDevice.id}")

            mainScope.launch {
                // Set current device in WifiAdbConnection for cross-component state sharing
                WifiAdbConnection.setCurrentDevice(ownDevice)
                // Set Connected state and emit ConnectSuccess event
                WifiAdbConnection.setDeviceConnected(ownDevice.id, "$ip:$port")
                WifiAdbConnection.tryEmitEvent(
                    WifiAdbEvent.ConnectSuccess(
                        ownDevice.id,
                        "$ip:$port"
                    )
                )
            }

            /* ------WIll do it later-----

              // Grant WRITE_SECURE_SETTINGS permission for future wireless debugging control
               // This allows the app to enable wireless debugging programmatically on reconnects
               try {
                   val granted = WirelessDebuggingUtils.grantWriteSecureSettingsViaAdb(this, adbManager)
                   Log.d(TAG, "WRITE_SECURE_SETTINGS permission grant: $granted")
               } catch (e: Exception) {
                   Log.w(TAG, "Failed to grant WRITE_SECURE_SETTINGS, will use fallback for reconnects", e)
               }*/

            notificationHelper.showSuccessNotification()
            stopSelfDelayed()
        } catch (e: Exception) {
            Log.e(TAG, "Error saving self device", e)
            notificationHelper.showFailureNotification(getString(R.string.self_pair_error_saving))
            stopSelfDelayed()
        }
    }

    private fun getDeviceProperty(
        adbManager: AbsAdbConnectionManager,
        property: String
    ): String? {
        return try {
            val stream = adbManager.openStream("shell:getprop $property")
            val reader = BufferedReader(InputStreamReader(stream.openInputStream()))
            val result = reader.readLine()?.trim()
            reader.close()
            stream.close()
            if (result.isNullOrBlank()) null else result
        } catch (e: Exception) {
            Log.e(TAG, "Error getting property $property", e)
            null
        }
    }

    private fun stopSelfDelayed() {
        executor?.schedule({
            stopSelf()
        }, 2, TimeUnit.SECONDS)
    }
}
