@file:Suppress("UnusedPrivateMember")

package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.preview

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground.BrandingTakeoverClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground.MascotPlaygroundGround
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground.WaddleStepLoopClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell.ShellMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotDefaults
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneFrame
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.AdbMascotShapes
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.BrandIntroShapes
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.ShellMascotShapes
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.appBrandingNoPadding

private val ShellPreviewLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF2E6F54),
    onPrimary = Color(0xFFECFBF3),
    primaryContainer = Color(0xFFD4EBDD),
    onPrimaryContainer = Color(0xFF0A2E20),
    tertiary = Color(0xFF2F6378),
    surface = Color(0xFFF6FBF7),
)

private val ShellPreviewDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF91D6B6),
    onPrimary = Color(0xFF0A3826),
    primaryContainer = Color(0xFF1A4F3A),
    onPrimaryContainer = Color(0xFFC1F2DA),
    tertiary = Color(0xFFA3CFE2),
    surface = Color(0xFF101512),
)

@Composable
private fun ShellClipPreviewCard(
    clip: ShellMascotClip,
    label: String,
    progress: Float,
    isDark: Boolean,
) {
    MaterialTheme(colorScheme = if (isDark) ShellPreviewDarkScheme else ShellPreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = isDark)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(10.dp),
            ) {
                Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                    MascotPlaygroundGround(
                        widthFractionProvider = { 0.86f },
                        centerFractionProvider = { 0.5f },
                        surfaceTopYFraction = 0.8f,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MascotSceneFrame(
                        scene = clip.scene,
                        shapes = ShellMascotShapes.all,
                        palette = palette,
                        progress = progress,
                        modifier = Modifier.size(116.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun IntroBeatPreviewCard(
    label: String,
    frame: Int,
    widthFraction: Float,
    isDark: Boolean,
) {
    MaterialTheme(colorScheme = if (isDark) ShellPreviewDarkScheme else ShellPreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = isDark)
        val progress = frame.toFloat() / BrandingTakeoverClip.frameCount.toFloat()
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(10.dp),
            ) {
                Box(modifier = Modifier.size(width = 320.dp, height = 80.dp)) {
                    MascotPlaygroundGround(
                        widthFractionProvider = { widthFraction },
                        centerFractionProvider = { 0.5f },
                        surfaceTopYFraction = 0.78f,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MascotSceneFrame(
                        scene = BrandingTakeoverClip,
                        shapes = BrandIntroShapes.all,
                        palette = palette,
                        progress = progress,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(name = "Shell Pack Gallery (Light)", widthDp = 760, heightDp = 560, showBackground = true)
@Composable
private fun PreviewShellMascotGalleryLight() {
    val entries = listOf(
        Triple(ShellMascotClip.TypingEnter, "Typing Enter", 0.55f),
        Triple(ShellMascotClip.TypingHold, "Typing Hold", 0.5f),
        Triple(ShellMascotClip.TypingStroke, "Typing Stroke", 0.3f),
        Triple(ShellMascotClip.TypingExit, "Typing Exit", 0.5f),
        Triple(ShellMascotClip.AnalyseShock, "Analyse Shock", 0.4f),
        Triple(ShellMascotClip.DangerPeek, "Danger Peek", 0.45f),
        Triple(ShellMascotClip.RunningWork, "Running Gears", 0.35f),
        Triple(ShellMascotClip.SuccessNod, "Success Nod", 0.45f),
        Triple(ShellMascotClip.ErrorOops, "Error Oops", 0.45f),
        Triple(ShellMascotClip.Aborted, "Aborted", 0.45f),
        Triple(ShellMascotClip.SignalSearching, "Signal Search", 0.45f),
    )
    Surface(color = ShellPreviewLightScheme.surface) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp),
        ) {
            for ((clip, label, progress) in entries) {
                ShellClipPreviewCard(
                    clip = clip,
                    label = label,
                    progress = progress,
                    isDark = false
                )
            }
        }
    }
}

@Preview(name = "Shell Pack Key Clips (Dark)", widthDp = 620, heightDp = 240, showBackground = true)
@Composable
private fun PreviewShellMascotGalleryDark() {
    val entries = listOf(
        Triple(ShellMascotClip.AnalyseShock, "Shock", 0.4f),
        Triple(ShellMascotClip.TypingStroke, "Typing", 0.3f),
        Triple(ShellMascotClip.RunningWork, "Running", 0.35f),
        Triple(ShellMascotClip.DangerPeek, "Danger", 0.45f),
    )
    Surface(color = ShellPreviewDarkScheme.surface) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp),
        ) {
            for ((clip, label, progress) in entries) {
                ShellClipPreviewCard(clip = clip, label = label, progress = progress, isDark = true)
            }
        }
    }
}

@Preview(
    name = "Branding Takeover Beats (Light)",
    widthDp = 360,
    heightDp = 520,
    showBackground = true
)
@Composable
private fun PreviewBrandingTakeoverBeats() {
    Surface(color = ShellPreviewLightScheme.surface) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            IntroBeatPreviewCard(
                label = "f0 — Untouched aShellYou",
                frame = 0,
                widthFraction = 0f,
                isDark = false
            )
            IntroBeatPreviewCard(
                label = "f62 — Cannonball",
                frame = 62,
                widthFraction = 0.96f,
                isDark = false
            )
            IntroBeatPreviewCard(
                label = "f209 — Body slam",
                frame = 209,
                widthFraction = 0.96f,
                isDark = false
            )
            IntroBeatPreviewCard(
                label = "f246 — Happy wave",
                frame = 246,
                widthFraction = 0.96f,
                isDark = false
            )
        }
    }
}

@Preview(name = "Elastic Pill Ledge (Snug)", showBackground = true)
@Composable
private fun PreviewMascotPlaygroundGroundSnug() {
    MaterialTheme(colorScheme = ShellPreviewLightScheme) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Box(
                modifier = Modifier
                    .width(260.dp)
                    .height(48.dp)
                    .padding(horizontal = 12.dp),
            ) {
                MascotPlaygroundGround(
                    widthFractionProvider = { 0.46f },
                    centerFractionProvider = { 0.23f },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Preview(
    name = "Post-Intro 1.45x Scale in 48dp Bar",
    widthDp = 360,
    heightDp = 340,
    showBackground = true
)
@Composable
private fun PreviewShellPostIntroScaledRow() {
    MaterialTheme(colorScheme = ShellPreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = false)
        val density = LocalDensity.current
        val cases = listOf(
            Triple(ShellMascotClip.TypingStroke, "Typing 1.45x", 0.3f),
            Triple(ShellMascotClip.RunningWork, "Running 1.45x", 0.35f),
            Triple(ShellMascotClip.AnalyseShock, "Shock 1.45x", 0.4f),
            Triple(ShellMascotClip.SuccessNod, "Success 1.45x", 0.45f),
        )
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                verticalArrangement = Arrangement.spacedBy(30.dp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
            ) {
                for ((clip, label, progress) in cases) {
                    val groundTopDp = 41.40f
                    val groundTopFrac = groundTopDp / 48f
                    val mascotSizeDp = 62.5f
                    val topOffsetDp = groundTopDp - mascotSizeDp * 0.795f
                    val centerPx = with(density) { 58.125.dp.toPx() }
                    val sizePx = with(density) { mascotSizeDp.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        MascotPlaygroundGround(
                            widthFractionProvider = { 0.35f },
                            centerFractionProvider = { 58.125f / 320f },
                            surfaceTopYFraction = groundTopFrac,
                            modifier = Modifier.fillMaxSize(),
                        )
                        MascotSceneFrame(
                            scene = clip.scene,
                            shapes = ShellMascotShapes.all,
                            palette = palette,
                            progress = progress,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .graphicsLayer {
                                    translationX = centerPx - sizePx * 0.5f
                                    translationY = topOffsetDp.dp.toPx()
                                    scaleX = 1.45f
                                    scaleY = 1.45f
                                    transformOrigin = TransformOrigin(0.5f, 0.795f)
                                }
                                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                                .size(mascotSizeDp.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }
        }
    }
}

@Preview(
    name = "Branding Exact Overlay vs Static",
    widthDp = 360,
    heightDp = 240,
    showBackground = true
)
@Composable
private fun PreviewBrandingExactOverlay() {
    MaterialTheme(colorScheme = ShellPreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = false)
        val offsetY = 5.5f - (186f - 35.74f * 3.2f) / 3.2f
        val offsetX = -42f / 3.2f
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Image(
                        imageVector = DynamicColorImageVectors.appBrandingNoPadding(),
                        contentDescription = null,
                    )
                }
                Box(modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)) {
                    MascotSceneFrame(
                        scene = BrandingTakeoverClip,
                        shapes = BrandIntroShapes.all,
                        palette = palette,
                        progress = 0f,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                translationX = offsetX.dp.toPx()
                                translationY = offsetY.dp.toPx()
                            }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                            .size(width = 300.dp, height = 75.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    MascotSceneFrame(
                        scene = BrandingTakeoverClip,
                        shapes = BrandIntroShapes.all,
                        palette = palette,
                        progress = 0f,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                translationX = offsetX.dp.toPx()
                                translationY = offsetY.dp.toPx()
                            }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                            .size(width = 300.dp, height = 75.dp),
                    )
                    Image(
                        imageVector = DynamicColorImageVectors.appBrandingNoPadding(),
                        contentDescription = null,
                        modifier = Modifier.alpha(0.35f),
                    )
                }
            }
        }
    }
}

@Preview(
    name = "48dp Shell Row Ground Alignment",
    widthDp = 360,
    heightDp = 320,
    showBackground = true
)
@Composable
private fun PreviewShellRowGroundAlignment() {
    MaterialTheme(colorScheme = ShellPreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = false)
        val density = LocalDensity.current
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                verticalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 32.dp),
            ) {
                BoxWithConstraints(modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)) {
                    val stageWidth = maxWidth.coerceAtMost(360.dp)
                    val stageHeight = stageWidth * (240f / 960f)
                    val stageOffsetDp = 48f * 0.84f - stageHeight.value * 0.777f
                    MascotPlaygroundGround(
                        widthFractionProvider = { 0.96f },
                        centerFractionProvider = { 0.5f },
                        surfaceTopYFraction = 0.84f,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MascotSceneFrame(
                        scene = BrandingTakeoverClip,
                        shapes = BrandIntroShapes.all,
                        palette = palette,
                        progress = 263f / BrandingTakeoverClip.frameCount.toFloat(),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer { translationY = stageOffsetDp.dp.toPx() }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                            .size(width = stageWidth, height = stageHeight),
                    )
                }
                BoxWithConstraints(modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)) {
                    val stageWidth = maxWidth.coerceAtMost(360.dp)
                    val mascotSize = stageWidth * (200f / 960f)
                    val homeCenterFrac = (stageWidth.value * (228f / 960f)) / maxWidth.value
                    val topOffsetDp = 48f * 0.84f - mascotSize.value * 0.795f
                    val centerPx = with(density) { (stageWidth * (228f / 960f)).toPx() }
                    val sizePx = with(density) { mascotSize.toPx() }
                    MascotPlaygroundGround(
                        widthFractionProvider = { 0.36f },
                        centerFractionProvider = { homeCenterFrac },
                        surfaceTopYFraction = 0.84f,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MascotSceneFrame(
                        scene = AdbMascotClip.IdleBreathe.scene,
                        shapes = AdbMascotShapes.all,
                        palette = palette,
                        progress = 0f,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                translationX = centerPx - sizePx * 0.5f
                                translationY = topOffsetDp.dp.toPx()
                            }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                            .size(mascotSize),
                    )
                }
                BoxWithConstraints(modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)) {
                    val stageWidth = maxWidth.coerceAtMost(360.dp)
                    val stageHeight = stageWidth * (240f / 960f)
                    val topOffsetDp = 48f * 0.84f - stageHeight.value * 0.777f
                    val centerPx = with(density) { (stageWidth * (228f / 960f)).toPx() }
                    val homeCenterFrac = (stageWidth.value * (228f / 960f)) / maxWidth.value
                    val widthPx = with(density) { stageWidth.toPx() }
                    MascotPlaygroundGround(
                        widthFractionProvider = { 0.36f },
                        centerFractionProvider = { homeCenterFrac },
                        surfaceTopYFraction = 0.84f,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MascotSceneFrame(
                        scene = WaddleStepLoopClip,
                        shapes = BrandIntroShapes.all,
                        palette = palette,
                        progress = 0.25f,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                translationX = centerPx - widthPx * 0.5f
                                translationY = topOffsetDp.dp.toPx()
                            }
                            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                            .size(width = stageWidth, height = stageHeight),
                    )
                }
            }
        }
    }
}
