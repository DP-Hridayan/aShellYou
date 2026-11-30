package `in`.hridayan.ashell.ai.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.presentation.components.bottomsheet.AiSessionOptionsBottomSheet
import `in`.hridayan.ashell.ai.presentation.components.chat.AgentThinkingBlock
import `in`.hridayan.ashell.ai.presentation.components.chat.AiChatDrawerUI
import `in`.hridayan.ashell.ai.presentation.components.chat.MarkdownMessageContent
import `in`.hridayan.ashell.ai.presentation.components.chat.NewChatPromptSuggestions
import `in`.hridayan.ashell.ai.presentation.components.chat.NewChatWelcomeUI
import `in`.hridayan.ashell.ai.presentation.components.chat.PermissionPromptCard
import `in`.hridayan.ashell.ai.presentation.components.chat.PromptInputField
import `in`.hridayan.ashell.ai.presentation.components.chat.RunningTasks
import `in`.hridayan.ashell.ai.presentation.components.chat.rememberSmoothStreamingText
import `in`.hridayan.ashell.ai.presentation.components.dialog.RenameAiSessionDialog
import `in`.hridayan.ashell.ai.presentation.model.AiChatUiState
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.ai.presentation.viewmodel.AiChatViewModel
import `in`.hridayan.ashell.core.common.domain.model.SharedTextHolder
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.dialog.ActiveProviderDialog
import `in`.hridayan.ashell.core.presentation.components.dialog.AiAccessPromptHost
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.utils.hideKeyboard
import `in`.hridayan.ashell.core.presentation.utils.isKeyboardVisible
import `in`.hridayan.ashell.core.presentation.viewmodel.ActiveProviderViewModel
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.ClipboardUtils
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun AiChatScreen(
    viewModel: AiChatViewModel = hiltViewModel(),
    activeProviderViewModel: ActiveProviderViewModel = hiltViewModel(),
) {
    val navController = LocalNavController.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val uiState by viewModel.uiState.collectAsState()
    val hasMessages by remember(viewModel) {
        viewModel.uiItems.map { it.isNotEmpty() }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val activeProvider by activeProviderViewModel.activeProvider.collectAsState()
    val providerDialogState by activeProviderViewModel.dialogState.collectAsState()

    var selectedSessionForOptions by remember { mutableStateOf<ChatSessionEntity?>(null) }
    var showRenameDialogForSession by remember { mutableStateOf<ChatSessionEntity?>(null) }
    var showProviderDialog by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var scrollToBottomTrigger by remember { mutableIntStateOf(0) }
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)

    LaunchedEffect(uiState.permissionPrompt != null) {
        if (uiState.permissionPrompt != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    LaunchedEffect(drawerState.isClosed) {
        if (drawerState.isClosed) {
            hideKeyboard(context)
            viewModel.onSessionSearchQueryChange(TextFieldValue(""))
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AiChatDrawerUI(
                drawerState = drawerState,
                uiState = uiState,
                onClickSession = { selectedSessionId ->
                    viewModel.onSessionSelected(selectedSessionId)
                    scope.launch { drawerState.close() }
                },
                onLongClickSession = {
                    selectedSessionForOptions = it
                }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                    ),
                    title = {
                        val currentSession =
                            uiState.sessions.find { it.id == uiState.currentSessionId }
                        val topBarTitle = currentSession?.title?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.adb_agent)
                        Column {
                            Text(
                                text = topBarTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ActiveProviderTopBarSubtitle(
                                provider = activeProvider,
                                onClick = withHaptic {
                                    if (activeProvider == null) {
                                        navController.navigate(NavRoutes.CloudModelsScreen)
                                    } else {
                                        activeProviderViewModel.prepare()
                                        showProviderDialog = true
                                    }
                                }
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = withHaptic { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    }
                )
            },
            bottomBar = {
                ChatComposerDock(
                    uiState = uiState,
                    viewModel = viewModel,
                    hasMessages = hasMessages,
                    onScrollToBottom = { scrollToBottomTrigger++ },
                )
            },
        ) { innerPadding ->
            ChatTranscriptPane(
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding,
                viewModel = viewModel,
                scrollConnection = scrollBehavior.nestedScrollConnection,
                scrollToBottomTrigger = scrollToBottomTrigger,
                onUseCommand = { command, checkAdbBackStack ->
                    if (checkAdbBackStack) {
                        val previousRoute = navController.previousBackStackEntry?.destination?.route
                        val isPreviousShell =
                            previousRoute?.contains("AdbScreen") == true ||
                                previousRoute?.contains("FastbootScreen") == true
                        if (isPreviousShell) {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set("suggestedCommand", command)
                            navController.popBackStack()
                        } else {
                            SharedTextHolder.text = command
                            navController.navigate(NavRoutes.LocalAdbScreen)
                        }
                    } else {
                        val previousRoute = navController.previousBackStackEntry?.destination
                        val isPrevRouteHomeScreen =
                            previousRoute?.hasRoute<NavRoutes.HomeScreen>() == true
                        if (isPrevRouteHomeScreen) {
                            SharedTextHolder.text = command
                            navController.navigate(NavRoutes.LocalAdbScreen)
                        } else {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set("suggestedCommand", command)
                            navController.popBackStack()
                        }
                    }
                },
            )
        }
    }

    selectedSessionForOptions?.let { session ->
        AiSessionOptionsBottomSheet(
            onDismiss = { selectedSessionForOptions = null },
            session = session,
            onPin = {
                viewModel.togglePinSession(session)
                selectedSessionForOptions = null
            },
            onRename = {
                showRenameDialogForSession = session
                selectedSessionForOptions = null
            },
            onDelete = {
                viewModel.deleteSession(session.id)
                selectedSessionForOptions = null
            }
        )
    }

    showRenameDialogForSession?.let { session ->
        RenameAiSessionDialog(
            onDismiss = { showRenameDialogForSession = null },
            onConfirm = { newTitle ->
                viewModel.renameSession(session.id, newTitle)
                showRenameDialogForSession = null
            },
            session = session
        )
    }

    val aiAccessPrompt by viewModel.aiAccessPrompt.collectAsState()
    AiAccessPromptHost(
        status = aiAccessPrompt,
        onDismiss = viewModel::dismissAiAccessPrompt,
        onAddApiKey = {
            viewModel.dismissAiAccessPrompt()
            navController.navigate(NavRoutes.CloudModelsScreen)
        }
    )

    if (showProviderDialog) {
        ActiveProviderDialog(
            providers = activeProviderViewModel.providers,
            selected = providerDialogState.selected,
            errorMessage = providerDialogState.error,
            onSelect = activeProviderViewModel::select,
            onConfirm = {
                activeProviderViewModel.confirm { showProviderDialog = false }
            },
            onDismiss = { showProviderDialog = false },
        )
    }
}

@Composable
private fun ChatTranscriptPane(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    viewModel: AiChatViewModel,
    scrollConnection: NestedScrollConnection,
    scrollToBottomTrigger: Int,
    onUseCommand: (command: String, checkAdbBackStack: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val uiItems by viewModel.uiItems.collectAsState()
    val currentSessionId by remember(viewModel) {
        viewModel.uiState.map { it.currentSessionId }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val listState = rememberLazyListState()
    val followBottomState = remember { mutableStateOf(true) }
    var expandedTurnOverrides by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    TranscriptAutoScrollEffect(
        listState = listState,
        uiItems = uiItems,
        currentSessionId = currentSessionId,
        scrollToBottomTrigger = scrollToBottomTrigger,
        bottomPaddingDpValue = contentPadding.calculateBottomPadding().value,
        followBottomState = followBottomState,
    )

    LazyColumn(
        state = listState,
        modifier = modifier
            .nestedScroll(scrollConnection)
            .padding(horizontal = 15.dp),
        contentPadding = contentPadding,
        reverseLayout = false,
    ) {
        if (uiItems.isEmpty()) {
            item(key = "welcome_ui") {
                NewChatWelcomeUI(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(horizontal = 24.dp)
                )
            }
        } else {
            item(key = "top_spacer") {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )
            }

            items(
                count = uiItems.size,
                key = { uiItems[it].id },
                contentType = { uiItems[it]::class },
            ) { index ->
                when (val item = uiItems[index]) {
                    is ChatUiItem.UserMessage -> {
                        UserMessageBubble(
                            item = item,
                            onRetry = {
                                followBottomState.value = true
                                viewModel.retryPrompt(item.id, item.content)
                            },
                            onUseCommand = { cmd -> onUseCommand(cmd, false) },
                        )
                    }

                    is ChatUiItem.AgentTurn -> {
                        AgentThinkingBlock(
                            turn = item,
                            isExpandedOverride = expandedTurnOverrides[item.turnId],
                            onToggleExpand = { expanded ->
                                if (expanded) {
                                    followBottomState.value = false
                                }
                                expandedTurnOverrides =
                                    expandedTurnOverrides + (item.turnId to expanded)
                            },
                        )
                    }

                    is ChatUiItem.ModelMessage -> {
                        ModelMessageBlock(
                            item = item,
                            onUseCommand = { cmd -> onUseCommand(cmd, true) },
                            onCopy = { ClipboardUtils.copyToClipboard(item.content, context) },
                            onRetry = {
                                val promptText = uiItems
                                    .subList(0, index)
                                    .lastOrNull { it is ChatUiItem.UserMessage }
                                    ?.let { (it as ChatUiItem.UserMessage).content }
                                if (promptText != null) {
                                    followBottomState.value = true
                                    viewModel.sendMessage(promptText)
                                }
                            },
                        )
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                )
            }
        }
    }
}

@Composable
private fun TranscriptAutoScrollEffect(
    listState: LazyListState,
    uiItems: List<ChatUiItem>,
    currentSessionId: String?,
    scrollToBottomTrigger: Int,
    bottomPaddingDpValue: Float,
    followBottomState: MutableState<Boolean>,
) {
    val firstItemId = uiItems.firstOrNull()?.id
    LaunchedEffect(currentSessionId, firstItemId) {
        followBottomState.value = true
        if (uiItems.isNotEmpty()) {
            listState.scrollToItem(uiItems.size + 1)
        }
    }

    LaunchedEffect(scrollToBottomTrigger) {
        if (scrollToBottomTrigger > 0) {
            followBottomState.value = true
            if (uiItems.isNotEmpty()) {
                listState.scrollToItem(uiItems.size + 1)
            }
        }
    }

    LaunchedEffect(listState, bottomPaddingDpValue) {
        snapshotFlow {
            listOf(
                listState.isScrollInProgress,
                listState.canScrollForward,
                followBottomState.value,
                listState.layoutInfo.totalItemsCount,
            )
        }.collect {
            syncTranscriptScrollPosition(
                listState = listState,
                followBottomState = followBottomState,
            )
        }
    }
}

private suspend fun syncTranscriptScrollPosition(
    listState: LazyListState,
    followBottomState: MutableState<Boolean>,
) {
    val totalItems = listState.layoutInfo.totalItemsCount
    if (listState.isScrollInProgress) {
        followBottomState.value = !listState.canScrollForward
        return
    }
    if (followBottomState.value && listState.canScrollForward && totalItems > 0) {
        listState.scrollToItem(totalItems - 1)
    }
}

@Composable
private fun UserMessageBubble(
    item: ChatUiItem.UserMessage,
    onRetry: () -> Unit,
    onUseCommand: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, top = 12.dp, bottom = 12.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                MarkdownMessageContent(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    content = item.content,
                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onUseCommand = onUseCommand,
                )
            }

            if (item.isOrphaned) {
                IconButton(onClick = withHaptic { onRetry() }) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Retry",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelMessageBlock(
    item: ChatUiItem.ModelMessage,
    onUseCommand: (String) -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
) {
    val displayContent = rememberSmoothStreamingText(
        targetText = item.content,
        isStreaming = item.isStreaming,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column {
            MarkdownMessageContent(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                content = displayContent,
                textColor = MaterialTheme.colorScheme.onSurface,
                isStreaming = item.isStreaming,
                onUseCommand = onUseCommand,
            )

            if (!item.isStreaming) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    IconButton(onClick = withHaptic { onCopy() }) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copy",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = withHaptic { onRetry() }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Retry",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposerDock(
    uiState: AiChatUiState,
    viewModel: AiChatViewModel,
    hasMessages: Boolean,
    onScrollToBottom: () -> Unit,
) {
    val context = LocalContext.current
    var promptInputText by remember { mutableStateOf(TextFieldValue("")) }

    Column(
        modifier = Modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 30.dp)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!hasMessages && !isKeyboardVisible().value) {
            NewChatPromptSuggestions(
                onClickPrompt = { prompt ->
                    viewModel.sendMessage(prompt)
                    onScrollToBottom()
                }
            )
        }

        if (uiState.runningTasks.isNotEmpty() || uiState.permissionPrompt != null) {
            CustomCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (uiState.runningTasks.isNotEmpty()) {
                        uiState.runningTasks.forEach { task ->
                            RunningTasks(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                taskName = task.name,
                                onClickStop = withHaptic {
                                    viewModel.cancelRunningTask(task.taskId)
                                },
                            )
                        }
                    }

                    uiState.permissionPrompt?.let { prompt ->
                        if (uiState.runningTasks.isNotEmpty()) {
                            HorizontalDivider()
                        }
                        PermissionPromptCard(
                            modifier = Modifier.padding(10.dp),
                            prompt = prompt,
                        )
                    }
                }
            }
        }

        PromptInputField(
            modifier = Modifier.fillMaxWidth(),
            isGenerating = uiState.isGenerating,
            thinkingLevel = uiState.thinkingLevel,
            onThinkingLevelChange = viewModel::onThinkingLevelSelected,
            onClickTrailingButton = withHaptic {
                if (uiState.isGenerating) {
                    viewModel.stopGeneration()
                } else if (promptInputText.text.isNotBlank()) {
                    hideKeyboard(context)
                    viewModel.sendMessage(promptInputText.text)
                    promptInputText = TextFieldValue("")
                    onScrollToBottom()
                }
            },
            value = promptInputText,
            onValueChange = { promptInputText = it },
        )
    }
}

@Composable
private fun ActiveProviderTopBarSubtitle(
    provider: LlmProvider?,
    onClick: () -> Unit,
) {
    val providerLabel = provider?.displayName ?: stringResource(R.string.none)
    val tint = if (provider != null) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                onClickLabel = stringResource(R.string.tap_to_switch_provider),
                onClick = onClick,
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_cloud_model),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = tint,
        )
        Text(
            text = providerLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = Icons.Rounded.ArrowDropDown,
            contentDescription = stringResource(R.string.tap_to_switch_provider),
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
