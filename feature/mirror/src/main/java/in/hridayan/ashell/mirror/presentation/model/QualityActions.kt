package `in`.hridayan.ashell.mirror.presentation.model

import androidx.compose.runtime.Stable
import `in`.hridayan.ashell.mirror.domain.quality.QualitySelection
import `in`.hridayan.ashell.mirror.domain.quality.ResolvedQuality

@Stable
interface QualityActions {

    /** Saves [selection] for this transport and restarts the stream with it, unless nothing changed. */
    fun onApplyQuality(selection: QualitySelection)

    fun onStatsOverlayChange(isOn: Boolean)

    /** Switches persisted quality for this transport to Auto and restarts cleanly. */
    fun onSwitchToAuto()

    /** Restores the previous manual selection after an automatic switch to Auto. */
    fun onKeepManual()

    fun onAutoSwitchNoticeShown()

    fun onStruggleHintShown()

    fun onCodecFallbackShown()

    /** What [selection] would stream at on this device, or null before the first session starts. */
    fun previewQuality(selection: QualitySelection): ResolvedQuality?
}
