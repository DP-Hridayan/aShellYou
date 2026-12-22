@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("UnusedPrivateMember")

package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.InteractiveAdbMascot
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotAnimation
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotDefaults
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.rememberAdbMascotController

private val PreviewLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF2E6F54),
    onPrimary = Color(0xFFECFBF3),
    primaryContainer = Color(0xFFD4EBDD),
    onPrimaryContainer = Color(0xFF0A2E20),
    tertiary = Color(0xFF2F6378),
    surface = Color(0xFFF6FBF7),
)

private val PreviewDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF91D6B6),
    onPrimary = Color(0xFF0A3826),
    primaryContainer = Color(0xFF1A4F3A),
    onPrimaryContainer = Color(0xFFC1F2DA),
    tertiary = Color(0xFFA3CFE2),
    surface = Color(0xFF101512),
)

@Composable
private fun MascotPreviewFrame(
    clip: AdbMascotClip,
    label: String,
    progress: Float,
    isDark: Boolean,
    showBadge: Boolean = true,
) {
    MaterialTheme(colorScheme = if (isDark) PreviewDarkScheme else PreviewLightScheme) {
        val palette = AdbMascotDefaults.palette(isDark = isDark)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(140.dp)) {
                    if (showBadge) {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                    AdbMascotAnimation(
                        clip = clip,
                        palette = palette,
                        isPlaying = false,
                        initialProgress = progress,
                        modifier = Modifier.size(128.dp),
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

@Preview(name = "01 Idle Breathe (Light)", showBackground = true)
@Composable
private fun PreviewIdleBreatheLight() {
    MascotPreviewFrame(AdbMascotClip.IdleBreathe, "Idle Breathe", progress = 0.25f, isDark = false)
}

@Preview(name = "01 Idle Breathe (Dark)", showBackground = true)
@Composable
private fun PreviewIdleBreatheDark() {
    MascotPreviewFrame(
        AdbMascotClip.IdleBreathe,
        "Idle Breathe (Dark)",
        progress = 0.25f,
        isDark = true
    )
}

@Preview(name = "02 Idle Look Around", showBackground = true)
@Composable
private fun PreviewIdleLookAround() {
    MascotPreviewFrame(
        AdbMascotClip.IdleLookAround,
        "Look Around",
        progress = 0.50f,
        isDark = false
    )
}

@Preview(name = "03 Idle Wave Hello", showBackground = true)
@Composable
private fun PreviewIdleWaveHello() {
    MascotPreviewFrame(AdbMascotClip.IdleWaveHello, "Wave Hello", progress = 0.45f, isDark = false)
}

@Preview(name = "04 Idle Terminal Type", showBackground = true)
@Composable
private fun PreviewIdleTerminalType() {
    MascotPreviewFrame(
        AdbMascotClip.IdleTerminalType,
        "Terminal Type",
        progress = 0.50f,
        isDark = false
    )
}

@Preview(name = "05 Idle Wireless Ping", showBackground = true)
@Composable
private fun PreviewIdleWirelessPing() {
    MascotPreviewFrame(
        AdbMascotClip.IdleWirelessPing,
        "Wireless Ping",
        progress = 0.48f,
        isDark = false
    )
}

@Preview(name = "06 Idle Sleepy Nod", showBackground = true)
@Composable
private fun PreviewIdleSleepyNod() {
    MascotPreviewFrame(AdbMascotClip.IdleSleepyNod, "Sleepy Nod", progress = 0.45f, isDark = false)
}

@Preview(name = "07 Tap Startle", showBackground = true)
@Composable
private fun PreviewTapStartle() {
    MascotPreviewFrame(AdbMascotClip.TapStartle, "Tap Startle", progress = 0.22f, isDark = false)
}

@Preview(name = "08 Tap Happy Spin", showBackground = true)
@Composable
private fun PreviewTapHappySpin() {
    MascotPreviewFrame(AdbMascotClip.TapHappySpin, "Happy Spin", progress = 0.42f, isDark = false)
}

@Preview(name = "09 Tap Rapid Dizzy", showBackground = true)
@Composable
private fun PreviewTapRapidDizzy() {
    MascotPreviewFrame(AdbMascotClip.TapRapidDizzy, "Rapid Dizzy", progress = 0.48f, isDark = false)
}

@Preview(name = "10 Hold USB Charge", showBackground = true)
@Composable
private fun PreviewHoldUsbCharge() {
    MascotPreviewFrame(AdbMascotClip.HoldUsbCharge, "USB Charge", progress = 0.62f, isDark = false)
}

@Preview(name = "Mascot Gallery (All 10)", widthDp = 900, heightDp = 440, showBackground = true)
@Composable
private fun PreviewMascotGalleryLight() {
    val entries = listOf(
        Triple(AdbMascotClip.IdleBreathe, "Breathe", 0.25f),
        Triple(AdbMascotClip.IdleLookAround, "Look", 0.50f),
        Triple(AdbMascotClip.IdleWaveHello, "Wave", 0.45f),
        Triple(AdbMascotClip.IdleTerminalType, "Terminal", 0.50f),
        Triple(AdbMascotClip.IdleWirelessPing, "Wi-Fi", 0.48f),
        Triple(AdbMascotClip.IdleSleepyNod, "Sleepy", 0.45f),
        Triple(AdbMascotClip.TapStartle, "Startle", 0.22f),
        Triple(AdbMascotClip.TapHappySpin, "Happy", 0.42f),
        Triple(AdbMascotClip.TapRapidDizzy, "Dizzy", 0.48f),
        Triple(AdbMascotClip.HoldUsbCharge, "Charge", 0.62f),
    )
    Surface(color = PreviewLightScheme.surface) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp),
        ) {
            for ((clip, label, progress) in entries) {
                MascotPreviewFrame(clip, label, progress, isDark = false, showBadge = true)
            }
        }
    }
}

@Preview(name = "Mascot Interactive (Live)", showBackground = true)
@Composable
private fun PreviewInteractiveMascot() {
    MaterialTheme(colorScheme = PreviewLightScheme) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(160.dp)) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
                InteractiveAdbMascot(
                    controller = rememberAdbMascotController(reducedMotion = false),
                    palette = AdbMascotDefaults.palette(isDark = false),
                    modifier = Modifier.size(124.dp),
                )
            }
        }
    }
}
