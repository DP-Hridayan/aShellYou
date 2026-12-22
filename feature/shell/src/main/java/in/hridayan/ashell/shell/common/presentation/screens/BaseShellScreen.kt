package `in`.hridayan.ashell.shell.common.presentation.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.hridayan.ashell.core.common.FeatureConfig
import `in`.hridayan.ashell.core.common.LocalDarkMode
import `in`.hridayan.ashell.core.common.LocalDialogManager
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.TerminalFontStyle
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.ai.AiAnalysisBottomSheet
import `in`.hridayan.ashell.core.presentation.components.ai.AiAnalysisButton
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell.ShellMascotInput
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell.ShellMascotPlayground
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell.ShellMascotResult
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotConfig
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotReducedMotion
import `in`.hridayan.ashell.core.presentation.components.dialog.AiAccessPromptHost
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.scrollbar.VerticalScrollbar
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.appBrandingNoPadding
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.noSearchResult
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.components.tooltip.TooltipContent
import `in`.hridayan.ashell.core.presentation.theme.AshellYouAnimationSpecs
import `in`.hridayan.ashell.core.presentation.theme.CardCornerShape.getRoundedShape
import `in`.hridayan.ashell.core.presentation.utils.hideKeyboard
import `in`.hridayan.ashell.core.presentation.utils.isKeyboardVisible
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.ClipboardUtils
import `in`.hridayan.ashell.core.utils.findActivity
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.shell.common.domain.model.ShellMode
import `in`.hridayan.ashell.shell.common.domain.model.Suggestion
import `in`.hridayan.ashell.shell.common.presentation.components.bottomsheet.BookmarksBottomSheet
import `in`.hridayan.ashell.shell.common.presentation.components.button.UtilityButtonGroup
import `in`.hridayan.ashell.shell.common.presentation.components.card.SuggestionCard
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.BookmarksSortDialog
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.ClearOutputConfirmationDialog
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.DeleteBookmarksDialog
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.FileSavedDialog
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.ShellDialogKey
import `in`.hridayan.ashell.shell.common.presentation.components.drawer.ShellSideDrawer
import `in`.hridayan.ashell.shell.common.presentation.components.icon.AnimatedStopIcon
import `in`.hridayan.ashell.shell.common.presentation.components.text.OutputLineText
import `in`.hridayan.ashell.shell.common.presentation.model.CommandResult
import `in`.hridayan.ashell.shell.common.presentation.model.DeviceActionCatalog
import `in`.hridayan.ashell.shell.common.presentation.model.DeviceActionId
import `in`.hridayan.ashell.shell.common.presentation.model.DeviceConnection
import `in`.hridayan.ashell.shell.common.presentation.model.ShellState
import `in`.hridayan.ashell.shell.common.presentation.util.rememberScrollDirection
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.BookmarkViewModel
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.ShellViewModel
import `in`.hridayan.ashell.shell.domain.model.ScrollDirection
import `in`.hridayan.lazyselectioncontainer.LazySelectionContainer
import `in`.hridayan.lazyselectioncontainer.LazySelectionDefaults
import `in`.hridayan.lazyselectioncontainer.lazySelectionItem
import `in`.hridayan.lazyselectioncontainer.rememberLazySelectionState
import `in`.hridayan.lazyselectioncontainer.rememberLazySelectionTextLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

private val BrandingBarHeight = 48.dp

@Composable
fun BaseShellScreen(
    modifier: Modifier = Modifier,
    runCommandIfPermissionGranted: () -> Unit = {},
    modeText: String = "",
    connectedDevice: String? = null,
    showLocalAdbModes: Boolean = false,
    shellViewModel: ShellViewModel = hiltViewModel(),
    bookmarkViewModel: BookmarkViewModel = hiltViewModel(),
    extraButtonContent: @Composable (() -> Unit)? = null,
    deviceConnection: DeviceConnection = DeviceConnection.NONE,
    includeScreenMirror: Boolean = true,
    onOpenScreen: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onOpenPorts: () -> Unit = {},
    portsBadgeCount: Int = 0,
    shellMode: ShellMode = ShellMode.LOCAL,
    isDisconnected: Boolean = false,
    extraContent: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val res = LocalResources.current
    val navController = LocalNavController.current
    val dialogManager = LocalDialogManager.current
    val settings = LocalSettings.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(shellMode) {
        shellViewModel.setShellMode(shellMode)
    }

    val states by shellViewModel.states.collectAsState()
    val aiAnalysisState by shellViewModel.aiAnalysisState.collectAsState()
    val hasActiveAiProviderKey by shellViewModel.hasActiveAiProviderKey.collectAsState()
    val bookmarks by bookmarkViewModel.searchedBookmarks.collectAsStateWithLifecycle()
    val bookmarkCount by bookmarkViewModel.getBookmarkCount.collectAsState(initial = 0)
    val searchQuery by bookmarkViewModel.bookmarksSearchQuery.collectAsStateWithLifecycle()
    val aiAccessPrompt by shellViewModel.aiAccessPrompt.collectAsState()
    val saveProgress by shellViewModel.saveProgress.collectAsState()
    val searchOutputResult by shellViewModel.filteredOutput.collectAsState()
    val suggestions by shellViewModel.suggestions.collectAsState()
    val hasOutput = states.output.isNotEmpty()
    val deviceActions = remember(deviceConnection, includeScreenMirror, hasOutput) {
        DeviceActionCatalog.actionsFor(
            connection = deviceConnection,
            isAiEnabled = FeatureConfig.isAiEnabled,
            hasOutput = hasOutput,
            includeScreenMirror = includeScreenMirror
        )
    }

    val currentBackStackEntry = navController.currentBackStackEntry
    val suggestedCommand = currentBackStackEntry?.savedStateHandle?.get<String>("suggestedCommand")

    var historyMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var isOutputFullscreen by rememberSaveable { mutableStateOf(false) }
    var restoredScrollIndex by rememberSaveable { mutableIntStateOf(-1) }
    var showBookmarksBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showAiAnalysisSheet by rememberSaveable { mutableStateOf(false) }
    var bookmarkIdToDelete by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedBookmarkIdsToDelete by rememberSaveable { mutableStateOf<Set<Int>>(emptySet()) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val isDrawerGesturesEnabled = !isOutputFullscreen
    val isKeyboardVisible = isKeyboardVisible().value
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val scrollDirection = rememberScrollDirection(listState)
    val isOutputDragged by listState.interactionSource.collectIsDraggedAsState()
    val textFieldFocusRequester = remember { FocusRequester() }

    val lastSavedFileUri = settings[SettingsKeys.LastSavedFileUri]
    val savePath = settings[SettingsKeys.OutputSaveDirectory].toUri()
    val saveWholeOutput = settings[SettingsKeys.SaveWholeOutput]
    val bookmarksSortType = settings[SettingsKeys.BookmarkSortType]
    val mascotConfig = rememberMascotConfig()
    val mascotReducedMotion = rememberMascotReducedMotion(mascotConfig)
    var isCommandFieldFocused by remember { mutableStateOf(false) }
    var pendingMascotResult by remember { mutableStateOf<ShellMascotResult?>(null) }
    var lastCommandAborted by remember { mutableStateOf(false) }
    var wasShellBusy by remember { mutableStateOf(states.shellState is ShellState.Busy) }

    LaunchedEffect(states.shellState) {
        val isNowBusy = states.shellState is ShellState.Busy
        if (isNowBusy) {
            lastCommandAborted = false
            pendingMascotResult = null
        } else if (wasShellBusy) {
            pendingMascotResult = when {
                lastCommandAborted -> ShellMascotResult.Aborted
                states.output.lastOrNull()?.outputFlow?.value?.any { it.isError } == true -> ShellMascotResult.Error
                else -> ShellMascotResult.Success
            }
            lastCommandAborted = false
        }
        wasShellBusy = isNowBusy
    }

    LaunchedEffect(suggestedCommand) {
        if (!suggestedCommand.isNullOrBlank()) {
            shellViewModel.onCommandTextFieldChange(
                TextFieldValue(
                    suggestedCommand
                )
            )
            shellViewModel.updateTextFieldSelection()
            currentBackStackEntry.savedStateHandle.remove<String>("suggestedCommand")
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }

    BackHandler(enabled = states.shellState is ShellState.Busy) {
        showToast(context, res.getString(R.string.abort_command))
    }

    val actionFabIcon: @Composable () -> Unit = {
        when (states.shellState) {
            is ShellState.Busy -> AnimatedStopIcon()
            is ShellState.Free -> Icon(
                painter = painterResource(R.drawable.ic_help),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )

            else -> Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        }
    }

    val actionFabOnClick: () -> Unit = withHaptic {
        when (states.shellState) {
            is ShellState.InputQuery -> {
                coroutineScope.launch {
                    if (isKeyboardVisible) hideKeyboard(context)
                    awaitFrame()
                    runCommandIfPermissionGranted()
                }
            }

            is ShellState.Busy -> {
                lastCommandAborted = true
                shellViewModel.stopCommand()
            }

            is ShellState.Free -> {
                navController.navigate(NavRoutes.CommandExamplesScreen)
            }
        }
    }

    val handleBookmarkButtonClick: () -> Unit = {
        if (bookmarkCount == 0) {
            showToast(context, res.getString(R.string.no_bookmarks))
        } else {
            showBookmarksBottomSheet = true
        }
    }

    val handleHistoryButtonClick: () -> Unit = {
        if (states.cmdHistory.isEmpty()) {
            showToast(context, res.getString(R.string.no_history))
        } else {
            historyMenuExpanded = true
        }
    }

    val handleClearOutput: () -> Unit = {
        shellViewModel.clearOutput()
        focusManager.clearFocus()
    }

    val handleSavedFileOpen: () -> Unit = {
        try {
            val uri = lastSavedFileUri.toUri()

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(Intent.createChooser(intent, "Open text file"))
        } catch (e: Exception) {
            showToast(context, res.getString(R.string.file_not_found))
        }
    }


    val saveOutputAction: () -> Unit = {
        dialogManager.show(ShellDialogKey.FileSaved)

        activity?.let {
            shellViewModel.startStreamingSave(
                activity = it,
                saveWholeOutput = saveWholeOutput,
                savePathUri = savePath,
                onComplete = { success, uri ->
                    if (success && uri != null) {
                        shellViewModel.setLastSavedFileUri(uri.toString())
                    }
                }
            )
        }
    }

    val shareAction: () -> Unit = {
        val outputText = buildStringFromOutput(states.output)

        activity?.let { act ->
            try {
                val tempFile = File(act.cacheDir, shellViewModel.getSaveOutputFileName(true))
                tempFile.writeText(outputText)

                val uri = FileProvider.getUriForFile(
                    act,
                    "${act.packageName}.fileprovider",
                    tempFile
                )

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                act.startActivity(Intent.createChooser(shareIntent, "Share command output"))
            } catch (e: Exception) {
                e.printStackTrace()
                showToast(context, res.getString(R.string.failed))
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isDrawerGesturesEnabled,
        drawerContent = {
            ShellSideDrawer(
                connectedDevice = connectedDevice,
                modeText = modeText,
                showLocalAdbModes = showLocalAdbModes,
                actions = deviceActions,
                badges = mapOf(DeviceActionId.PORTS to portsBadgeCount),
                onAction = { action ->
                    coroutineScope.launch { drawerState.close() }
                    when (action) {
                        DeviceActionId.SCREEN -> onOpenScreen()
                        DeviceActionId.FILES -> onOpenFiles()
                        DeviceActionId.PORTS -> onOpenPorts()
                        DeviceActionId.SHARE_OUTPUT -> shareAction()
                        DeviceActionId.SAVE_OUTPUT -> saveOutputAction()
                        DeviceActionId.ASK_AI -> navController.navigate(NavRoutes.AiChatScreen)
                    }
                },
                onNavigateSettings = {
                    coroutineScope.launch { drawerState.close() }
                    navController.navigate(NavRoutes.SettingsScreen)
                }
            )
        }
    ) {
        Scaffold(
            modifier = modifier,
            floatingActionButton = {
            AnimatedVisibility(
                visible = !isOutputFullscreen,
                enter = scaleIn(animationSpec = AshellYouAnimationSpecs.springFloat),
                exit = scaleOut()
            ) {
                Box(modifier = Modifier.padding(bottom = 10.dp, end = 10.dp)) {
                    BottomExtendedFAB(
                        listState = listState,
                        scrollDirection = scrollDirection,
                        isOutputEmpty = states.output.isEmpty(),
                        pasteAction = {
                            val textInClipboard = ClipboardUtils.readFromClipboard(context) ?: ""
                            if (textInClipboard.trim().isEmpty()) {
                                showToast(context, res.getString(R.string.clipboard_empty))
                            } else {
                                shellViewModel.onCommandTextFieldChange(
                                    TextFieldValue(
                                        textInClipboard
                                    )
                                )
                                shellViewModel.updateTextFieldSelection()
                            }
                        },
                    )
                }
            }
        }
    ) { innerPadding ->
        SharedTransitionLayout {
            Box(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = isOutputFullscreen,
                    label = "fullscreen_transition",
                    transitionSpec = {
                        if (targetState) {
                            (
                                fadeIn(animationSpec = spring(stiffness = Spring.StiffnessLow)) +
                                    scaleIn(
                                        initialScale = 0.9f,
                                        animationSpec = spring(stiffness = Spring.StiffnessLow)
                                    )
                                )
                                .togetherWith(fadeOut(animationSpec = spring(stiffness = Spring.StiffnessLow)))
                        } else {
                            fadeIn(animationSpec = spring(stiffness = Spring.StiffnessLow))
                                .togetherWith(
                                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessLow)) +
                                        scaleOut(
                                            targetScale = 0.9f,
                                            animationSpec = spring(stiffness = Spring.StiffnessLow)
                                        )
                                )
                        }
                    }
                ) { fullscreen ->
                    if (fullscreen) {
                        // Capture scroll position when entering fullscreen to avoid recomposition issues
                        val initialScrollIndex = remember { listState.firstVisibleItemIndex }

                        ExpandedViewOutputScreen(
                            onDismiss = { scrollIndex ->
                                restoredScrollIndex = scrollIndex
                                isOutputFullscreen = false
                            },
                            results = searchOutputResult,
                            shellState = states.shellState,
                            isSearchVisible = states.search.isVisible,
                            searchQuery = states.search.textFieldValue.text,
                            initialScrollIndex = initialScrollIndex,
                            sharedTransitionScope = this@SharedTransitionLayout,
                            animatedContentScope = this@AnimatedContent
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            UtilityButtonGroup(
                                onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                                showClearOutputDialog = { dialogManager.show(ShellDialogKey.ClearOutput) },
                                handleClearOutput = { handleClearOutput() },
                                showBookmarkDialog = {
                                    handleBookmarkButtonClick()
                                },
                                showHistoryMenu = { handleHistoryButtonClick() }
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(BrandingBarHeight)
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(25.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    val showAnalyseButton =
                                        FeatureConfig.isAiEnabled && states.commandField.fieldValue.text.isNotBlank()
                                    val isShellBusy = states.shellState is ShellState.Busy
                                    val isCommandFieldError = states.commandField.isError
                                    val isSearchOpen = states.search.isVisible && states.output.isNotEmpty()
                                    val currentCommandText by rememberUpdatedState(states.commandField.fieldValue.text)
                                    val commandTextProvider: () -> String = remember { { currentCommandText } }
                                    val onAnalyseClick: () -> Unit = remember(shellViewModel, context) {
                                        {
                                            val commandToAnalyze = currentCommandText
                                            if (commandToAnalyze.isNotBlank()) {
                                                shellViewModel.analyzeCommand(
                                                    command = commandToAnalyze,
                                                    onAnalyseStart = { showAiAnalysisSheet = true }
                                                )
                                            } else {
                                                showToast(context, "Command cannot be empty")
                                            }
                                        }
                                    }
                                    val analyseButtonSlot: @Composable () -> Unit = remember(onAnalyseClick) {
                                        { AiAnalysisButton(onClick = onAnalyseClick) }
                                    }
                                    val onMascotResultConsumed: () -> Unit = remember {
                                        { pendingMascotResult = null }
                                    }
                                    if (mascotConfig.enabled && mascotConfig.shellEnabled) {
                                        val mascotInput = remember(
                                            isShellBusy,
                                            isDisconnected,
                                            isCommandFieldFocused,
                                            isCommandFieldError,
                                            showAnalyseButton,
                                            pendingMascotResult,
                                            isSearchOpen,
                                        ) {
                                            ShellMascotInput(
                                                isBusy = isShellBusy,
                                                isDisconnected = isDisconnected,
                                                isFieldFocused = isCommandFieldFocused,
                                                isCommandFieldError = isCommandFieldError,
                                                showAnalyseButton = showAnalyseButton,
                                                pendingResult = pendingMascotResult,
                                                isSearchOpen = isSearchOpen,
                                            )
                                        }
                                        ShellMascotPlayground(
                                            input = mascotInput,
                                            config = mascotConfig,
                                            reducedMotion = mascotReducedMotion,
                                            analyseButtonContent = analyseButtonSlot,
                                            onResultConsumed = onMascotResultConsumed,
                                            commandTextProvider = commandTextProvider,
                                        )
                                    } else if (showAnalyseButton) {
                                        AiAnalysisButton(onClick = onAnalyseClick)
                                    } else {
                                        Image(
                                            imageVector = DynamicColorImageVectors.appBrandingNoPadding(),
                                            contentDescription = null,
                                        )
                                    }
                                }

                                extraButtonContent?.invoke()
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                val label =
                                    if (states.commandField.isError) {
                                        states.commandField.errorMessage
                                    } else {
                                        stringResource(R.string.command_title)
                                    }

                                val isBookmarked =
                                    bookmarkViewModel.isBookmarked(states.commandField.fieldValue.text)
                                        .collectAsState(initial = false)

                                val trailingIcon =
                                    if (isBookmarked.value) {
                                        painterResource(R.drawable.ic_bookmark_added)
                                    } else {
                                        painterResource(R.drawable.ic_add_bookmark)
                                    }

                                ExposedDropdownMenuBox(
                                    modifier = Modifier.weight(1f),
                                    expanded = historyMenuExpanded,
                                    onExpandedChange = {}
                                ) {
                                    OutlinedTextField(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .focusRequester(textFieldFocusRequester)
                                            .onFocusChanged { isCommandFieldFocused = it.isFocused }
                                            .menuAnchor(
                                                ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                                                enabled = true
                                            ),
                                        maxLines = 3,
                                        label = { Text(label) },
                                        value = states.commandField.fieldValue,
                                        onValueChange = { shellViewModel.onCommandTextFieldChange(it) },
                                        isError = states.commandField.isError,
                                        keyboardOptions = KeyboardOptions.Default.copy(
                                            keyboardType = KeyboardType.Ascii,
                                            imeAction = ImeAction.Send
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (states.shellState is ShellState.Busy) {
                                                    showToast(
                                                        context,
                                                        res.getString(R.string.abort_command)
                                                    )
                                                } else {
                                                    actionFabOnClick()
                                                }
                                            }
                                        ),
                                        trailingIcon = {
                                            if (states.commandField.fieldValue.text.trim()
                                                    .isNotEmpty()
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    // Bookmark button
                                                    IconButton(
                                                        colors = IconButtonDefaults.iconButtonColors(
                                                            containerColor = Color.Transparent,
                                                            contentColor = MaterialTheme.colorScheme.primary
                                                        ),
                                                        onClick = withHaptic {
                                                            if (isBookmarked.value) {
                                                                bookmarkViewModel.deleteBookmark(
                                                                    states.commandField.fieldValue.text
                                                                )
                                                            } else {
                                                                bookmarkViewModel.addBookmark(
                                                                    states.commandField.fieldValue.text
                                                                )
                                                            }
                                                        }
                                                    ) {
                                                        Icon(
                                                            painter = trailingIcon,
                                                            contentDescription = null,
                                                            modifier = Modifier
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    )

                                    ExposedDropdownMenu(
                                        expanded = historyMenuExpanded,
                                        onDismissRequest = { historyMenuExpanded = false },
                                        modifier = Modifier
                                            .heightIn(max = 400.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        if (states.cmdHistory.isEmpty()) return@ExposedDropdownMenu

                                        states.cmdHistory.reversed().forEach { command ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = command,
                                                        maxLines = 1,
                                                        modifier = Modifier.basicMarquee()
                                                    )
                                                },
                                                onClick = {
                                                    shellViewModel.onCommandTextFieldChange(
                                                        TextFieldValue(command)
                                                    )
                                                    shellViewModel.updateTextFieldSelection()
                                                    historyMenuExpanded = false
                                                    textFieldFocusRequester.requestFocus()
                                                }
                                            )
                                        }
                                    }
                                }

                                FloatingActionButton(
                                    modifier = Modifier.padding(top = 8.dp),
                                    onClick = actionFabOnClick,
                                    containerColor = MaterialTheme.colorScheme.run {
                                        if (states.shellState is ShellState.Busy) errorContainer else primaryContainer
                                    },
                                    contentColor = MaterialTheme.colorScheme.run {
                                        if (states.shellState is ShellState.Busy) onErrorContainer else onPrimaryContainer
                                    },
                                    content = actionFabIcon
                                )
                            }

                            if (states.commandField.fieldValue.text.isNotEmpty() && !states.search.isVisible) {
                                Suggestions(
                                    modifier = Modifier.fillMaxWidth(),
                                    results = searchOutputResult,
                                    suggestions = suggestions
                                )
                            }

                            OutputCard(
                                listState = listState,
                                results = searchOutputResult,
                                shellState = states.shellState,
                                isSearchVisible = states.search.isVisible,
                                searchQuery = states.search.textFieldValue.text,
                                isFullscreen = isOutputFullscreen,
                                onFullscreenToggle = { isOutputFullscreen = !isOutputFullscreen },
                                restoredScrollIndex = restoredScrollIndex,
                                onScrollRestored = { restoredScrollIndex = -1 },
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedContentScope = this@AnimatedContent
                            )
                        }

                        if (states.search.textFieldValue.text.isNotEmpty() && searchOutputResult.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                NoSearchResultUi(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 40.dp)
                                        .align(Alignment.Center)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

    when (dialogManager.activeDialog) {
        ShellDialogKey.ClearOutput -> ClearOutputConfirmationDialog(
            onDismiss = { dialogManager.dismiss() },
            onConfirm = { handleClearOutput() }
        )

        ShellDialogKey.DeleteBookmarks -> DeleteBookmarksDialog(
            isSingle = false,
            onDismiss = { dialogManager.dismiss() },
            onDelete = {
                dialogManager.dismiss()
                showBookmarksBottomSheet = false
                bookmarkViewModel.deleteAllBookmark()
            }
        )

        ShellDialogKey.DeleteSingleBookmark -> DeleteBookmarksDialog(
            isSingle = true,
            onDismiss = { dialogManager.dismiss() },
            onDelete = {
                dialogManager.dismiss()
                bookmarkIdToDelete?.let { bookmarkViewModel.deleteBookmarkById(it) }
                bookmarkIdToDelete = null
            }
        )

        ShellDialogKey.DeleteSelectedBookmarks -> DeleteBookmarksDialog(
            deleteCount = selectedBookmarkIdsToDelete.size,
            onDismiss = { dialogManager.dismiss() },
            onDelete = {
                dialogManager.dismiss()
                bookmarkViewModel.deleteBookmarksByIds(selectedBookmarkIdsToDelete)
                selectedBookmarkIdsToDelete = emptySet()
            }
        )

        ShellDialogKey.BookmarkSort -> BookmarksSortDialog(
            initialSort = bookmarksSortType,
            onSortChange = { sort ->
                settings.set(SettingsKeys.BookmarkSortType, sort)
            },
            onDismiss = { dialogManager.dismiss() }
        )

        ShellDialogKey.FileSaved -> FileSavedDialog(
            saveProgress = saveProgress,
            onDismiss = {
                dialogManager.dismiss()
                shellViewModel.resetSaveProgress()
            },
            onOpenFile = { handleSavedFileOpen() },
        )

        else -> dialogManager.dismiss()
    }

    if (showAiAnalysisSheet && hasActiveAiProviderKey) {
        AiAnalysisBottomSheet(
            uiState = aiAnalysisState,
            onDismiss = { showAiAnalysisSheet = false },
            onApplyCorrection = { correction ->
                shellViewModel.onCommandTextFieldChange(TextFieldValue(correction.suggestedCommand))
                shellViewModel.updateTextFieldSelection()
                showAiAnalysisSheet = false
                textFieldFocusRequester.requestFocus()
            },
            onTryExample = {
                // Not applicable here
                showAiAnalysisSheet = false
            },
            onRetry = {
                shellViewModel.analyzeCommand(states.commandField.fieldValue.text)
            }
        )
    }

    // Ask AI bottom sheet removed, navigates to AiChatScreen instead

    if (showBookmarksBottomSheet) {
        BookmarksBottomSheet(
            onDismiss = { showBookmarksBottomSheet = false },
            onBookmarkClicked = { command ->
                shellViewModel.onCommandTextFieldChange(TextFieldValue(command))
                shellViewModel.updateTextFieldSelection()
                dialogManager.dismiss()
                showBookmarksBottomSheet = false
                textFieldFocusRequester.requestFocus()
            },
            onDelete = {
                dialogManager.show(ShellDialogKey.DeleteBookmarks)
            },
            setSortType = { sort -> bookmarkViewModel.setSortType(sort) },
            onSort = { dialogManager.show(ShellDialogKey.BookmarkSort) },
            bookmarks = bookmarks,
            bookmarkCount = bookmarkCount,
            searchQuery = searchQuery,
            onQueryChanged = { bookmarkViewModel.onSearchQueryChange(it) },
            onDeleteSelectedBookmarks = { ids ->
                selectedBookmarkIdsToDelete = ids
                dialogManager.show(ShellDialogKey.DeleteSelectedBookmarks)
            },
            onUpdateBookmarksPinState = { ids, isPinned ->
                bookmarkViewModel.updateBookmarksPinState(ids, isPinned)
            }
        )
    }

    AiAccessPromptHost(
        status = aiAccessPrompt,
        onDismiss = shellViewModel::dismissAiAccessPrompt,
        onAddApiKey = {
            shellViewModel.dismissAiAccessPrompt()
            navController.navigate(NavRoutes.CloudModelsScreen)
        }
    )

    extraContent()
}

@Composable
fun Suggestions(
    modifier: Modifier = Modifier,
    results: List<CommandResult> = emptyList(),
    suggestions: List<Suggestion> = emptyList(),
) {
    val listState = rememberLazyListState()

    LaunchedEffect(suggestions) {
        if (suggestions.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth()
    ) {
        items(
            count = suggestions.size,
            key = { index -> suggestions[index].id }
        ) { index ->
            val shape = getRoundedShape(index = index, size = suggestions.size)

            SuggestionCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp, vertical = 1.dp)
                    .animateItem(),
                suggestion = suggestions[index],
                shape = shape
            )
        }

        item {
            if (results.isEmpty()) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                )
            }
        }
    }
}

@Composable
private fun NoSearchResultUi(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Image(
            imageVector = DynamicColorImageVectors.noSearchResult(),
            contentDescription = null,
        )

        AutoResizeableText(
            text = stringResource(R.string.no_search_results_found),
            style = MaterialTheme.typography.bodyMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        )
    }
}

@Composable
private fun OutputCard(
    listState: LazyListState,
    isFullscreen: Boolean,
    onFullscreenToggle: () -> Unit,
    restoredScrollIndex: Int = -1,
    onScrollRestored: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    results: List<CommandResult>,
    shellState: ShellState,
    isSearchVisible: Boolean,
    searchQuery: String,
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val isDarkMode = LocalDarkMode.current
    val terminalFontStyle = LocalSettings.current[SettingsKeys.TerminalFontStyle]
    val hapticsEnabled = LocalSettings.current[SettingsKeys.HapticsAndVibration]
    val smoothScroll = LocalSettings.current[SettingsKeys.SmoothScrolling]
    val scrollScope = rememberCoroutineScope()
    val scrollOutputTo: (LazyListState, ScrollDirection) -> Unit = { state, direction ->
        scrollScope.launch { scrollToEnd(state, direction, smoothScroll) }
    }

    val commandTextStyle =
        if (terminalFontStyle == TerminalFontStyle.MONOSPACE) {
            MaterialTheme.typography.titleSmallEmphasized.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            MaterialTheme.typography.titleSmallEmphasized.copy(
                fontWeight = FontWeight.SemiBold
            )
        }

    val bodyTextStyle =
        if (terminalFontStyle == TerminalFontStyle.MONOSPACE) {
            MaterialTheme.typography.bodySmallEmphasized.copy(
                fontFamily = FontFamily.Monospace
            )
        } else {
            MaterialTheme.typography.bodySmallEmphasized
        }


    val allOutputs = results.map { commandResult ->
        commandResult.outputFlow.collectAsState()
    }

    val combinedOutput = remember(results, allOutputs) {
        derivedStateOf {
            if (results.isEmpty() || allOutputs.isEmpty()) {
                emptyList()
            } else {
                allOutputs.flatMapIndexed { index, outputState ->
                    val command =
                        results.getOrNull(index)?.command ?: return@flatMapIndexed emptyList()
                    listOf(OutputLine("$ $command", isError = false)) + outputState.value
                }
            }
        }
    }

    if (combinedOutput.value.isEmpty()) return

    LaunchedEffect(restoredScrollIndex) {
        if (restoredScrollIndex >= 0 && combinedOutput.value.isNotEmpty()) {
            val safeIndex = restoredScrollIndex.coerceAtMost(combinedOutput.value.lastIndex)
            listState.scrollToItem(safeIndex)
            onScrollRestored()
        }
    }

    var userScrolledAway by remember { mutableStateOf(false) }
    var autoScrollResumeJob by remember { mutableStateOf<Job?>(null) }
    val outputCardScope = rememberCoroutineScope()

    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems == 0 || lastVisibleIndex >= totalItems - 3
        }
    }

    var lastScrollIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.isScrollInProgress,
                listState.layoutInfo.totalItemsCount
            )
        }.collect { (currentIndex, isScrolling, totalItems) ->
            if (isScrolling && totalItems > 0) {
                if (currentIndex < lastScrollIndex && !isNearBottom) {
                    userScrolledAway = true
                    autoScrollResumeJob?.cancel()
                    autoScrollResumeJob = outputCardScope.launch {
                        delay(3000.milliseconds)
                        userScrolledAway = false
                    }
                } else if (isNearBottom && userScrolledAway) {
                    autoScrollResumeJob?.cancel()
                    userScrolledAway = false
                }
            }

            lastScrollIndex = currentIndex
        }
    }

    var wasBusy by remember { mutableStateOf(false) }

    // Reset scroll state and scroll to bottom when command finishes
    LaunchedEffect(shellState, combinedOutput.value.size) {
        val isBusy = shellState is ShellState.Busy

        if (wasBusy && !isBusy && combinedOutput.value.isNotEmpty() && !isFullscreen) {
            userScrolledAway = false
            autoScrollResumeJob?.cancel()
            try {
                delay(50.milliseconds)
                listState.animateScrollToItem(combinedOutput.value.lastIndex)
            } catch (_: Exception) {
            }
        }

        wasBusy = isBusy
    }

    // Auto-scroll to bottom during live output
    LaunchedEffect(combinedOutput.value.size, shellState, userScrolledAway) {
        if (shellState is ShellState.Busy && !userScrolledAway && combinedOutput.value.isNotEmpty() && !isFullscreen) {
            try {
                listState.scrollToItem(combinedOutput.value.lastIndex)
            } catch (_: Exception) {
            }
        }
    }

    val cardContainerColor = MaterialTheme.colorScheme.run {
        if (isDarkMode) surfaceContainerLowest else surfaceVariant
    }

    val headerColor = MaterialTheme.colorScheme.run {
        if (isDarkMode) surfaceContainerLow else surfaceContainer
    }

    if (isFullscreen) return

    with(sharedTransitionScope) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .sharedElement(
                    rememberSharedContentState(key = "output_card"),
                    animatedVisibilityScope = animatedContentScope
                )
                .clip(MaterialTheme.shapes.large),
            colors = CardDefaults.cardColors(
                containerColor = cardContainerColor,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                OutputCardHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerColor)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    onScrollToTop = { scrollOutputTo(listState, ScrollDirection.UP) },
                    onScrollToBottom = { scrollOutputTo(listState, ScrollDirection.DOWN) },
                    onCopy = {
                        ClipboardUtils.copyToClipboard(
                            text = buildStringFromOutput(results),
                            context = context
                        )
                    },
                    onFullscreenToggle = onFullscreenToggle,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                ) {
                    val selectionState = rememberLazySelectionState()

                    LazySelectionContainer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                        selectionState = selectionState,
                        listState = listState,
                        items = combinedOutput.value,
                        itemToText = { it.text },
                        onCopy = { success ->
                            val toastMessage =
                                if (success) {
                                    res.getString(R.string.copied_to_clipboard)
                                } else {
                                    res.getString(R.string.failed_to_copy)
                                }

                            showToast(context, toastMessage)
                        },
                        haptics = LazySelectionDefaults.haptics(enabled = hapticsEnabled)
                    ) {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(combinedOutput.value) { index, line ->

                                val textLayoutResult = rememberLazySelectionTextLayout(index)

                                val isCommandLine = line.text.startsWith("$ ")

                                val textStyle =
                                    if (isCommandLine) commandTextStyle else bodyTextStyle

                                OutputLineText(
                                    modifier = Modifier.lazySelectionItem(index = index),
                                    line = line,
                                    isSearchVisible = isSearchVisible,
                                    searchQuery = searchQuery,
                                    textStyle = textStyle,
                                    onTextLayout = textLayoutResult
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.matchParentSize()) {
                        VerticalScrollbar(
                            listState = listState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputCardHeader(
    modifier: Modifier = Modifier,
    onScrollToTop: () -> Unit,
    onScrollToBottom: () -> Unit,
    onCopy: () -> Unit,
    onFullscreenToggle: () -> Unit = {}
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = stringResource(R.string.output),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        HeaderIconButton(
            label = stringResource(R.string.scroll_to_top),
            icon = Icons.Rounded.KeyboardDoubleArrowUp,
            onClick = onScrollToTop
        )

        HeaderIconButton(
            label = stringResource(R.string.scroll_to_bottom),
            icon = Icons.Rounded.KeyboardDoubleArrowDown,
            onClick = onScrollToBottom
        )

        TooltipContent(text = stringResource(R.string.copy)) {
            IconButton(
                onClick = withHaptic(HapticFeedbackType.VirtualKey) { onCopy() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        TooltipContent(text = stringResource(R.string.full_screen)) {
            IconButton(
                onClick = withHaptic(HapticFeedbackType.VirtualKey) { onFullscreenToggle() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HeaderIconButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    TooltipContent(text = label) {
        IconButton(
            onClick = withHaptic(HapticFeedbackType.VirtualKey) { onClick() },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private suspend fun scrollToEnd(listState: LazyListState, direction: ScrollDirection, smooth: Boolean) {
    val targetIndex = when (direction) {
        ScrollDirection.UP -> 0
        ScrollDirection.DOWN -> listState.layoutInfo.totalItemsCount - 1
        ScrollDirection.NONE -> return
    }
    if (targetIndex < 0) return

    if (smooth) {
        listState.animateScrollToItem(targetIndex)
    } else {
        listState.scrollToItem(targetIndex)
    }
}

private fun buildStringFromOutput(output: List<CommandResult>): String {
    return buildString {
        output.forEach { commandResult ->
            appendLine("$ ${commandResult.command}")
            val lines = commandResult.outputFlow.value
            lines.forEach { line ->
                appendLine(line.text)
            }
            appendLine()
        }
    }
}

@Composable
private fun BottomExtendedFAB(
    modifier: Modifier = Modifier,
    listState: LazyListState,
    scrollDirection: ScrollDirection,
    pasteAction: () -> Unit = {},
    isOutputEmpty: Boolean = false,
) {
    val isFitsOnScreen by remember(isOutputEmpty) {
        derivedStateOf {
            if (isOutputEmpty) return@derivedStateOf true

            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            val lastVisible = visible.lastOrNull()

            if (info.totalItemsCount == 0 || lastVisible == null) {
                true
            } else {
                val allItemsVisible = info.totalItemsCount == visible.size
                val lastBottom = lastVisible.offset + lastVisible.size
                allItemsVisible && lastBottom <= info.viewportEndOffset
            }
        }
    }

    var expanded by remember { mutableStateOf(true) }

    LaunchedEffect(isFitsOnScreen, scrollDirection) {
        if (isFitsOnScreen) {
            expanded = true
        } else {
            when (scrollDirection) {
                ScrollDirection.UP -> expanded = true
                ScrollDirection.DOWN -> expanded = false
                ScrollDirection.NONE -> {}
            }
        }
    }

    ExtendedFloatingActionButton(
        modifier = modifier,
        onClick = withHaptic { pasteAction() },
        expanded = expanded,
        icon = {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_paste),
                contentDescription = null
            )
        },
        text = {
            AutoResizeableText(text = stringResource(R.string.paste))
        }
    )
}
