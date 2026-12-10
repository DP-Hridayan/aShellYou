package `in`.hridayan.ashell.internetadb.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.notification.NotificationChannelManager
import `in`.hridayan.ashell.core.common.service.ForegroundServiceGate
import `in`.hridayan.ashell.core.common.service.ServiceStopAction
import `in`.hridayan.ashell.core.resources.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val HOST_NOTIFICATION_ID = 4401
private const val CLIENT_NOTIFICATION_ID = 4402
private const val ACTION_STOP_HOST = "in.hridayan.ashell.internetadb.ACTION_STOP_HOST"
private const val ACTION_STOP_CLIENT = "in.hridayan.ashell.internetadb.ACTION_STOP_CLIENT"

/** Foreground service preserving host tunnel & loopback bridge sockets while hosting over 4G/5G/Wi-Fi. */
@AndroidEntryPoint
class InternetAdbHostService : Service() {

    @Inject
    lateinit var repository: InternetAdbRepository

    @Inject
    lateinit var appLogger: AppLogger

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null
    private val powerLocks by lazy { SessionPowerLocks(this, "host") }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_HOST) {
            scope.launch {
                repository.stopHostSession()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        powerLocks.acquire()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            HOST_NOTIFICATION_ID,
            buildNotification(repository.state.value),
            fgsType
        )
        if (gate.onForegroundStarted()) {
            appLogger.d(TAG, "Host service stop requested before foreground start")
            stopSelf()
            return START_NOT_STICKY
        }
        observeHostState()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        gate.onDestroyed()
        powerLocks.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun observeHostState() {
        if (observeJob?.isActive == true) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        observeJob = scope.launch {
            repository.state
                .distinctUntilChangedBy(::hostNotificationSignature)
                .collect { state ->
                    when (state) {
                        is InternetAdbState.HostingWaiting,
                        is InternetAdbState.HostConnected -> nm.notify(HOST_NOTIFICATION_ID, buildNotification(state))

                        else -> stopSelf()
                    }
                }
        }
    }

    private fun hostNotificationText(state: InternetAdbState): String = when (state) {
        is InternetAdbState.HostingWaiting -> {
            val controller = state.pairedControllerName?.takeIf { it.isNotBlank() }
            if (controller != null && state.pinCode.isBlank()) {
                getString(R.string.internet_adb_service_host_waiting_reconnect, state.sessionId, controller)
            } else {
                getString(R.string.internet_adb_service_host_waiting, state.sessionId)
            }
        }

        is InternetAdbState.HostConnected ->
            getString(
                R.string.internet_adb_service_host_connected,
                state.controllerName,
                modeLabel(this, state.transportMode)
            )

        else -> getString(R.string.internet_adb_service_host_title)
    }

    private fun buildNotification(state: InternetAdbState): Notification {
        val text = hostNotificationText(state)
        val stopIntent = PendingIntent.getService(
            this,
            HOST_NOTIFICATION_ID,
            Intent(this, InternetAdbHostService::class.java).setAction(ACTION_STOP_HOST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NotificationChannelManager.CHANNEL_INTERNET_ADB)
            .setSmallIcon(R.drawable.ic_shield_lock)
            .setContentTitle(getString(R.string.internet_adb_service_host_title))
            .setContentText(text)
            .setContentIntent(launchAppPendingIntent(this, HOST_NOTIFICATION_ID))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_shield_lock, getString(R.string.stop), stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "InternetAdbHostService"
        private val gate = ForegroundServiceGate()

        fun start(context: Context) {
            if (!gate.onStartRequested()) return
            context.startForegroundService(Intent(context, InternetAdbHostService::class.java))
        }

        fun stop(context: Context) {
            when (gate.onStopRequested()) {
                ServiceStopAction.StopService ->
                    context.stopService(Intent(context, InternetAdbHostService::class.java))

                ServiceStopAction.AwaitStart -> Unit
                ServiceStopAction.Ignore -> Unit
            }
        }
    }
}

/** Foreground service keeping client loopback proxy & P2P/relay tunnel alive across screens. */
@AndroidEntryPoint
class InternetAdbClientService : Service() {

    @Inject
    lateinit var repository: InternetAdbRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null
    private val powerLocks by lazy { SessionPowerLocks(this, "client") }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_CLIENT) {
            scope.launch {
                repository.disconnectClient()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        powerLocks.acquire()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            CLIENT_NOTIFICATION_ID,
            buildNotification(repository.state.value),
            fgsType
        )
        if (gate.onForegroundStarted()) {
            stopSelf()
            return START_NOT_STICKY
        }
        observeClientState()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        gate.onDestroyed()
        powerLocks.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun observeClientState() {
        if (observeJob?.isActive == true) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        observeJob = scope.launch {
            repository.state
                .distinctUntilChangedBy(::clientNotificationSignature)
                .collect { state ->
                    when (state) {
                        is InternetAdbState.Connecting,
                        is InternetAdbState.Connected,
                        is InternetAdbState.Reconnecting -> nm.notify(CLIENT_NOTIFICATION_ID, buildNotification(state))

                        else -> stopSelf()
                    }
                }
        }
    }

    private fun buildNotification(state: InternetAdbState): Notification {
        val text = when (state) {
            is InternetAdbState.Connected -> getString(
                R.string.internet_adb_service_client_connected,
                state.device.deviceName,
                modeLabel(this, state.transportMode)
            )

            is InternetAdbState.Reconnecting -> state.device.deviceName
            is InternetAdbState.Connecting -> state.stepDescription
            else -> getString(R.string.internet_adb_service_client_title)
        }
        val stopIntent = PendingIntent.getService(
            this,
            CLIENT_NOTIFICATION_ID,
            Intent(this, InternetAdbClientService::class.java).setAction(ACTION_STOP_CLIENT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NotificationChannelManager.CHANNEL_INTERNET_ADB)
            .setSmallIcon(R.drawable.ic_shield_lock)
            .setContentTitle(getString(R.string.internet_adb_service_client_title))
            .setContentText(text)
            .setContentIntent(launchAppPendingIntent(this, CLIENT_NOTIFICATION_ID))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_shield_lock, getString(R.string.disconnect), stopIntent)
            .build()
    }

    companion object {
        private val gate = ForegroundServiceGate()

        fun start(context: Context) {
            if (!gate.onStartRequested()) return
            context.startForegroundService(Intent(context, InternetAdbClientService::class.java))
        }

        fun stop(context: Context) {
            when (gate.onStopRequested()) {
                ServiceStopAction.StopService ->
                    context.stopService(Intent(context, InternetAdbClientService::class.java))

                ServiceStopAction.AwaitStart -> Unit
                ServiceStopAction.Ignore -> Unit
            }
        }
    }
}

private fun launchAppPendingIntent(context: Context, requestCode: Int): PendingIntent? {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    launchIntent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    return PendingIntent.getActivity(
        context,
        requestCode,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

private fun hostNotificationSignature(state: InternetAdbState): Any = when (state) {
    is InternetAdbState.HostingWaiting ->
        "waiting:${state.sessionId}:${state.pairedControllerName.orEmpty()}:${state.pinCode.isBlank()}"
    is InternetAdbState.HostConnected ->
        "host:${state.sessionId}:${state.controllerPeerId}:${state.transportMode}"

    else -> state
}

private fun clientNotificationSignature(state: InternetAdbState): Any = when (state) {
    is InternetAdbState.Connected -> "connected:${state.device.peerId}:${state.transportMode}"
    else -> state
}

private fun modeLabel(context: Context, mode: InternetAdbTransportMode): String = when (mode) {
    InternetAdbTransportMode.DIRECT_P2P_KCP -> context.getString(R.string.internet_adb_status_p2p)
    InternetAdbTransportMode.UDP_RELAY -> context.getString(R.string.internet_adb_status_udp_relay)
    InternetAdbTransportMode.WEBSOCKET_RELAY,
    InternetAdbTransportMode.AUTO_HYBRID -> context.getString(R.string.internet_adb_status_relay)
}
