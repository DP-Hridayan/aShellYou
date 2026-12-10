package `in`.hridayan.ashell.mirror.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.domain.model.INTERNET_AUDIO_BIT_RATE
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.MirrorState
import `in`.hridayan.ashell.mirror.domain.model.VideoCodec
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import `in`.hridayan.ashell.mirror.domain.quality.DecoderCapability
import `in`.hridayan.ashell.mirror.domain.quality.TargetDevice
import `in`.hridayan.ashell.mirror.domain.quality.ViewerProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AudioControllerTest {

    private val viewer = ViewerProfile(
        screen = VideoSize(1080, 2400),
        refreshRate = 120,
        decoder = DecoderCapability { _, _, _ -> true },
        supportedCodecs = setOf(VideoCodec.H264),
        supportedAudioCodecs = setOf(AudioCodec.OPUS, AudioCodec.AAC)
    )
    private val repository = FakeMirrorRepository()
    private val qualityRepository = FakeQualityRepository(viewer)
    private val baseOptions = MirrorOptions(maxSize = 1920, videoBitRate = 8_000_000, maxFps = 60)
    private var restarts = 0

    private fun TestScope.controller() = AudioController(
        transport = ExternalDeviceTransport.OTG,
        repository = repository,
        qualityRepository = qualityRepository,
        scope = backgroundScope,
        restartSession = { restarts++ }
    )

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = body)

    @Test
    fun `toggling audio saves preference and restarts session`() = test {
        repository.state.value = MirrorState.Streaming("Pixel", VideoSize(1080, 2400), isControlAvailable = true)
        val controller = controller()

        controller.onToggleAudio()

        assertTrue(qualityRepository.audioEnabled.value)
        assertEquals(1, restarts)
        val options = controller.applyToOptions(
            baseOptions,
            TargetDevice(sdkVersion = 34),
            viewer
        )
        assertTrue(options.audioEnabled)
        assertEquals(AudioCodec.OPUS, options.audioCodec)
    }

    @Test
    fun `rejects Android versions below 11 without restarting`() = test {
        val controller = controller()
        controller.applyToOptions(baseOptions, TargetDevice(sdkVersion = 29), viewer)
        repository.state.value = MirrorState.Streaming("Pixel 2", VideoSize(1080, 1920), isControlAvailable = true)

        controller.onToggleAudio()

        assertFalse(qualityRepository.audioEnabled.value)
        assertEquals(0, restarts)
        assertEquals(AudioUnavailableReason.ANDROID_VERSION_UNSUPPORTED, controller.state.value.unavailableNotice)
    }

    @Test
    fun `falls back from Opus to AAC on target encoder failure, then falls back to video only`() = test {
        qualityRepository.audioEnabled.value = true
        val controller = controller()
        val target33 = TargetDevice(sdkVersion = 33)

        val first = controller.applyToOptions(baseOptions, target33, viewer)
        assertEquals(AudioCodec.OPUS, first.audioCodec)

        controller.onSession(MirrorState.Failed(MirrorError.AudioEncoderFailed(emptyList())))
        assertEquals(1, restarts)

        val second = controller.applyToOptions(baseOptions, target33, viewer)
        assertTrue(second.audioEnabled)
        assertEquals(AudioCodec.AAC, second.audioCodec)

        controller.onSession(MirrorState.Failed(MirrorError.AudioEncoderFailed(emptyList())))
        assertEquals(2, restarts)
        assertFalse(qualityRepository.audioEnabled.value)
        assertEquals(AudioUnavailableReason.ENCODER_FAILED, controller.state.value.unavailableNotice)

        val third = controller.applyToOptions(baseOptions, target33, viewer)
        assertFalse(third.audioEnabled)
    }

    @Test
    fun `turns toggle off and surfaces notice when target reports audio unavailable`() = test {
        qualityRepository.audioEnabled.value = true
        controller().also { controller ->
            repository.audioStatus.value = AudioStatus.Unavailable(AudioUnavailableReason.DEVICE_LOCKED_ON_ANDROID_11)

            assertFalse(qualityRepository.audioEnabled.value)
            assertEquals(
                AudioUnavailableReason.DEVICE_LOCKED_ON_ANDROID_11,
                controller.state.value.unavailableNotice
            )

            controller.onUnavailableNoticeShown()
            assertNull(controller.state.value.unavailableNotice)
        }
    }

    @Test
    fun `internet adb uses lower opus bitrate to preserve video headroom`() = test {
        qualityRepository.audioEnabled.value = true
        val internetController = AudioController(
            transport = ExternalDeviceTransport.INTERNET_ADB,
            repository = repository,
            qualityRepository = qualityRepository,
            scope = backgroundScope,
            restartSession = { restarts++ }
        )
        val options = internetController.applyToOptions(baseOptions, TargetDevice(sdkVersion = 34), viewer)
        assertEquals(INTERNET_AUDIO_BIT_RATE, options.audioBitRate)
    }
}
