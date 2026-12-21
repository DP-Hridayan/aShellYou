package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.VideoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerCommandBuilderTest {

    private val builder = ServerCommandBuilder(
        serverPath = "/data/local/tmp/ashellyou-scrcpy-server-v5.0.1.jar",
        serverVersion = "5.0.1"
    )

    private val options = MirrorOptions(maxSize = 1920, videoBitRate = 8_000_000, maxFps = 60)

    @Test
    fun `builds the full launch command`() {
        val command = builder.build(scid = 0x1a2b3c, options = options).getOrThrow()

        assertEquals(
            "echo ASHELLYOU_SERVER_PID=$$; " +
                "export CLASSPATH=/data/local/tmp/ashellyou-scrcpy-server-v5.0.1.jar; " +
                "exec app_process / --nice-name=ashellyou-srv com.genymobile.scrcpy.Server 5.0.1 " +
                "scid=001a2b3c log_level=info " +
                "tunnel_forward=true audio=false control=true cleanup=false " +
                "clipboard_autosync=false keep_active=true video_codec=h264 max_size=1920 " +
                "video_bit_rate=8000000 max_fps=60",
            command
        )
    }

    @Test
    fun `includes an allowed encoder name`() {
        val command = builder.build(
            scid = 1,
            options = options.copy(videoCodec = VideoCodec.H265, videoEncoder = "c2.qti.hevc.encoder")
        ).getOrThrow()

        val expectedTail = "video_codec=h265 max_size=1920 video_bit_rate=8000000 max_fps=60 " +
            "video_encoder=c2.qti.hevc.encoder"

        assertTrue(command.endsWith(expectedTail))
    }

    @Test
    fun `includes audio options when audio forwarding is enabled`() {
        val command = builder.build(
            scid = 1,
            options = options.copy(audioEnabled = true, audioCodec = AudioCodec.OPUS, audioBitRate = 128_000)
        ).getOrThrow()

        assertTrue(command.contains("audio=true "))
        assertTrue(command.endsWith("audio_source=output audio_codec=opus audio_bit_rate=128000"))
    }

    @Test
    fun `omits audio bitrate for raw pcm audio`() {
        val command = builder.build(
            scid = 1,
            options = options.copy(audioEnabled = true, audioCodec = AudioCodec.RAW)
        ).getOrThrow()

        assertTrue(command.endsWith("audio_source=output audio_codec=raw"))
    }

    @Test
    fun `rejects an encoder name that could reach the shell`() {
        val result = builder.build(scid = 1, options = options.copy(videoEncoder = "x; rm -rf /sdcard"))

        assertTrue(result.isFailure)
    }

    @Test
    fun `rejects a negative scid`() {
        assertTrue(builder.build(scid = -5, options = options).isFailure)
    }

    @Test
    fun `the server announces the pid it keeps after exec`() {
        assertEquals(4321, ServerCommandBuilder.parseServerPid("ASHELLYOU_SERVER_PID=4321"))
        assertNull(ServerCommandBuilder.parseServerPid("[server] INFO: Device: Pixel"))
    }

    @Test
    fun `stopping a session kills exactly its own server`() {
        assertEquals("kill -9 4321 2>/dev/null && sleep 1; true", ServerCommandBuilder.stopCommand(pid = 4321))
    }

    @Test
    fun `the sweep matches this app's servers by kernel name without a process per entry`() {
        val command = ServerCommandBuilder.sweepCommand()

        assertTrue(ServerCommandBuilder.prepareCommand().startsWith(command + "; "))
        assertTrue(ServerCommandBuilder.prepareCommand().endsWith(TargetProbeParser.COMMAND))

        assertTrue(command.contains("read -r n < \"\$p/comm\""))
        assertTrue(command.contains("ashellyou-srv)"))
        assertTrue(command.contains("grep -q ashellyou-scrcpy-server"))
        assertTrue(command.contains("echo killed"))
    }

    @Test
    fun `socket name matches the server format`() {
        assertEquals("localabstract:scrcpy_0000002a", ServerCommandBuilder.socketService(42))
    }

    @Test
    fun `includes validated video codec options and rejects shell injection`() {
        val safe = builder.build(
            scid = 1,
            options = options.copy(videoCodecOptions = "i-frame-interval=2")
        ).getOrThrow()
        assertTrue(safe.contains("video_codec_options=i-frame-interval=2"))

        val unsafe = builder.build(
            scid = 1,
            options = options.copy(videoCodecOptions = "i-frame-interval=2; id")
        )
        assertTrue(unsafe.isFailure)
    }

    @Test
    fun `includes adaptive stall flag only when Auto adaptive mode is active`() {
        val adaptive = builder.build(scid = 1, options = options.copy(isAdaptive = true)).getOrThrow()
        val locked = builder.build(scid = 1, options = options.copy(isAdaptive = false)).getOrThrow()

        assertTrue(adaptive.contains("adaptive_stall=true"))
        assertTrue(!locked.contains("adaptive_stall="))
    }

    @Test
    fun `includes wireless_tuning flag only when enabled`() {
        val wireless = builder.build(scid = 1, options = options.copy(wirelessTuning = true)).getOrThrow()
        val wired = builder.build(scid = 1, options = options.copy(wirelessTuning = false)).getOrThrow()

        assertTrue(wireless.contains("wireless_tuning=true"))
        assertTrue(!wired.contains("wireless_tuning="))
    }

    @Test
    fun `includes direct_tcp flag only when requested`() {
        val direct = builder.build(scid = 1, options = options, directTcp = true).getOrThrow()
        val bindAll = builder.build(scid = 1, options = options, directTcp = true, directTcpBindAll = true).getOrThrow()
        val standard = builder.build(scid = 1, options = options, directTcp = false, directTcpBindAll = true).getOrThrow()

        assertTrue(direct.contains("direct_tcp=true"))
        assertTrue(!direct.contains("direct_tcp_bind_all="))
        assertTrue(bindAll.contains("direct_tcp=true"))
        assertTrue(bindAll.contains("direct_tcp_bind_all=true"))
        assertTrue(!standard.contains("direct_tcp="))
        assertTrue(!standard.contains("direct_tcp_bind_all="))
    }
}
