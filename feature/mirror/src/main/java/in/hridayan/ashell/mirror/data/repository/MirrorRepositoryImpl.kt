package `in`.hridayan.ashell.mirror.data.repository

import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.scopes.ViewModelScoped
import `in`.hridayan.ashell.core.common.data.provider.DispatcherProvider
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannelNames
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.mirror.data.audio.AudioOutputFactory
import `in`.hridayan.ashell.mirror.data.connection.ScrcpySocketConnector
import `in`.hridayan.ashell.mirror.data.connection.ScrcpySockets
import `in`.hridayan.ashell.mirror.data.server.ScrcpyServerDeployer
import `in`.hridayan.ashell.mirror.data.server.ServerProcess
import `in`.hridayan.ashell.mirror.data.server.awaitReconnect
import `in`.hridayan.ashell.mirror.data.server.runQuietly
import `in`.hridayan.ashell.mirror.data.session.LowLatencyWifiLock
import `in`.hridayan.ashell.mirror.data.session.MirrorStreamer
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.EndReason
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.MirrorState
import `in`.hridayan.ashell.mirror.domain.model.StartStep
import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import `in`.hridayan.ashell.mirror.domain.model.VideoOutput
import `in`.hridayan.ashell.mirror.domain.protocol.ScidGenerator
import `in`.hridayan.ashell.mirror.domain.protocol.ServerCommandBuilder
import `in`.hridayan.ashell.mirror.domain.protocol.TargetProbeParser
import `in`.hridayan.ashell.mirror.domain.quality.TargetDevice
import `in`.hridayan.ashell.mirror.domain.repository.MirrorRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Named

private const val SHELL_SERVICE = "shell:"
private const val MAX_RECONNECT_ATTEMPTS = 3
private const val RECONNECT_POLLS = 10
private const val RECONNECT_POLL_INTERVAL_MS = 500L
private const val SERVER_EXIT_GRACE_MS = 500L
private const val STOP_TIMEOUT_MS = 5_000L
private const val DEPLOY_TIMEOUT_MS = 20_000L
private const val TAG = "MirrorSession"
private const val ERROR_LOG_LINES = 4
private const val SWEEP_KILL_MARKER = "killed"

private enum class SessionOutcome { FINISHED, TRANSPORT_LOST }

/** A server that was started, or the outcome that prevented it. */
private sealed interface ServerLaunch {
    data class Started(
        val server: ServerProcess,
        val scid: Int,
        val includeAudio: Boolean,
        val initialBitRate: Int
    ) : ServerLaunch
    data class Stopped(val outcome: SessionOutcome) : ServerLaunch
}

/**
 * Runs scrcpy sessions over an [ExternalDeviceChannel] and turns everything that happens into
 * [MirrorState]: deploy the server, launch it, connect to its sockets, stream, then decide why the
 * session ended.
 *
 * One instance belongs to one mirror screen, so state never leaks between screens. A session that
 * loses its transport waits for it to come back a few times before reporting the device gone.
 */
@ViewModelScoped
class MirrorRepositoryImpl @Inject constructor(
    @param:Named(ExternalDeviceChannelNames.OTG) private val otgChannel: ExternalDeviceChannel,
    @param:Named(ExternalDeviceChannelNames.WIFI_ADB) private val wifiAdbChannel: ExternalDeviceChannel,
    @param:Named(ExternalDeviceChannelNames.INTERNET_ADB) private val internetAdbChannel: ExternalDeviceChannel,
    private val deployer: ScrcpyServerDeployer,
    private val commandBuilder: ServerCommandBuilder,
    private val connector: ScrcpySocketConnector,
    private val scidGenerator: ScidGenerator,
    private val wifiLock: LowLatencyWifiLock,
    audioOutputFactory: AudioOutputFactory,
    appLogger: AppLogger,
    dispatchers: DispatcherProvider
) : MirrorRepository {

    private val ioDispatcher = dispatchers.io
    private val streamer = MirrorStreamer(ioDispatcher, audioOutputFactory, appLogger)

    private val _state = MutableStateFlow<MirrorState>(MirrorState.Idle)
    override val state: StateFlow<MirrorState> = _state.asStateFlow()

    private val _audioStatus = MutableStateFlow<AudioStatus>(AudioStatus.Off)
    override val audioStatus: StateFlow<AudioStatus> = _audioStatus.asStateFlow()

    private val _stats = MutableStateFlow<StreamStats?>(null)
    override val stats: StateFlow<StreamStats?> = _stats.asStateFlow()

    override fun send(message: ControlMessage) = streamer.send(message)

    override fun setVideoOutput(output: VideoOutput?) = streamer.setVideoOutput(output)

    override suspend fun run(transport: ExternalDeviceTransport, options: suspend (TargetDevice) -> MirrorOptions) {
        try {
            when (transport) {
                ExternalDeviceTransport.OTG -> runWithReconnects(transport, otgChannel, options)
                ExternalDeviceTransport.WIFI_ADB -> wifiLock.holdWhile {
                    runWithReconnects(transport, wifiAdbChannel, options)
                }
                ExternalDeviceTransport.INTERNET_ADB -> wifiLock.holdWhile {
                    runWithReconnects(transport, internetAdbChannel, options)
                }
            }
        } catch (e: CancellationException) {
            endOnCancellation(e)
        }
    }

    /**
     * A timeout deep inside a call is also a [CancellationException], but only a cancelled caller
     * means the user left. Any other cancellation is reported as a failure instead of leaving the
     * screen on its start-up spinner with nothing running.
     */
    private suspend fun endOnCancellation(e: CancellationException) {
        if (currentCoroutineContext().isActive) {
            _audioStatus.value = AudioStatus.Off
            _state.value = MirrorState.Failed(MirrorError.DeviceNotResponding)
            return
        }
        _audioStatus.value = AudioStatus.Off
        _state.value = MirrorState.Idle
        throw e
    }

    private suspend fun runWithReconnects(
        transport: ExternalDeviceTransport,
        channel: ExternalDeviceChannel,
        options: suspend (TargetDevice) -> MirrorOptions
    ) {
        var reconnects = 0
        while (runSessionWatchingDisconnect(transport, channel) { runSession(transport, channel, options) } ==
            SessionOutcome.TRANSPORT_LOST
        ) {
            _audioStatus.value = AudioStatus.Off
            if (!awaitChannelReconnect(transport, channel, reconnects++, _state)) return
        }
    }

    private suspend fun runSession(
        transport: ExternalDeviceTransport,
        channel: ExternalDeviceChannel,
        options: suspend (TargetDevice) -> MirrorOptions
    ): SessionOutcome =
        when (val launch = launchServer(channel, options)) {
            is ServerLaunch.Stopped -> launch.outcome
            is ServerLaunch.Started -> try {
                superviseServer(transport, channel, launch)
            } finally {
                stopLaunchedServer(channel, launch, ioDispatcher)
            }
        }

    private suspend fun launchServer(
        channel: ExternalDeviceChannel,
        options: suspend (TargetDevice) -> MirrorOptions
    ): ServerLaunch {
        if (!channel.isConnected) return ServerLaunch.Stopped(fail(channel, MirrorError.NotConnected))

        _state.value = MirrorState.Starting(StartStep.PREPARING)
        val deployStartedAt = SystemClock.elapsedRealtime()
        val deployed = withTimeoutOrNull(DEPLOY_TIMEOUT_MS) {
            deployer.deploy(channel).onFailure { Log.w(TAG, "Deploying the server failed", it) }.getOrNull()
        } ?: return ServerLaunch.Stopped(fail(channel, MirrorError.DeployFailed))
        Log.i(TAG, "Deploy took ${SystemClock.elapsedRealtime() - deployStartedAt} ms, skipped=${deployed.skipped}")

        _state.value = MirrorState.Starting(StartStep.STARTING_SERVER, deployed.skipped)
        val prepared = mutableListOf<String>()
        channel.runQuietly(ServerCommandBuilder.prepareCommand(), STOP_TIMEOUT_MS) { line ->
            prepared += line
            if (line.startsWith(SWEEP_KILL_MARKER)) Log.i(TAG, "Leftover server sweep: $line")
        }
        val target = TargetProbeParser.parse(prepared)
        Log.i(TAG, "Target: $target")
        return startServer(channel, options(target), deployed.skipped)
    }

    private suspend fun startServer(
        channel: ExternalDeviceChannel,
        options: MirrorOptions,
        serverAlreadyDeployed: Boolean
    ): ServerLaunch {
        val scid = scidGenerator.next()
        val command = commandBuilder.build(scid, options).getOrNull()
            ?: return ServerLaunch.Stopped(fail(channel, MirrorError.StreamError))
        val server = channel.openStream(SHELL_SERVICE + command).getOrNull()
            ?: return ServerLaunch.Stopped(fail(channel, MirrorError.ServerExited(emptyList())))

        _state.value = MirrorState.Starting(StartStep.CONNECTING, serverAlreadyDeployed)
        _audioStatus.value = if (options.audioEnabled) AudioStatus.Starting else AudioStatus.Off
        return ServerLaunch.Started(
            server = ServerProcess(server),
            scid = scid,
            includeAudio = options.audioEnabled,
            initialBitRate = options.videoBitRate
        )
    }

    /** Reads the server's log for the whole session while connecting to it and streaming. */
    private suspend fun superviseServer(
        transport: ExternalDeviceTransport,
        channel: ExternalDeviceChannel,
        launch: ServerLaunch.Started
    ): SessionOutcome = coroutineScope {
        val signals = createSessionSignals(streamer, _audioStatus) {
            updateStreaming { it.copy(isControlAvailable = false) }
        }
        val serverExited = CompletableDeferred<Unit>()
        val logReader = launch(ioDispatcher) {
            launch.server.pumpLogs(signals::onSignal)
            serverExited.complete(Unit)
        }
        try {
            val sockets = connectMirrorSockets(connector, channel, launch, serverExited, ioDispatcher)
            if (sockets == null) {
                endFromServer(channel, launch.server, signals, connecting = true)
            } else {
                streamThenEnd(transport, channel, sockets, launch, signals, serverExited)
            }
        } finally {
            logReader.cancel()
        }
    }

    private suspend fun streamThenEnd(
        transport: ExternalDeviceTransport,
        channel: ExternalDeviceChannel,
        sockets: ScrcpySockets,
        launch: ServerLaunch.Started,
        signals: SessionSignalTracker,
        serverExited: CompletableDeferred<Unit>
    ): SessionOutcome {
        val error = try {
            streamer.stream(
                transport = transport,
                sockets = sockets,
                onDeviceName = { name ->
                    _state.value = MirrorState.Streaming(name, videoSize = null, isControlAvailable = true)
                },
                onSession = { size -> updateStreaming { it.copy(videoSize = size) } },
                onAudioStatus = { status -> _audioStatus.value = signals.resolveAudioStatus(status) },
                onStats = { _stats.value = it },
                initialBitRate = launch.initialBitRate
            )
        } finally {
            _stats.value = null
            withContext(NonCancellable + ioDispatcher) { sockets.close() }
        }

        if (error != null) return fail(channel, error)
        if (channel.isConnected) withTimeoutOrNull(SERVER_EXIT_GRACE_MS) { serverExited.await() }
        return endFromServer(channel, launch.server, signals, connecting = false)
    }

    private fun endFromServer(
        channel: ExternalDeviceChannel,
        server: ServerProcess,
        signals: SessionSignalTracker,
        connecting: Boolean
    ): SessionOutcome {
        if (!channel.isConnected) return SessionOutcome.TRANSPORT_LOST

        val error = signals.resolveEndError(server.diagnosticLines(ERROR_LOG_LINES), connecting)
        _audioStatus.value = AudioStatus.Off
        _state.value = error?.let { MirrorState.Failed(it) } ?: MirrorState.Ended(EndReason.SERVER_STOPPED)
        return SessionOutcome.FINISHED
    }

    private fun fail(channel: ExternalDeviceChannel, error: MirrorError): SessionOutcome {
        if (!channel.isConnected && error != MirrorError.NotConnected) return SessionOutcome.TRANSPORT_LOST
        _audioStatus.value = AudioStatus.Off
        _state.value = MirrorState.Failed(error)
        return SessionOutcome.FINISHED
    }

    private fun updateStreaming(transform: (MirrorState.Streaming) -> MirrorState.Streaming) {
        _state.update { current -> if (current is MirrorState.Streaming) transform(current) else current }
    }
}

private fun createSessionSignals(
    streamer: MirrorStreamer,
    audioStatus: MutableStateFlow<AudioStatus>,
    onControlDisabled: () -> Unit
): SessionSignalTracker = SessionSignalTracker(
    onInjectionDenied = {
        streamer.disableInput()
        onControlDisabled()
    },
    onAudioReasonRefined = { reason ->
        audioStatus.update { current ->
            if (current is AudioStatus.Unavailable) AudioStatus.Unavailable(reason) else current
        }
    }
)

private suspend fun connectMirrorSockets(
    connector: ScrcpySocketConnector,
    channel: ExternalDeviceChannel,
    launch: ServerLaunch.Started,
    serverExited: CompletableDeferred<Unit>,
    ioDispatcher: CoroutineDispatcher
): ScrcpySockets? = withContext(ioDispatcher) {
    connector.connectUnless(serverExited, channel, launch.scid, launch.includeAudio)
}

private suspend fun stopLaunchedServer(
    channel: ExternalDeviceChannel,
    launch: ServerLaunch.Started,
    ioDispatcher: CoroutineDispatcher
) {
    val stoppingAt = SystemClock.elapsedRealtime()
    withContext(NonCancellable + ioDispatcher) {
        launch.server.stop()
        if (channel.isConnected) {
            launch.server.pid?.let { pid ->
                channel.runQuietly(ServerCommandBuilder.stopCommand(pid), STOP_TIMEOUT_MS, ioDispatcher)
            }
        }
    }
    Log.i(TAG, "Teardown took ${SystemClock.elapsedRealtime() - stoppingAt} ms, pid=${launch.server.pid}")
}

private suspend fun awaitChannelReconnect(
    transport: ExternalDeviceTransport,
    channel: ExternalDeviceChannel,
    attempt: Int,
    state: MutableStateFlow<MirrorState>
): Boolean {
    if (transport == ExternalDeviceTransport.INTERNET_ADB && !channel.isConnected) {
        state.value = MirrorState.Ended(EndReason.DEVICE_DISCONNECTED)
        return false
    }
    state.value = MirrorState.Reconnecting
    val gaveUp = attempt >= MAX_RECONNECT_ATTEMPTS
    if (gaveUp || !channel.awaitReconnect(RECONNECT_POLLS, RECONNECT_POLL_INTERVAL_MS)) {
        state.value = MirrorState.Ended(EndReason.DEVICE_DISCONNECTED)
        return false
    }
    return true
}

private suspend fun runSessionWatchingDisconnect(
    transport: ExternalDeviceTransport,
    channel: ExternalDeviceChannel,
    runSession: suspend () -> SessionOutcome
): SessionOutcome {
    if (transport != ExternalDeviceTransport.INTERNET_ADB || !channel.isConnected) return runSession()
    return coroutineScope {
        val sessionJob = async { runSession() }
        val disconnectJob = async {
            channel.connectionState.first { it is ExternalDeviceState.Disconnected }
            SessionOutcome.TRANSPORT_LOST
        }
        val outcome = select {
            sessionJob.onAwait { it }
            disconnectJob.onAwait { it }
        }
        sessionJob.cancel()
        disconnectJob.cancel()
        outcome
    }
}
