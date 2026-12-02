package `in`.hridayan.ashell.commandexamples.presentation.screens

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import `in`.hridayan.ashell.commandexamples.presentation.component.bottomsheet.AddCommandBottomSheet
import `in`.hridayan.ashell.commandexamples.presentation.component.bottomsheet.CommandsFilterBottomSheet
import `in`.hridayan.ashell.commandexamples.presentation.component.bottomsheet.EditCommandBottomSheet
import `in`.hridayan.ashell.commandexamples.presentation.component.card.CommandExampleCard
import `in`.hridayan.ashell.commandexamples.presentation.component.dialog.CommandExamplesDialogKey
import `in`.hridayan.ashell.commandexamples.presentation.component.dialog.CommandsSortDialog
import `in`.hridayan.ashell.commandexamples.presentation.component.dialog.LoadDefaultCommandsDialog
import `in`.hridayan.ashell.commandexamples.presentation.viewmodel.CommandExamplesViewModel
import `in`.hridayan.ashell.core.common.LocalDialogManager
import `in`.hridayan.ashell.core.common.LocalWeakHaptic
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.navigation.navigateBack
import `in`.hridayan.ashell.core.presentation.components.ai.AiAnalysisBottomSheet
import `in`.hridayan.ashell.core.presentation.components.appbar.TopAppBarLarge
import `in`.hridayan.ashell.core.presentation.components.card.IconWithTextCard
import `in`.hridayan.ashell.core.presentation.components.dialog.AiAccessPromptHost
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.search.CustomSearchBar
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.noSearchResult
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.model.AiAnalysisUiState
import `in`.hridayan.ashell.core.presentation.theme.AshellYouAnimationSpecs
import `in`.hridayan.ashell.core.presentation.utils.isKeyboardVisible
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.showToast
import kotlinx.coroutines.launch

@SuppressLint("RememberInComposition")
@Composable
fun CommandExamplesScreen(
    viewModel: CommandExamplesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val weakHaptic = LocalWeakHaptic.current
    val focusManager = LocalFocusManager.current
    val navController = LocalNavController.current

    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }
    val dialogManager = LocalDialogManager.current
    val focusRequester = FocusRequester()
    val sortType = LocalSettings.current[SettingsKeys.CommandSortType]
    val commands by viewModel.searchedCommands.collectAsState()
    val filteredLabels by viewModel.filteredLabels.collectAsState()
    val states by viewModel.states.collectAsState()
    val aiAnalysisState by viewModel.aiAnalysisState.collectAsState()
    val hasActiveAiProviderKey by viewModel.hasActiveAiProviderKey.collectAsState()
    val isKeyboardVisible = isKeyboardVisible()
    val isNewCommandsAvailable = LocalSettings.current[SettingsKeys.NewCommandsAvailable]

    var showFilterCommandBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showAiAnalysisSheet by rememberSaveable { mutableStateOf(false) }
    var showAddCommandBottomSheet by rememberSaveable { mutableStateOf(false) }
    var editingCommandId by rememberSaveable { mutableStateOf<Int?>(null) }

    val showNoResultsUi =
        (states.search.textFieldValue.text.isNotEmpty() || filteredLabels.isNotEmpty()) && commands.isEmpty()
    val showLoadNewCommandsUi =
        states.search.textFieldValue.text.isEmpty() && isNewCommandsAvailable

    val addOptions = listOf(
        stringResource(R.string.load_predefined_commands) to {
            dialogManager.show(CommandExamplesDialogKey.LoadDefaultCommands)
            viewModel.loadDefaultCommands()
        },
        stringResource(R.string.add_new_item) to {
            viewModel.clearInputFields()
            showAddCommandBottomSheet = true
        }
    )

    val dimAlpha by animateFloatAsState(
        targetValue = if (fabMenuExpanded) 0.5f else 0f,
        animationSpec = tween(durationMillis = 500, easing = LinearOutSlowInEasing),
        label = "DimAlphaAnimation"
    )

    LaunchedEffect(sortType) {
        viewModel.setSortType(sortType)
    }

    LaunchedEffect(aiAnalysisState) {
        if (aiAnalysisState is AiAnalysisUiState.Error) {
            val message = (aiAnalysisState as AiAnalysisUiState.Error).message
            showToast(context, message)
            showAiAnalysisSheet = false
        }
    }

    BackHandler(fabMenuExpanded) { fabMenuExpanded = false }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBarLarge(
                    topBarTitle = stringResource(id = R.string.commands),
                    scrollBehavior = scrollBehavior,
                    onBackClick = {
                        navController.navigateBack()
                    }
                )
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 15.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    state = listState,
                    contentPadding = innerPadding,
                ) {
                    item {
                        AnimatedVisibility(
                            visible = showLoadNewCommandsUi
                        ) {
                            NewCommandsAvailableCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 15.dp, end = 15.dp, bottom = 10.dp),
                                onClickLoadButton = {
                                    dialogManager.show(CommandExamplesDialogKey.LoadDefaultCommands)
                                    viewModel.loadDefaultCommands()
                                    viewModel.dismissNewCommandsAvailable()
                                }
                            )
                        }
                    }

                    item {
                        CommandsSearchBar(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp),
                            value = states.search.textFieldValue,
                            onValueChange = { viewModel.onSearchQueryChange(it) },
                            isQueryEmpty = states.search.textFieldValue.text.isEmpty(),
                            onClickClear = withHaptic {
                                viewModel.onSearchQueryChange(TextFieldValue(""))
                                focusManager.clearFocus()
                            },
                            onClickFilter = withHaptic {
                                showFilterCommandBottomSheet = true
                            },
                            onClickSort = withHaptic {
                                dialogManager.show(CommandExamplesDialogKey.SortCommands)
                            }
                        )
                    }

                    items(commands.size, key = { index -> commands[index].id }) { index ->

                        val entity = commands[index]

                        CommandExampleCard(
                            modifier = Modifier.animateItem(),
                            id = entity.id,
                            command = entity.command,
                            description = entity.description,
                            isFavourite = entity.isFavourite,
                            labels = entity.labels,
                            onUseCommand = {
                                navController.previousBackStackEntry
                                    ?.savedStateHandle
                                    ?.set("suggestedCommand", entity.command)
                                navController.popBackStack()

                                viewModel.incrementUseCount(entity.id)
                            },
                            onEdit = {
                                coroutineScope.launch {
                                    viewModel.setFieldsForEdit(id = entity.id)
                                    editingCommandId = entity.id
                                }
                            },
                            onDelete = {
                                viewModel.deleteCommand(entity.id, it)
                            },
                            onAnalyzeCommand = {
                                viewModel.analyzeCommand(
                                    command = entity.command,
                                    onAnalyseStart = { showAiAnalysisSheet = true })
                            }
                        )
                    }

                    item {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(25.dp)
                        )
                    }
                }

                if (showNoResultsUi) {
                    NoSearchResultUi(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp)
                            .align(Alignment.Center)
                    )
                }
            }
        }

        if (dimAlpha > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = Color.Black.copy(alpha = dimAlpha))
                    .clickable(
                        enabled = fabMenuExpanded,
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {
                            fabMenuExpanded = false
                        }
                    )
            )
        }

        FloatingActionButtonMenu(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                )
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            expanded = fabMenuExpanded,
            button = {
                ToggleFloatingActionButton(
                    modifier = Modifier
                        .semantics {
                            traversalIndex = -1f
                            stateDescription =
                                if (fabMenuExpanded) "Expanded" else "Collapsed"
                            contentDescription = "Toggle menu"
                        }
                        .animateFloatingActionButton(
                            visible = !isKeyboardVisible.value,
                            alignment = Alignment.BottomEnd,
                            scaleAnimationSpec = AshellYouAnimationSpecs.springFloat
                        )
                        .focusRequester(focusRequester),
                    checked = fabMenuExpanded,
                    containerColor = ToggleFloatingActionButtonDefaults.containerColor(
                        initialColor = MaterialTheme.colorScheme.tertiaryContainer,
                        finalColor = MaterialTheme.colorScheme.tertiary
                    ),
                    onCheckedChange = {
                        weakHaptic()
                        fabMenuExpanded = !fabMenuExpanded
                    }
                ) {
                    val imageVector by remember {
                        derivedStateOf {
                            if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add
                        }
                    }

                    Icon(
                        painter = rememberVectorPainter(imageVector),
                        contentDescription = null,
                        modifier = Modifier.animateIcon(
                            checkedProgress = { checkedProgress },
                            color = ToggleFloatingActionButtonDefaults.iconColor(
                                initialColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                finalColor = MaterialTheme.colorScheme.onTertiary
                            )
                        )
                    )
                }
            }
        ) {
            addOptions.forEachIndexed { i, option ->

                FloatingActionButtonMenuItem(
                    onClick = {
                        weakHaptic()
                        fabMenuExpanded = false
                        option.second()
                    },
                    text = { AutoResizeableText(option.first) },
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    icon = { }
                )
            }
        }
    }

    if (showFilterCommandBottomSheet) {
        CommandsFilterBottomSheet(onDismiss = {
            showFilterCommandBottomSheet = false
        })
    }

    if (showAddCommandBottomSheet) {
        AddCommandBottomSheet(onDismiss = {
            showAddCommandBottomSheet = false
        })
    }

    editingCommandId?.let { id ->
        EditCommandBottomSheet(
            id = id,
            onDismiss = {
                editingCommandId = null
            }
        )
    }

    if (showAiAnalysisSheet && hasActiveAiProviderKey) {
        AiAnalysisBottomSheet(
            uiState = aiAnalysisState,
            onDismiss = {
                showAiAnalysisSheet = false
            },
            onApplyCorrection = { correction ->
                navController.previousBackStackEntry
                    ?.savedStateHandle
                    ?.set("suggestedCommand", correction.suggestedCommand)
                navController.popBackStack()
            },
            onTryExample = {
                // Not applicable here, just close
                showAiAnalysisSheet = false
            },
            onRetry = {
                // Handled in viewmodel or UI
            },
        )
    }

    when (dialogManager.activeDialog) {
        CommandExamplesDialogKey.LoadDefaultCommands -> LoadDefaultCommandsDialog(
            onDismiss = { dialogManager.dismiss() }
        )

        CommandExamplesDialogKey.SortCommands -> CommandsSortDialog(onDismiss = { dialogManager.dismiss() })
        else -> dialogManager.dismiss()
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
private fun NewCommandsAvailableCard(
    modifier: Modifier = Modifier,
    onClickLoadButton: () -> Unit = {}
) {
    IconWithTextCard(
        modifier = modifier,
        text = stringResource(R.string.new_commands_available_msg),
        icon = painterResource(R.drawable.ic_help),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        content = {
            Button(
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                ),
                onClick = withHaptic {
                    onClickLoadButton()
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(10.dp))
                AutoResizeableText(
                    text = stringResource(R.string.load),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

@Composable
private fun CommandsSearchBar(
    modifier: Modifier = Modifier,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    isQueryEmpty: Boolean,
    onClickClear: () -> Unit,
    onClickFilter: () -> Unit,
    onClickSort: () -> Unit
) {
    CustomSearchBar(
        modifier = modifier,
        value = value,
        onValueChange = { onValueChange(it) },
        hint = stringResource(R.string.search_commands_here),
        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Ascii),
        trailingIcon = {
            if (isQueryEmpty) {
                IconButton(onClick = onClickFilter) {
                    Icon(
                        painter = painterResource(R.drawable.ic_filter_alt),
                        contentDescription = null,
                    )
                }
                IconButton(onClick = onClickSort) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_sort),
                        contentDescription = null,
                    )
                }
            } else {
                IconButton(onClick = onClickClear) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_clear),
                        contentDescription = null,
                    )
                }
            }
        }
    )
}
