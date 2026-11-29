package `in`.hridayan.ashell.shell.common.presentation.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.CloudNetworkException
import `in`.hridayan.ashell.core.common.domain.model.CommandEntity
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.SortType
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.repository.CommandRepository
import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.domain.repository.TcpIpAdbRepository
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.tools.FindAppPackageTool
import `in`.hridayan.ashell.core.common.domain.usecase.ai.ActiveProviderKeyStatus
import `in`.hridayan.ashell.core.common.domain.usecase.ai.AnalyzeCommandUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.QueryCommandUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.RequireActiveProviderKeyUseCase
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.presentation.model.AiAnalysisUiState
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.TcpIpUtils
import `in`.hridayan.ashell.shell.common.data.permission.PermissionProvider
import `in`.hridayan.ashell.shell.common.domain.model.PackageInfo
import `in`.hridayan.ashell.shell.common.domain.model.ShellMode
import `in`.hridayan.ashell.shell.common.domain.model.Suggestion
import `in`.hridayan.ashell.shell.common.domain.model.SuggestionLabel
import `in`.hridayan.ashell.shell.common.domain.model.SuggestionType
import `in`.hridayan.ashell.shell.common.domain.usecase.DetectSuggestionTypeUseCase
import `in`.hridayan.ashell.shell.common.domain.usecase.ExtractLastCommandOutputUseCase
import `in`.hridayan.ashell.shell.common.domain.usecase.GetSaveOutputFileNameUseCase
import `in`.hridayan.ashell.shell.common.domain.usecase.ObserveShellPackagesUseCase
import `in`.hridayan.ashell.shell.common.presentation.model.CommandResult
import `in`.hridayan.ashell.shell.common.presentation.model.ShellScreenState
import `in`.hridayan.ashell.shell.common.presentation.model.ShellState
import `in`.hridayan.ashell.shell.domain.model.SaveProgress
import `in`.hridayan.ashell.shell.domain.utils.saveToFileStreamingFlow
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommandCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume

private const val LOOPBACK_HOST = "127.0.0.1"

private const val OUTPUT_FLUSH_INTERVAL_MS = 250L
private const val OUTPUT_FLUSH_BATCH_SIZE = 100
private const val PACKAGE_SUGGESTION_LIMIT = 50
private const val PERMISSION_SUGGESTION_LIMIT = 50

@HiltViewModel
class ShellViewModel @Inject constructor(
    private val shellRepository: ShellRepository,
    private val commandExamplesRepository: CommandRepository,
    private val observeShellPackagesUseCase: ObserveShellPackagesUseCase,
    private val detectSuggestionTypeUseCase: DetectSuggestionTypeUseCase,
    private val analyzeCommandUseCase: AnalyzeCommandUseCase,
    private val queryCommandUseCase: QueryCommandUseCase,
    private val findAppPackageTool: FindAppPackageTool,
    private val extractLastCommandOutputUseCase: ExtractLastCommandOutputUseCase,
    private val getSaveOutputFileNameUseCase: GetSaveOutputFileNameUseCase,
    private val otgRepository: OtgRepository,
    private val wifiAdbRepository: TcpIpAdbRepository,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationContext private val appContext: Context,
    private val requireActiveProviderKey: RequireActiveProviderKeyUseCase
) : ViewModel() {
    private val _aiAccessPrompt = MutableStateFlow<ActiveProviderKeyStatus?>(null)
    val aiAccessPrompt: StateFlow<ActiveProviderKeyStatus?> = _aiAccessPrompt.asStateFlow()

    val hasActiveAiProviderKey: StateFlow<Boolean> = requireActiveProviderKey.hasActiveProviderKey()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    private val _tcpIpEvent = MutableSharedFlow<WifiAdbEvent>(replay = 0)
    val tcpIpEvent: SharedFlow<WifiAdbEvent> = _tcpIpEvent.asSharedFlow()

    fun dismissAiAccessPrompt() {
        _aiAccessPrompt.value = null
    }

    private val _states = MutableStateFlow(ShellScreenState())
    val states: StateFlow<ShellScreenState> = _states

    fun setLastSavedFileUri(uri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setString(SettingsKeys.LastSavedFileUri, uri)
        }
    }

    val localAdbWorkingMode = settingsRepository.getInt(SettingsKeys.LocalAdbWorkingMode).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SettingsKeys.LocalAdbWorkingMode.default
    )

    val bookmarkSortType = settingsRepository.getInt(SettingsKeys.BookmarkSortType).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SettingsKeys.BookmarkSortType.default
    )

    private val _saveProgress = MutableStateFlow<SaveProgress>(SaveProgress.Idle)
    val saveProgress: StateFlow<SaveProgress> = _saveProgress

    val shizukuPermissionState: StateFlow<Boolean> = shellRepository.shizukuPermissionState()

    private val allCommands: Flow<List<CommandEntity>> =
        commandExamplesRepository.getSortedCommands(SortType.AZ).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

    private val _shellMode = MutableStateFlow(ShellMode.LOCAL)
    val shellMode: StateFlow<ShellMode> = _shellMode.asStateFlow()

    fun setShellMode(mode: ShellMode) {
        _shellMode.value = mode
    }

    private val packages: StateFlow<List<PackageInfo>> =
        observeShellPackagesUseCase(_shellMode).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

    @OptIn(FlowPreview::class)
    val suggestions: StateFlow<List<Suggestion>> =
        combine(
            _states.map { it.commandField.fieldValue.text },
            allCommands,
            packages
        ) { text, commands, packageList ->
            val context = detectSuggestionTypeUseCase(text)

            withContext(Dispatchers.Default) {
                when (context.suggestionType) {
                    SuggestionType.COMMAND -> {
                        if (context.filterPrefix.isBlank()) {
                            emptyList()
                        } else {
                            commands.filter {
                                it.command.contains(context.filterPrefix, ignoreCase = true)
                            }.map { cmd ->
                                Suggestion(
                                    id = cmd.id.toString(),
                                    text = cmd.command,
                                    type = SuggestionType.COMMAND
                                )
                            }
                        }
                    }

                    SuggestionType.PACKAGE -> {
                        packageList.filter {
                            it.packageName.startsWith(context.filterPrefix, ignoreCase = true)
                        }.take(PACKAGE_SUGGESTION_LIMIT).map { pkg ->
                            Suggestion(
                                id = pkg.packageName,
                                text = pkg.packageName,
                                type = SuggestionType.PACKAGE,
                                label = if (pkg.isSystemApp) SuggestionLabel.SYSTEM else SuggestionLabel.USER
                            )
                        }
                    }

                    SuggestionType.PERMISSION -> {
                        PermissionProvider.adbPermissions.filter {
                            it.startsWith(context.filterPrefix, ignoreCase = true)
                        }.take(PERMISSION_SUGGESTION_LIMIT).map { perm ->
                            Suggestion(
                                id = perm,
                                text = perm,
                                type = SuggestionType.PERMISSION
                            )
                        }
                    }

                    SuggestionType.ADB -> {
                        AdbCommandCatalog.commands.filter {
                            it.startsWith(context.filterPrefix, ignoreCase = true) &&
                                    !it.equals(context.filterPrefix, ignoreCase = true)
                        }.map { command ->
                            Suggestion(
                                id = command,
                                text = command,
                                type = SuggestionType.ADB
                            )
                        }
                    }
                }
            }
        }
            .distinctUntilChanged()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList()
            )

    @OptIn(FlowPreview::class)
    val filteredOutput: StateFlow<List<CommandResult>> =
        _states.map { it.search.textFieldValue.text }
            .combine(_states.map { it.output }) { query, results ->
                if (query.isBlank()) {
                    results
                } else {
                    withContext(Dispatchers.Default) {
                        results.mapNotNull { commandResult ->
                            val filteredLines = commandResult.outputFlow.value.filter { line ->
                                line.text.contains(query, ignoreCase = true)
                            }

                            if (filteredLines.isNotEmpty()) {
                                commandResult.copy(
                                    outputFlow = MutableStateFlow(filteredLines)
                                )
                            } else {
                                null
                            }
                        }
                    }
                }
            }
            .distinctUntilChanged()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList()
            )

    private val _aiAnalysisState = MutableStateFlow<AiAnalysisUiState>(AiAnalysisUiState.Idle)
    val aiAnalysisState: StateFlow<AiAnalysisUiState> = _aiAnalysisState.asStateFlow()

    private val _askAiState = MutableStateFlow<AiAnalysisUiState>(AiAnalysisUiState.Idle)
    val askAiState: StateFlow<AiAnalysisUiState> = _askAiState.asStateFlow()

    fun updateButtonGroupHeight(newHeight: Dp) = with(_states.value) {
        _states.value = this.copy(buttonGroupHeight = newHeight)
    }

    fun resetAskAiState() {
        _askAiState.value = AiAnalysisUiState.Idle
    }

    fun toggleSearchBar() = _states.update {
        it.copy(
            search = it.search.copy(
                textFieldValue = TextFieldValue(""),
                isVisible = !it.search.isVisible
            )
        )
    }

    fun onSearchQueryChange(value: TextFieldValue) =
        _states.update { it.copy(search = it.search.copy(textFieldValue = value)) }

    fun onCommandTextFieldChange(
        newValue: TextFieldValue,
        isError: Boolean = false,
        errorMessage: String = ""
    ) =
        _states.update {
            it.copy(
                commandField = it.commandField.copy(
                    fieldValue = newValue.copy(),
                    isError = isError,
                    errorMessage = errorMessage
                ),
                search = it.search.copy(
                    textFieldValue = TextFieldValue(""),
                    isVisible = false
                ),
                shellState = if (it.shellState is ShellState.Busy) {
                    it.shellState
                } else {
                    ShellState.forInput(newValue.text)
                }
            )
        }

    fun updateTextFieldSelection() = _states.update {
        it.copy(
            commandField = it.commandField.copy(
                fieldValue = it.commandField.fieldValue.copy(
                    selection = TextRange(it.commandField.fieldValue.text.length)
                )
            )
        )
    }

    fun applySuggestion(suggestion: Suggestion) {
        when (suggestion.type) {
            SuggestionType.COMMAND -> {
                // For commands: replace entire input with sanitized command (remove placeholders)
                val sanitizedCommand = suggestion.text
                    .replace(Regex("<[^>]+>"), "") // Remove <package>, <permission>, etc.
                    .replace(Regex("\\s+"), " ") // Collapse multiple spaces
                    .trim()
                onCommandTextFieldChange(TextFieldValue(sanitizedCommand))
            }

            SuggestionType.ADB -> {
                onCommandTextFieldChange(TextFieldValue(suggestion.text))
            }

            SuggestionType.PACKAGE, SuggestionType.PERMISSION -> {
                // For packages/permissions: replace only the last token
                val currentText = _states.value.commandField.fieldValue.text
                val lastSpaceIndex = currentText.lastIndexOf(' ')
                val newText = if (lastSpaceIndex >= 0) {
                    currentText.substring(0, lastSpaceIndex + 1) + suggestion.text
                } else {
                    suggestion.text
                }
                onCommandTextFieldChange(TextFieldValue(newText))
            }
        }
        updateTextFieldSelection()
    }

    fun getLastCommandOutput(rawOutput: String): String {
        return extractLastCommandOutputUseCase(rawOutput)
    }

    fun getSaveOutputFileName(saveWholeOutput: Boolean): String {
        val lastCommand = _states.value.cmdHistory.lastOrNull()
        return getSaveOutputFileNameUseCase(saveWholeOutput, lastCommand)
    }

    fun runBasicCommand() =
        runCommand { shellRepository.executeBasicCommand(it.removeAdbShellPrefix()) }

    fun runRootCommand() =
        runCommand { shellRepository.executeRootCommand(it.removeAdbShellPrefix()) }

    fun runShizukuCommand() =
        runCommand { shellRepository.executeShizukuCommand(it.removeAdbShellPrefix()) }

    fun runOtgCommand() = runCommand { otgRepository.runOtgCommand(it.removeAdbShellPrefix()) }

    fun runWifiAdbCommand() = runCommand { wifiAdbRepository.execute(it) }

    fun runTcpIpCommand() {
        viewModelScope.launch(Dispatchers.IO) {
            val edgeCase = tcpIpEdgeCaseOrNull()
            if (edgeCase != null) {
                _tcpIpEvent.emit(edgeCase)
                return@launch
            }
            connectAndRunTcpIpCommand()
        }
    }

    private fun tcpIpEdgeCaseOrNull(): WifiAdbEvent? {
        if (TcpIpUtils.isDebuggingRestrictedByPolicy(appContext)) {
            return WifiAdbEvent.DebuggingRestrictedByPolicy
        }
        if (!TcpIpUtils.isDeveloperOptionsEnabled(appContext)) return WifiAdbEvent.DeveloperOptionsOff
        if (!TcpIpUtils.isUsbDebuggingEnabled(appContext)) return WifiAdbEvent.UsbDebuggingOff
        if (!TcpIpUtils.isTcpModeAvailable()) return WifiAdbEvent.TcpIpUnavailable
        return null
    }

    private suspend fun connectAndRunTcpIpCommand() {
        val port = TcpIpUtils.getAdbTcpPort()

        if (wifiAdbRepository.isConnected()) {
            runWifiAdbCommand()
            return
        }

        val connected = suspendCancellableCoroutine { continuation ->
            wifiAdbRepository.connect(
                ip = LOOPBACK_HOST,
                port = port,
                callback = object : TcpIpAdbRepository.TcpIpConnectionListener {
                    override fun onConnectionSuccess() {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onConnectionFailed() {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
            )
        }

        if (!connected) {
            _tcpIpEvent.emit(WifiAdbEvent.TcpIpConnectFailed(port))
            return
        }

        runWifiAdbCommand()
    }

    private fun runCommand(executor: suspend (String) -> Flow<OutputLine>) = with(_states.value) {
        if (this.shellState is ShellState.Busy) return@with

        val commandText = this.commandField.fieldValue.text.trim()

        if (commandText.isBlank()) {
            _states.update {
                it.copy(
                    commandField = it.commandField.copy(
                        isError = true,
                        errorMessage = appContext.getString(R.string.field_cannot_be_blank)
                    )
                )
            }
            return@with
        }

        if (commandText == "clear") {
            clearOutput()
            _states.update {
                it.copy(commandField = it.commandField.copy(fieldValue = TextFieldValue("")))
            }
            return@with
        }

        val outputFlow = MutableStateFlow<List<OutputLine>>(emptyList())
        val newResult = CommandResult(commandText, outputFlow)

        _states.update {
            it.copy(
                commandField = it.commandField.copy(fieldValue = TextFieldValue("")),
                output = it.output + newResult,
                cmdHistory = filterDuplicateHistoryEntries(commandText, it.cmdHistory),
                shellState = ShellState.Busy
            )
        }

        viewModelScope.launch {
            collectCommandOutput(executor(commandText), outputFlow)
            _states.update {
                it.copy(shellState = ShellState.forInput(it.commandField.fieldValue.text))
            }
        }
    }

    private suspend fun collectCommandOutput(
        lines: Flow<OutputLine>,
        outputFlow: MutableStateFlow<List<OutputLine>>
    ) {
        val outputBuffer = mutableListOf<OutputLine>()
        var lastFlushTime = System.currentTimeMillis()

        try {
            lines.collect { line ->
                outputBuffer.add(line)

                val now = System.currentTimeMillis()
                if (now - lastFlushTime >= OUTPUT_FLUSH_INTERVAL_MS || outputBuffer.size >= OUTPUT_FLUSH_BATCH_SIZE) {
                    val linesToAdd = outputBuffer.toList()
                    outputBuffer.clear()
                    outputFlow.update { it + linesToAdd }
                    lastFlushTime = now
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            outputBuffer.add(commandFailureLine(e))
        }

        if (outputBuffer.isNotEmpty()) {
            outputFlow.update { it + outputBuffer }
        }
    }

    private fun commandFailureLine(error: Exception): OutputLine = OutputLine(
        appContext.getString(R.string.command_execution_failed, error.message),
        isError = true
    )

    private fun String.removeAdbShellPrefix(): String {
        return ShellCommandNormalizer.normalize(this)
    }

    private fun filterDuplicateHistoryEntries(
        commandText: String,
        cmdHistory: List<String>
    ): List<String> {
        val filteredHistory = cmdHistory.filter { it != commandText.trim() }
        return filteredHistory + commandText
    }

    fun executeSimpleCommand(cmdArray: Array<String>) {
        viewModelScope.launch {
            Runtime.getRuntime().exec(cmdArray)
        }
    }

    fun clearOutput() = _states.update { it.copy(output = emptyList()) }

    fun stopCommand() {
        shellRepository.stopCommand()
        otgRepository.stopCommand()
        wifiAdbRepository.abortShell()
        _states.update {
            it.copy(shellState = ShellState.forInput(it.commandField.fieldValue.text))
        }
    }

    fun requestShizukuPermission() {
        shellRepository.requestShizukuPermission()
    }

    fun refreshShizukuPermission() {
        shellRepository.refreshShizukuPermission()
    }

    fun hasShizukuPermission(): Boolean {
        return shellRepository.hasShizukuPermission()
    }

    fun hasRootAccess(): Boolean = shellRepository.hasRootAccess()

    /**
     * Generates a sequence of formatted output lines for streaming save.
     * Lines are generated lazily to avoid OOM.
     */
    fun generateOutputLines(saveWholeOutput: Boolean): Sequence<String> = sequence {
        val output = if (saveWholeOutput) _states.value.output else _states.value.output.takeLast(1)
        output.forEach { commandResult ->
            yield("$ ${commandResult.command}")
            commandResult.outputFlow.value.forEach { line ->
                yield(line.text)
            }
            yield("") // Empty line between commands
        }
    }

    /**
     * Returns total line count for progress calculation.
     */
    fun getTotalOutputLineCount(saveWholeOutput: Boolean): Int {
        val output = if (saveWholeOutput) _states.value.output else _states.value.output.takeLast(1)
        return output.sumOf { result ->
            1 + result.outputFlow.value.size + 1 // command + lines + empty line
        }
    }

    /**
     * Starts streaming save to file with progress updates.
     */
    fun startStreamingSave(
        activity: Activity,
        saveWholeOutput: Boolean,
        savePathUri: Uri,
        onComplete: (success: Boolean, uri: Uri?) -> Unit
    ) {
        val fileName = getSaveOutputFileName(saveWholeOutput)
        val lines = generateOutputLines(saveWholeOutput)
        val totalLines = getTotalOutputLineCount(saveWholeOutput)

        _saveProgress.value = SaveProgress.Saving(0, totalLines)

        viewModelScope.launch {
            saveToFileStreamingFlow(
                lines = lines,
                totalLines = totalLines,
                activity = activity,
                fileName = fileName,
                savePathUri = savePathUri
            ).collect { progress ->
                _saveProgress.value = progress
                when (progress) {
                    is SaveProgress.Success -> onComplete(true, progress.uri)
                    is SaveProgress.Error -> onComplete(false, null)
                    else -> {
                        /* Saving in progress */
                    }
                }
            }
        }
    }

    /**
     * Resets save progress to idle state.
     */
    fun resetSaveProgress() {
        _saveProgress.value = SaveProgress.Idle
    }

    fun saveLastSavedFileUri(uri: String) {
        viewModelScope.launch {
            settingsRepository.setString(SettingsKeys.LastSavedFileUri, uri)
        }
    }

    fun analyzeCommand(command: String, onAnalyseStart: () -> Unit = {}) {
        if (command.isBlank()) return

        viewModelScope.launch {
            if (!hasUsableProvider()) return@launch

            _aiAnalysisState.value = AiAnalysisUiState.Loading
            try {
                onAnalyseStart()
                val result = analyzeCommandUseCase(command)
                _aiAnalysisState.value = AiAnalysisUiState.Success(result)
            } catch (e: Exception) {
                if (e is CloudNetworkException.ProviderNotConfigured) {
                    _aiAccessPrompt.value = ActiveProviderKeyStatus.NoProviderSelected
                } else {
                    _aiAnalysisState.value = AiAnalysisUiState.Error(
                        e.localizedMessage ?: appContext.getString(R.string.unexpected_error)
                    )
                }
            }
        }
    }

    fun resetAiAnalysisState() {
        _aiAnalysisState.value = AiAnalysisUiState.Idle
    }

    fun setLocalAdbWorkingMode(value: Int) {
        viewModelScope.launch {
            settingsRepository.setInt(SettingsKeys.LocalAdbWorkingMode, value)
        }
    }

    fun setBookmarkSortType(value: Int) {
        viewModelScope.launch {
            settingsRepository.setInt(SettingsKeys.BookmarkSortType, value)
        }
    }

    val isDeviceDockExpanded = settingsRepository.getBoolean(SettingsKeys.DeviceDockExpanded).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SettingsKeys.DeviceDockExpanded.default
    )

    fun setDeviceDockExpanded(expanded: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBoolean(SettingsKeys.DeviceDockExpanded, expanded)
        }
    }

    fun queryCommand(query: String) {
        if (query.isBlank()) return

        viewModelScope.launch {
            if (!hasUsableProvider()) return@launch

            _askAiState.value = AiAnalysisUiState.Loading
            try {
                // Pass available tools to the query use case
                val result = queryCommandUseCase(query, listOf(findAppPackageTool))
                _askAiState.value = AiAnalysisUiState.Success(result)
            } catch (e: Exception) {
                if (e is CloudNetworkException.ProviderNotConfigured) {
                    _aiAccessPrompt.value = ActiveProviderKeyStatus.NoProviderSelected
                } else {
                    _askAiState.value = AiAnalysisUiState.Error(
                        e.localizedMessage ?: appContext.getString(R.string.unexpected_error)
                    )
                }
            }
        }
    }

    private suspend fun hasUsableProvider(): Boolean {
        val status = requireActiveProviderKey()
        if (status !is ActiveProviderKeyStatus.Allowed) _aiAccessPrompt.value = status
        return status is ActiveProviderKeyStatus.Allowed
    }
}
