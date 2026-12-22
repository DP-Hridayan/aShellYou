package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.MascotConfig
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground.BrandingTakeoverClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground.MascotPlaygroundGround
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotDefaults
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotShape
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.TransitioningMascotScene
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.AdbMascotShapes
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.BrandIntroShapes
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.ShellMascotShapes
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val INTRO_HOLD_DELAY_MS = 3500L
private const val TYPING_BURST_TIMEOUT_MS = 700L
private const val IDLE_FLOURISH_DELAY_MS = 7000L
private const val INTRO_STAGE_WIDTH = 960f
private const val INTRO_STAGE_HEIGHT = 240f
private const val SHELL_STAGE_SIZE = 400f
private const val INTRO_MASCOT_SCALE = 0.5f
private const val INTRO_BRAND_SCALE = 3.2f
private const val INTRO_BRAND_X0 = 42f
private const val INTRO_BRAND_YBASE_SVG = 35.74f
private const val INTRO_BRAND_YBASE = 186f
private const val BRAND_HEIGHT_DP = 37f
private const val BAR_HEIGHT_DP = 48f
private const val BRAND_TOP_DP = (BAR_HEIGHT_DP - BRAND_HEIGHT_DP) * 0.5f
private const val INTRO_STAGE_WIDTH_DP = INTRO_STAGE_WIDTH / INTRO_BRAND_SCALE
private const val INTRO_STAGE_HEIGHT_DP = INTRO_STAGE_HEIGHT / INTRO_BRAND_SCALE
private const val INTRO_OFFSET_X_DP = -INTRO_BRAND_X0 / INTRO_BRAND_SCALE
private const val INTRO_OFFSET_Y_DP =
    BRAND_TOP_DP - (INTRO_BRAND_YBASE - INTRO_BRAND_YBASE_SVG * INTRO_BRAND_SCALE) / INTRO_BRAND_SCALE
private const val SHELL_MASCOT_SIZE_DP =
    INTRO_STAGE_WIDTH_DP * (INTRO_MASCOT_SCALE * SHELL_STAGE_SIZE / INTRO_STAGE_WIDTH)
private const val HOME_CENTER_X_DP = 228f / INTRO_BRAND_SCALE + INTRO_OFFSET_X_DP
private const val INTRO_GROUND_START_FRAME = 14f
private const val INTRO_GROUND_END_FRAME = 28f
private const val INTRO_SLAM_FRAME = 209f
private const val INTRO_BOUNCE_WINDOW = 14f
private const val INTRO_CANONBALL_FRAME = 62f
private const val INTRO_GROUND_PILL_RIGHT_DP = INTRO_STAGE_WIDTH_DP * 0.96f + INTRO_OFFSET_X_DP
private const val SNUG_PAD_MAX_DP = 112f
private const val SNUG_PAD_WIDTH_RATIO = 0.36f
private const val SNUG_PAD_MIN_MASCOT_RATIO = 1.35f
private const val ANALYSE_SLIDE_MS = 220
private const val INTRO_CLIP_VERTICAL_FACTOR = 2f
private const val INTRO_FOOT_Y_FRACTION = 186.5f / INTRO_STAGE_HEIGHT
private const val GROUND_SURFACE_TOP_DP =
    INTRO_OFFSET_Y_DP + INTRO_STAGE_HEIGHT_DP * INTRO_FOOT_Y_FRACTION
private const val GROUND_SURFACE_TOP_FRACTION = GROUND_SURFACE_TOP_DP / BAR_HEIGHT_DP
private const val SHELL_FOOT_Y_FRACTION = 0.795f
private const val POST_INTRO_MASCOT_SCALE = 1.45f
private const val SEARCH_OPEN_MASCOT_SCALE = 1.18f
private const val DIP_IMPULSE_DP = 2.6f
private const val SHOCK_DIP_DP = 1.8f
private const val CANNONBALL_DIP_FACTOR = 0.7f

private val SHELL_PHASE_CLIPS: Map<ShellMascotPhase, ShellMascotClip> = mapOf(
    ShellMascotPhase.AnalyseShock to ShellMascotClip.AnalyseShock,
    ShellMascotPhase.TypingEnter to ShellMascotClip.TypingEnter,
    ShellMascotPhase.TypingHold to ShellMascotClip.TypingHold,
    ShellMascotPhase.TypingStroke to ShellMascotClip.TypingStroke,
    ShellMascotPhase.TypingExit to ShellMascotClip.TypingExit,
    ShellMascotPhase.DangerPeek to ShellMascotClip.DangerPeek,
    ShellMascotPhase.RunningWork to ShellMascotClip.RunningWork,
    ShellMascotPhase.SuccessNod to ShellMascotClip.SuccessNod,
    ShellMascotPhase.ErrorOops to ShellMascotClip.ErrorOops,
    ShellMascotPhase.Aborted to ShellMascotClip.Aborted,
    ShellMascotPhase.SignalSearching to ShellMascotClip.SignalSearching,
)

private val SHELL_IDLE_FLOURISH_POOL: List<AdbMascotClip> = listOf(
    AdbMascotClip.IdleLookAround,
    AdbMascotClip.IdleWaveHello,
    AdbMascotClip.IdleWirelessPing,
    AdbMascotClip.IdleSleepyNod,
)

private data class SceneSpec(
    val scene: MascotSceneData,
    val shapes: List<MascotShape>,
    val isLooping: Boolean,
)

private data class StageMotionState(
    val introProgress: Animatable<Float, AnimationVector1D>,
    val padDipPx: Animatable<Float, AnimationVector1D>,
)

private data class StageDisplayState(
    val phase: ShellMascotPhase,
    val sceneSpec: SceneSpec,
    val isPlaying: Boolean,
    val playToken: Int,
    val showAnalyseButton: Boolean,
    val isSearchOpen: Boolean,
)

/**
 * Interactive shell branding-row playground replacing `aShellYou` after a short launch hold
 * with the branding takeover intro, elastic Material 3 pill ledge, Analyse-shock reaction,
 * modular typing phases, running gears, command outcomes, and disconnected signal search.
 *
 * Pass [commandTextProvider] when driving from a text field so individual keystrokes are
 * observed inside a `snapshotFlow` without recomposing the mascot canvas.
 */
@Composable
fun ShellMascotPlayground(
    input: ShellMascotInput,
    config: MascotConfig,
    reducedMotion: Boolean,
    analyseButtonContent: @Composable () -> Unit,
    onResultConsumed: () -> Unit,
    modifier: Modifier = Modifier,
    commandTextProvider: (() -> String)? = null,
) {
    var hasCompletedIntro by rememberSaveable { mutableStateOf(false) }
    var introStarted by rememberSaveable { mutableStateOf(false) }
    var hasTypedText by remember { mutableStateOf(input.hasText) }
    var riskyTypedText by remember {
        mutableStateOf(input.isRiskyCommand || ShellMascotStateResolver.isRiskyCommand(input.commandText))
    }
    var isActivelyTyping by remember { mutableStateOf(false) }
    var wasAnalyseVisible by remember { mutableStateOf(input.showAnalyseButton) }
    var analyseShockDone by remember { mutableStateOf(true) }
    var typingEnterDone by remember { mutableStateOf(false) }
    var typingExitDone by remember { mutableStateOf(true) }
    var idleClip by remember { mutableStateOf(AdbMascotClip.IdleBreathe) }
    var lastIdleFlourish by remember { mutableStateOf<AdbMascotClip?>(null) }
    var phase by remember { mutableStateOf(ShellMascotPhase.BrandingIntro) }
    var playToken by remember { mutableIntStateOf(0) }
    val introProgress = remember { Animatable(0f) }
    val padDipPx = remember { Animatable(0f) }
    val motionState = remember { StageMotionState(introProgress, padDipPx) }
    val density = LocalDensity.current
    val currentInput by rememberUpdatedState(input)
    val currentOnResultConsumed by rememberUpdatedState(onResultConsumed)

    if (commandTextProvider != null) {
        LaunchedEffect(commandTextProvider) {
            snapshotFlow { commandTextProvider() }
                .distinctUntilChanged()
                .collectLatest { text ->
                    hasTypedText = text.isNotBlank()
                    riskyTypedText = ShellMascotStateResolver.isRiskyCommand(text)
                    if (text.isBlank()) {
                        isActivelyTyping = false
                    } else {
                        isActivelyTyping = true
                        delay(TYPING_BURST_TIMEOUT_MS)
                        isActivelyTyping = false
                    }
                }
        }
    } else {
        LaunchedEffect(input.commandText, input.hasCommandText, input.isRiskyCommand) {
            hasTypedText = input.hasText
            riskyTypedText =
                input.isRiskyCommand || ShellMascotStateResolver.isRiskyCommand(input.commandText)
            if (!input.hasText) {
                isActivelyTyping = false
            } else {
                isActivelyTyping = true
                delay(TYPING_BURST_TIMEOUT_MS)
                isActivelyTyping = false
            }
        }
    }

    LaunchedEffect(hasCompletedIntro, reducedMotion) {
        if (hasCompletedIntro || introStarted) return@LaunchedEffect
        delay(INTRO_HOLD_DELAY_MS)
        introStarted = true
    }

    val liveInput = remember(input, hasTypedText, riskyTypedText, isActivelyTyping) {
        input.copy(
            commandText = "",
            hasCommandText = hasTypedText,
            isRiskyCommand = riskyTypedText,
            isActivelyTyping = isActivelyTyping,
        )
    }
    val resolvedPhase = ShellMascotStateResolver.resolve(
        input = liveInput,
        currentPhase = phase,
        hasCompletedIntro = hasCompletedIntro,
        wasAnalyseVisible = wasAnalyseVisible,
        analyseShockFinished = analyseShockDone,
        typingEnterFinished = typingEnterDone,
        typingExitFinished = typingExitDone,
    )

    LaunchedEffect(resolvedPhase, input.showAnalyseButton) {
        val prevPhase = phase
        val analyseAppeared = input.showAnalyseButton && !wasAnalyseVisible
        wasAnalyseVisible = input.showAnalyseButton
        if (resolvedPhase != ShellMascotPhase.BrandingIntro && !hasCompletedIntro) {
            hasCompletedIntro = true
            introStarted = true
        }
        if (analyseAppeared) {
            analyseShockDone = false
            padDipPx.snapTo(with(density) { SHOCK_DIP_DP.dp.toPx() })
            padDipPx.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
        if (resolvedPhase != prevPhase) {
            if (resolvedPhase == ShellMascotPhase.TypingEnter) typingEnterDone = false
            if (resolvedPhase == ShellMascotPhase.TypingExit) typingExitDone = false
            if (resolvedPhase != ShellMascotPhase.IdlePlayground) idleClip =
                AdbMascotClip.IdleBreathe
            phase = resolvedPhase
            playToken += 1
        }
    }

    val canFlourish = phase == ShellMascotPhase.IdlePlayground &&
        idleClip == AdbMascotClip.IdleBreathe &&
        hasCompletedIntro &&
        config.idleAnimationsEnabled &&
        !reducedMotion

    LaunchedEffect(canFlourish) {
        if (!canFlourish) return@LaunchedEffect
        delay(IDLE_FLOURISH_DELAY_MS)
        val candidates = SHELL_IDLE_FLOURISH_POOL.filter { it != lastIdleFlourish }
        val next = candidates[Random.nextInt(candidates.size)]
        lastIdleFlourish = next
        idleClip = next
        playToken += 1
    }

    val sceneSpec = remember(phase, idleClip) { sceneSpecFor(phase, idleClip) }
    val isPlaying = when {
        phase == ShellMascotPhase.BrandingIntro -> introStarted && !reducedMotion
        reducedMotion -> false
        else -> true
    }
    val displayState = remember(
        phase,
        sceneSpec,
        isPlaying,
        playToken,
        input.showAnalyseButton,
        input.isSearchOpen
    ) {
        StageDisplayState(
            phase = phase,
            sceneSpec = sceneSpec,
            isPlaying = isPlaying,
            playToken = playToken,
            showAnalyseButton = input.showAnalyseButton,
            isSearchOpen = input.isSearchOpen,
        )
    }
    val currentPhase by rememberUpdatedState(phase)
    val currentIdleClip by rememberUpdatedState(idleClip)

    val onSceneFinished: (Int) -> Unit = remember {
        {
            when (currentPhase) {
                ShellMascotPhase.BrandingIntro -> {
                    hasCompletedIntro = true
                    idleClip = AdbMascotClip.IdleBreathe
                    phase = ShellMascotPhase.IdlePlayground
                    playToken += 1
                }

                ShellMascotPhase.IdlePlayground -> if (currentIdleClip != AdbMascotClip.IdleBreathe) {
                    idleClip = AdbMascotClip.IdleBreathe
                    playToken += 1
                }

                ShellMascotPhase.AnalyseShock -> analyseShockDone = true
                ShellMascotPhase.TypingEnter -> typingEnterDone = true
                ShellMascotPhase.TypingExit -> {
                    typingEnterDone = false
                    typingExitDone = true
                    phase = if (currentInput.isDisconnected) {
                        ShellMascotPhase.SignalSearching
                    } else {
                        ShellMascotPhase.IdlePlayground
                    }
                    playToken += 1
                }

                ShellMascotPhase.SuccessNod,
                ShellMascotPhase.ErrorOops,
                ShellMascotPhase.Aborted,
                    -> currentOnResultConsumed()

                else -> Unit
            }
        }
    }

    PlaygroundStage(
        displayState = displayState,
        motionState = motionState,
        analyseButtonContent = analyseButtonContent,
        onFinished = onSceneFinished,
        modifier = modifier,
    )
}

@Composable
private fun PlaygroundStage(
    displayState: StageDisplayState,
    motionState: StageMotionState,
    analyseButtonContent: @Composable () -> Unit,
    onFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val phase = displayState.phase
    val sceneSpec = displayState.sceneSpec
    val isPlaying = displayState.isPlaying
    val playToken = displayState.playToken
    val showAnalyseButton = displayState.showAnalyseButton
    val isSearchOpen = displayState.isSearchOpen
    val palette = AdbMascotDefaults.palette()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT_DP.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val stageWidth = INTRO_STAGE_WIDTH_DP.dp
        val stageHeight = INTRO_STAGE_HEIGHT_DP.dp
        val shellMascotSize = SHELL_MASCOT_SIZE_DP.dp
        val introOffsetXPx = with(density) { INTRO_OFFSET_X_DP.dp.toPx() }
        val homeCenterPx = with(density) { HOME_CENTER_X_DP.dp.toPx() }
        val introPillRightPx =
            with(density) { INTRO_GROUND_PILL_RIGHT_DP.dp.toPx() }.coerceAtMost(totalWidthPx)
        val introFullWidthFraction = (introPillRightPx / totalWidthPx).coerceIn(0f, 1f)
        val introCenterPx = introPillRightPx * 0.5f
        val targetPadFraction = computeSnugPadFraction(maxWidth, shellMascotSize)
        val targetCenterPx = remember { Animatable(homeCenterPx) }
        val padCenterPx = remember { Animatable(introCenterPx) }
        val mascotScale = remember {
            Animatable(
                when {
                    phase == ShellMascotPhase.BrandingIntro -> 1f
                    isSearchOpen -> SEARCH_OPEN_MASCOT_SCALE
                    else -> POST_INTRO_MASCOT_SCALE
                },
            )
        }
        val padWidthFraction = remember {
            Animatable(if (phase == ShellMascotPhase.BrandingIntro) introFullWidthFraction else targetPadFraction)
        }
        val currentStageDims = sceneSpec.scene.stageWidth to sceneSpec.scene.stageHeight
        var lastStageDims by remember { mutableStateOf(currentStageDims) }
        val allowPoseBlend =
            lastStageDims == currentStageDims && phase != ShellMascotPhase.BrandingIntro
        SideEffect { lastStageDims = currentStageDims }

        LaunchedEffect(phase, isSearchOpen, maxWidth) {
            if (phase == ShellMascotPhase.BrandingIntro) {
                targetCenterPx.snapTo(homeCenterPx)
                padCenterPx.snapTo(introCenterPx)
                padWidthFraction.snapTo(introFullWidthFraction)
                mascotScale.snapTo(1f)
                return@LaunchedEffect
            }
            val targetScale =
                if (isSearchOpen) SEARCH_OPEN_MASCOT_SCALE else POST_INTRO_MASCOT_SCALE
            coroutineScope {
                launch {
                    padWidthFraction.animateTo(
                        targetValue = targetPadFraction,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                launch {
                    padCenterPx.animateTo(
                        targetValue = homeCenterPx,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                launch {
                    targetCenterPx.animateTo(
                        targetValue = homeCenterPx,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                launch {
                    mascotScale.animateTo(
                        targetValue = targetScale,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
        }

        val isIntro = phase == ShellMascotPhase.BrandingIntro
        val groundWidthProvider =
            remember(isIntro, introFullWidthFraction, motionState, padWidthFraction) {
                {
                    if (isIntro) {
                        val f = motionState.introProgress.value * BrandingTakeoverClip.frameCount
                        unrollFractionAt(f) * introFullWidthFraction
                    } else {
                        padWidthFraction.value
                    }
                }
            }
        val groundCenterProvider = remember(isIntro, introCenterPx, totalWidthPx, padCenterPx) {
            {
                if (isIntro) {
                    introCenterPx / totalWidthPx
                } else {
                    padCenterPx.value / totalWidthPx
                }
            }
        }
        val dipImpulsePx = with(density) { DIP_IMPULSE_DP.dp.toPx() }
        val groundDipProvider = remember(isIntro, dipImpulsePx, motionState) {
            {
                if (isIntro) {
                    val f = motionState.introProgress.value * BrandingTakeoverClip.frameCount
                    introDipFactorAt(f) * dipImpulsePx
                } else {
                    motionState.padDipPx.value
                }
            }
        }

        MascotPlaygroundGround(
            widthFractionProvider = groundWidthProvider,
            centerFractionProvider = groundCenterProvider,
            dipOffsetPxProvider = groundDipProvider,
            surfaceTopYFraction = GROUND_SURFACE_TOP_FRACTION,
            showDetails = true,
            modifier = Modifier.fillMaxSize(),
        )

        AnimatedVisibility(
            visible = showAnalyseButton,
            enter = slideInHorizontally(
                tween(
                    ANALYSE_SLIDE_MS,
                    easing = FastOutSlowInEasing
                )
            ) { it } +
                fadeIn(tween(ANALYSE_SLIDE_MS)),
            exit = slideOutHorizontally(
                tween(
                    ANALYSE_SLIDE_MS,
                    easing = FastOutSlowInEasing
                )
            ) { it } +
                fadeOut(tween(ANALYSE_SLIDE_MS)),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            analyseButtonContent()
        }

        val boxWidthDp = if (isIntro) stageWidth else shellMascotSize
        val boxHeightDp = if (isIntro) stageHeight else shellMascotSize
        val footFraction = if (isIntro) INTRO_FOOT_Y_FRACTION else SHELL_FOOT_Y_FRACTION
        val topOffsetDp =
            BAR_HEIGHT_DP * GROUND_SURFACE_TOP_FRACTION - boxHeightDp.value * footFraction
        val boxWidthPx = with(density) { boxWidthDp.toPx() }
        val boxHeightPx = with(density) { boxHeightDp.toPx() }
        val sceneProgress = remember(sceneSpec.scene) {
            if (isIntro) motionState.introProgress else Animatable(0f)
        }
        val introRightClip =
            remember(isIntro, totalWidthPx, introOffsetXPx, boxWidthPx, boxHeightPx) {
                if (isIntro) {
                    val clipRightPx = (totalWidthPx - introOffsetXPx).coerceAtMost(boxWidthPx)
                    Modifier.drawWithContent {
                        clipRect(
                            left = -boxWidthPx,
                            top = -boxHeightPx * INTRO_CLIP_VERTICAL_FACTOR,
                            right = clipRightPx,
                            bottom = boxHeightPx * INTRO_CLIP_VERTICAL_FACTOR,
                        ) {
                            this@drawWithContent.drawContent()
                        }
                    }
                } else {
                    Modifier
                }
            }

        TransitioningMascotScene(
            scene = sceneSpec.scene,
            shapes = sceneSpec.shapes,
            isLooping = sceneSpec.isLooping,
            palette = palette,
            playToken = playToken,
            interruptTransition = allowPoseBlend,
            isPlaying = isPlaying,
            progressState = sceneProgress,
            onFinished = onFinished,
            modifier = Modifier
                .align(Alignment.TopStart)
                .graphicsLayer {
                    val scale = if (isIntro) 1f else mascotScale.value
                    translationX =
                        if (isIntro) introOffsetXPx else targetCenterPx.value - boxWidthPx * 0.5f
                    translationY = topOffsetDp.dp.toPx()
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, footFraction)
                }
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                .size(width = boxWidthDp, height = boxHeightDp)
                .then(introRightClip),
        )
    }
}

private fun computeSnugPadFraction(maxWidth: Dp, shellMascotSize: Dp): Float {
    val widthDp = maxWidth.value.coerceAtLeast(1f)
    val minPadDp = shellMascotSize.value * SNUG_PAD_MIN_MASCOT_RATIO
    val maxPadDp = SNUG_PAD_MAX_DP.coerceAtLeast(minPadDp)
    val padDp = (widthDp * SNUG_PAD_WIDTH_RATIO).coerceIn(minPadDp, maxPadDp)
    return (padDp / widthDp).coerceIn(0f, 1f)
}

private fun sceneSpecFor(phase: ShellMascotPhase, idleClip: AdbMascotClip): SceneSpec =
    when (phase) {
        ShellMascotPhase.BrandingIntro -> SceneSpec(
            scene = BrandingTakeoverClip,
            shapes = BrandIntroShapes.all,
            isLooping = false,
        )

        ShellMascotPhase.IdlePlayground -> SceneSpec(
            scene = idleClip.scene,
            shapes = AdbMascotShapes.all,
            isLooping = idleClip.isLooping,
        )

        else -> {
            val clip = SHELL_PHASE_CLIPS[phase] ?: ShellMascotClip.TypingHold
            SceneSpec(
                scene = clip.scene,
                shapes = ShellMascotShapes.all,
                isLooping = clip.isLooping
            )
        }
    }

private fun unrollFractionAt(frame: Float): Float {
    if (frame <= INTRO_GROUND_START_FRAME) return 0f
    if (frame >= INTRO_GROUND_END_FRAME) return 1f
    val u = (frame - INTRO_GROUND_START_FRAME) / (INTRO_GROUND_END_FRAME - INTRO_GROUND_START_FRAME)
    return 1f - (1f - u) * (1f - u)
}

private fun introDipFactorAt(frame: Float): Float {
    val cbDist = frame - INTRO_CANONBALL_FRAME
    if (cbDist in 0f..INTRO_BOUNCE_WINDOW) {
        val u = cbDist / INTRO_BOUNCE_WINDOW
        return (1f - u) * (1f - u) * CANNONBALL_DIP_FACTOR
    }
    val slamDist = frame - INTRO_SLAM_FRAME
    if (slamDist in 0f..INTRO_BOUNCE_WINDOW) {
        val u = slamDist / INTRO_BOUNCE_WINDOW
        return (1f - u) * (1f - u)
    }
    return 0f
}
