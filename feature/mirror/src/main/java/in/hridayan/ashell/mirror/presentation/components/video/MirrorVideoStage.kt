package `in`.hridayan.ashell.mirror.presentation.components.video

import android.os.Build
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.mirror.domain.geometry.VideoViewport
import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import `in`.hridayan.ashell.mirror.presentation.input.PointerSample
import `in`.hridayan.ashell.mirror.presentation.input.TouchTranslator
import `in`.hridayan.ashell.mirror.presentation.model.MirrorActions

private val EdgeClamp = 24.dp

/**
 * The live video, aspect-fit inside the area left after the system's horizontal gesture zones, so
 * a swipe that starts at the device's screen edge is not taken by this phone's back gesture.
 *
 * Renders into [AndroidEmbeddedExternalSurface] and measures the laid-out video child directly in
 * the touch-capture container's coordinate space so rendered frames and touch coordinates remain
 * aligned across windowed and fullscreen inset transitions.
 *
 * @param frameRate the stream's frame-rate cap. The surface asks this phone's display to run at a
 * matching rate, so a 120 fps stream is shown at 120 Hz rather than the display's idle rate.
 */
@Composable
fun MirrorVideoStage(
    videoSize: VideoSize?,
    isControlAvailable: Boolean,
    frameRate: Int?,
    actions: MirrorActions,
    modifier: Modifier = Modifier
) {
    val currentFrameRate by rememberUpdatedState(frameRate)
    val currentActions by rememberUpdatedState(actions)
    val currentControlAvailable by rememberUpdatedState(isControlAvailable)
    val edgeClampPx = with(LocalDensity.current) { EdgeClamp.toPx() }
    val translator = remember { TouchTranslator() }
    var stageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var videoCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var contentBounds by remember { mutableStateOf<Rect?>(null) }
    val viewport = remember(contentBounds, videoSize, edgeClampPx) {
        val bounds = contentBounds ?: return@remember null
        val size = videoSize ?: return@remember null
        VideoViewport.fromContentBounds(
            contentLeft = bounds.left,
            contentTop = bounds.top,
            contentWidth = bounds.width,
            contentHeight = bounds.height,
            video = size,
            edgeClampPx = edgeClampPx
        )
    }
    val currentViewport by rememberUpdatedState(viewport)

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal))
            .onGloballyPositioned { coords ->
                stageCoords = coords
                contentBounds = computeRelativeBounds(coords, videoCoords)
            }
            .pointerInput(Unit) {
                forwardStageTouches(
                    translator = translator,
                    viewportProvider = { currentViewport },
                    controlAvailableProvider = { currentControlAvailable },
                    onTouch = { currentActions.onTouch(it) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val aspectModifier = videoSize
            ?.let { Modifier.aspectRatio(it.width.toFloat() / it.height) }
            ?: Modifier.fillMaxSize()
        AndroidEmbeddedExternalSurface(
            modifier = aspectModifier.onGloballyPositioned { coords ->
                videoCoords = coords
                contentBounds = computeRelativeBounds(stageCoords, coords)
            }
        ) {
            onSurface { surface, _, _ ->
                actions.onSurfaceAvailable(surface)
                surface.onDestroyed { actions.onSurfaceDestroyed() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    snapshotFlow { currentFrameRate }.collect { surface.requestFrameRate(it) }
                }
            }
        }
    }
}

private fun computeRelativeBounds(
    stageCoords: LayoutCoordinates?,
    videoCoords: LayoutCoordinates?
): Rect? {
    val stage = stageCoords?.takeIf { it.isAttached } ?: return null
    val video = videoCoords?.takeIf { it.isAttached } ?: return null
    val bounds = stage.localBoundingBoxOf(video, clipBounds = false)
    return bounds.takeIf { it.width > 0f && it.height > 0f }
}

private suspend fun PointerInputScope.forwardStageTouches(
    translator: TouchTranslator,
    viewportProvider: () -> VideoViewport?,
    controlAvailableProvider: () -> Boolean,
    onTouch: (List<ControlMessage>) -> Unit
) {
    awaitPointerEventScope {
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                handlePointerEvent(event, translator, viewportProvider(), controlAvailableProvider(), onTouch)
            }
        } finally {
            releaseActivePointers(translator, viewportProvider(), controlAvailableProvider(), onTouch)
        }
    }
}

private fun handlePointerEvent(
    event: PointerEvent,
    translator: TouchTranslator,
    viewport: VideoViewport?,
    controlAvailable: Boolean,
    onTouch: (List<ControlMessage>) -> Unit
) {
    if (!controlAvailable || viewport == null) {
        releaseActivePointers(translator, viewport, controlAvailable, onTouch)
        return
    }
    val messages = translator.translate(
        samples = event.changes.flatMap { it.toPointerSamples() },
        isMoveEvent = event.type == PointerEventType.Move,
        viewport = viewport
    )
    if (messages.isNotEmpty()) onTouch(messages)
    if (event.changes.any { it.pressed || it.previousPressed }) {
        event.changes.forEach { it.consume() }
    }
}

private fun releaseActivePointers(
    translator: TouchTranslator,
    viewport: VideoViewport?,
    controlAvailable: Boolean,
    onTouch: (List<ControlMessage>) -> Unit
) {
    val releases = if (controlAvailable && viewport != null) translator.cancelAll(viewport) else emptyList()
    if (releases.isNotEmpty()) onTouch(releases)
    if (!controlAvailable || viewport == null) translator.reset()
}

private fun PointerInputChange.toPointerSamples(): List<PointerSample> {
    if (!previousPressed || historical.isEmpty()) return listOf(toPointerSample())
    return buildList(historical.size + 1) {
        for (h in historical) {
            add(
                PointerSample(
                    id = id.value,
                    x = h.position.x,
                    y = h.position.y,
                    pressure = pressure,
                    pressed = true,
                    wasPressed = true,
                    eventTimeMs = h.uptimeMillis
                )
            )
        }
        add(toPointerSample())
    }
}

private fun PointerInputChange.toPointerSample(): PointerSample = PointerSample(
    id = id.value,
    x = position.x,
    y = position.y,
    pressure = pressure,
    pressed = pressed,
    wasPressed = previousPressed,
    eventTimeMs = uptimeMillis
)

/** A released surface throws, and only the next surface matters by then. */
@RequiresApi(Build.VERSION_CODES.R)
private fun Surface.requestFrameRate(fps: Int?) {
    runQuietly { setFrameRate(fps?.toFloat() ?: 0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
}
