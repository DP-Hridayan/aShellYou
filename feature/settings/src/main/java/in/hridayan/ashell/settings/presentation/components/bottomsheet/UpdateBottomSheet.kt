@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.settings.presentation.components.bottomsheet

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import `in`.hridayan.ashell.core.common.constants.UrlConst
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.presentation.components.buttongroup.OverflowButtonGroup
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.haptic.scrollBottomHaptic
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.components.text.BulletPointsTextLayout
import `in`.hridayan.ashell.core.presentation.model.ButtonConfigDefaults
import `in`.hridayan.ashell.core.presentation.model.ButtonGroupItem
import `in`.hridayan.ashell.core.presentation.model.ButtonType
import `in`.hridayan.ashell.core.presentation.theme.CardCornerShape
import `in`.hridayan.ashell.core.presentation.theme.CustomCardShape
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.installApk
import `in`.hridayan.ashell.core.utils.openUrl
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.core.utils.splitStringToLines
import `in`.hridayan.ashell.settings.domain.model.DownloadState
import `in`.hridayan.ashell.settings.presentation.page.autoupdate.viewmodel.AutoUpdateViewModel
import java.io.File

private const val DEBUG_VERSION_SUFFIX = "-debug"
private const val VERSION_RANGE_SEPARATOR = "..."

internal data class UpdateCompareInfo(
    val displayText: String,
    val url: String
)

internal fun buildUpdateCompareInfo(
    currentVersion: String?,
    latestVersion: String
): UpdateCompareInfo {
    val sanitizedCurrent = currentVersion?.trim()?.removeSuffix(DEBUG_VERSION_SUFFIX).orEmpty()
    val sanitizedLatest = latestVersion.trim()

    return when {
        sanitizedCurrent.isNotEmpty() && sanitizedLatest.isNotEmpty() -> {
            val range = "$sanitizedCurrent$VERSION_RANGE_SEPARATOR$sanitizedLatest"
            UpdateCompareInfo(
                displayText = range,
                url = "${UrlConst.URL_GITHUB_REPO}/compare/$range"
            )
        }

        sanitizedLatest.isNotEmpty() -> UpdateCompareInfo(
            displayText = sanitizedLatest,
            url = "${UrlConst.URL_GITHUB_REPO}/releases/tag/$sanitizedLatest"
        )

        sanitizedCurrent.isNotEmpty() -> UpdateCompareInfo(
            displayText = sanitizedCurrent,
            url = "${UrlConst.URL_GITHUB_REPO}/releases/tag/$sanitizedCurrent"
        )

        else -> UpdateCompareInfo(
            displayText = "",
            url = UrlConst.URL_GITHUB_RELEASES
        )
    }
}

@Composable
fun UpdateBottomSheet(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    latestVersion: String = "",
    apkUrl: String = "",
    downloadSize: Long? = null,
    body: String = "",
    viewModel: AutoUpdateViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val activity = context as? Activity
    val isDirectDownloadEnabled = LocalSettings.current[SettingsKeys.EnableDirectDownload]

    val downloadState by viewModel.downloadState.collectAsState()
    val apkName = "update.apk"
    val apkFile = remember { File(context.getExternalFilesDir(null), apkName) }
    var pendingInstall by rememberSaveable { mutableStateOf(false) }
    var permissionPromptShown by rememberSaveable { mutableStateOf(false) }
    var showDownloadButton by rememberSaveable { mutableStateOf(true) }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val canInstall =
            context.packageManager.canRequestPackageInstalls()

        if (canInstall && pendingInstall) {
            activity?.installApk(apkFile)
            pendingInstall = false
        }
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    val changelogsVerticalScrollState = rememberScrollState()

    LaunchedEffect(downloadState) {
        when (val state = downloadState) {
            is DownloadState.Success -> {
                showDownloadButton = true

                val file = state.file

                val canInstall = context.packageManager.canRequestPackageInstalls()

                if (canInstall) {
                    activity?.installApk(file)
                } else if (!permissionPromptShown) {
                    pendingInstall = true
                    permissionPromptShown = true
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri()
                    )
                    settingsLauncher.launch(intent)
                } else {
                    showToast(
                        context,
                        res.getString(R.string.unknown_sources_install_permission_not_granted),
                    )
                }
            }

            is DownloadState.Started -> {
                showDownloadButton = false
            }

            is DownloadState.Progress -> {
                showDownloadButton = false
            }

            is DownloadState.Cancelled -> {
                showDownloadButton = true
            }

            is DownloadState.Error -> {
                showDownloadButton = true
                showToast(context, state.message)
            }

            else -> Unit
        }
    }

    val currentProgress = when (downloadState) {
        is DownloadState.Progress -> (downloadState as DownloadState.Progress).percent
        else -> 0f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = currentProgress,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300)
    )

    val latestChangelogText = remember(body) { parseChangelog(body) }
    val currentVersionName = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    val compareInfo = remember(currentVersionName, latestVersion) {
        buildUpdateCompareInfo(
            currentVersion = currentVersionName,
            latestVersion = latestVersion
        )
    }

    ModalBottomSheet(
        modifier = modifier,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        dragHandle = null,
        onDismissRequest = {
            onDismiss()
            permissionPromptShown = false
        }
    ) {
        Text(
            modifier = Modifier.padding(20.dp),
            text = stringResource(R.string.update_available),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        FlowRow(
            modifier = Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoChip(
                text = stringResource(R.string.latest_version) + " : $latestVersion"
            )

            InfoChip(
                text = stringResource(R.string.current_version) + " : $currentVersionName",
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            )

            if (downloadSize != null && downloadSize > 0L) {
                val formattedSize = remember(downloadSize) {
                    Formatter.formatShortFileSize(context, downloadSize)
                }
                InfoChip(
                    text = stringResource(R.string.download_size) + " : $formattedSize",
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }

        if (latestChangelogText.isNotEmpty()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            )

            CustomCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                shape = CardCornerShape.FIRST_CARD,
                pressedScale = 1f
            ) {
                AutoResizeableText(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    text = stringResource(R.string.changelog),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )

            CustomCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                shape = CardCornerShape.LAST_CARD,
                pressedScale = 1f
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = responsiveHeight())
                            .scrollBottomHaptic()
                            .verticalScroll(changelogsVerticalScrollState)
                    ) {
                        BulletPointsTextLayout(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            textLines = splitStringToLines(latestChangelogText),
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            bulletColor = MaterialTheme.colorScheme.primary,
                            verticalArrangement = Arrangement.spacedBy(15.dp)
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = changelogsVerticalScrollState.canScrollBackward,
                        enter = androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.surfaceContainerHigh,
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = changelogsVerticalScrollState.canScrollForward,
                        enter = androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                    )
                                )
                        )
                    }
                }
            }
        }

        if (compareInfo.displayText.isNotEmpty()) {
            InfoChip(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
                text = compareInfo.displayText,
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.Underline,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                onClick = withHaptic {
                    openUrl(url = compareInfo.url, context = context)
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
        ) {
            when (downloadState) {
                is DownloadState.Started -> {
                    LoadingIndicator(
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                is DownloadState.Progress -> {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .align(Alignment.Center),
                        progress = { animatedProgress }
                    )
                }

                else -> {
                    AutoResizeableText(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .align(Alignment.CenterStart),
                        maxLines = 3,
                        text = stringResource(R.string.visit_repo_to_download),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        OverflowButtonGroup(
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            items = listOfNotNull(
                ButtonGroupItem(
                    buttonConfig = ButtonConfigDefaults.defaultConfig(type = ButtonType.OutlinedButton),
                    text = stringResource(R.string.cancel),
                    onClick = {
                        permissionPromptShown = false
                        if (showDownloadButton) {
                            onDismiss()
                        } else {
                            viewModel.cancelDownload()
                        }
                    }
                ),
                if (showDownloadButton) {
                    ButtonGroupItem(
                        text = stringResource(R.string.download),
                        onClick = {
                            if (isDirectDownloadEnabled) {
                                permissionPromptShown = false
                                viewModel.downloadApk(apkUrl, apkName)
                            } else {
                                openUrl(
                                    context = context,
                                    url = UrlConst.URL_GITHUB_REPO + "/releases/tag/$latestVersion"
                                )
                            }
                        }
                    )
                } else {
                    null
                }
            )
        )
    }
}

@Composable
private fun InfoChip(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    text: String,
    textStyle: TextStyle = MaterialTheme.typography.labelLargeEmphasized,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    textDecoration: TextDecoration? = null,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    )
) {
    CustomCard(
        modifier = modifier,
        shape = CustomCardShape(50),
        colors = colors,
        pressedCornerRadius = 8.dp,
        onClick = onClick
    ) {
        AutoResizeableText(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            text = text,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            textDecoration = textDecoration,
            style = textStyle,
        )
    }
}

private fun parseChangelog(body: String?): String {
    if (body.isNullOrBlank()) return ""

    val lines = body.lines()
    val changelogPoints = mutableListOf<String>()
    var insideChangelog = false

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.contains("### Changelog", ignoreCase = true)) {
            insideChangelog = true
            continue
        }

        if (insideChangelog) {
            // Stop if we hit another header or the Full Changelog link
            if (trimmed.startsWith("##") || trimmed.startsWith(
                    "**Full Changelog**",
                    ignoreCase = true
                )
            ) {
                break
            }

            if (trimmed.startsWith("*")) {
                changelogPoints.add(trimmed.removePrefix("*").trim())
            }
        }
    }

    return changelogPoints.joinToString("\n")
}

@Composable
private fun responsiveHeight(): Dp {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current

    val screenHeightDp = with(density) {
        windowInfo.containerSize.height.toDp()
    }

    return when {
        screenHeightDp < 640.dp -> 60.dp // small
        screenHeightDp < 840.dp -> 160.dp // medium
        else -> 300.dp // large
    }
}
