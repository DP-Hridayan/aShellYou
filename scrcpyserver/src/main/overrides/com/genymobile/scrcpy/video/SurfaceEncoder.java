package com.genymobile.scrcpy.video;

import com.genymobile.scrcpy.AndroidVersions;
import com.genymobile.scrcpy.AsyncProcessor;
import com.genymobile.scrcpy.Options;
import com.genymobile.scrcpy.device.Streamer;
import com.genymobile.scrcpy.model.Codec;
import com.genymobile.scrcpy.model.CodecOption;
import com.genymobile.scrcpy.model.ConfigurationException;
import com.genymobile.scrcpy.model.Size;
import com.genymobile.scrcpy.util.CodecUtils;
import com.genymobile.scrcpy.util.IO;
import com.genymobile.scrcpy.util.Ln;
import com.genymobile.scrcpy.util.LogUtils;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class SurfaceEncoder implements AsyncProcessor {

    private static final int DEFAULT_I_FRAME_INTERVAL = 10; // seconds
    private static final int ADAPTIVE_I_FRAME_INTERVAL = 20;
    private static final int REPEAT_FRAME_DELAY_US = 100_000; // repeat after 100ms
    private static final int ADAPTIVE_REPEAT_FRAME_DELAY_US = 300_000; // cap static repeats to ~3.3 fps on wireless
    private static final String KEY_MAX_FPS_TO_ENCODER = "max-fps-to-encoder";

    // Keep the values in descending order
    private static final int[] MAX_SIZE_FALLBACK = {2560, 1920, 1600, 1280, 1024, 800};
    private static final int MAX_CONSECUTIVE_ERRORS = 3;
    private static final long STALL_WRITE_THRESHOLD_MS = 950L;
    private static final long SEVERE_STALL_DROP_THRESHOLD_MS = 1800L;
    private static final long STALL_COOLDOWN_MS = 2000L;
    private static final long MAX_STALL_DROP_WAIT_MS = 1500L;
    private static final int STALL_CONSECUTIVE_REQUIRED = 3;
    private static final int STALL_MIN_BITRATE = 120_000;

    private final SurfaceCapture capture;
    private final Streamer streamer;
    private final String encoderName;
    private final List<CodecOption> codecOptions;
    private final int videoBitRate;
    private final int maxSize;
    private final float maxFps;
    private final boolean downsizeOnError;
    private final int minSizeAlignment;
    private final boolean ignoreVideoEncoderConstraints;
    private final boolean adaptiveStall;
    private final boolean wirelessTuning;

    private boolean firstFrameSent;
    private int consecutiveErrors;

    private Thread thread;
    private final AtomicBoolean stopped = new AtomicBoolean();

    private final CaptureControl captureControl = new CaptureControl();

    private VideoConstraints videoConstraints;

    public SurfaceEncoder(SurfaceCapture capture, Streamer streamer, Options options) {
        this.capture = capture;
        this.streamer = streamer;
        this.videoBitRate = options.getVideoBitRate();
        this.maxSize = options.getMaxSize();
        this.maxFps = options.getMaxFps();
        this.codecOptions = options.getVideoCodecOptions();
        this.encoderName = options.getVideoEncoder();
        this.downsizeOnError = options.getDownsizeOnError();
        this.minSizeAlignment = options.getMinSizeAlignment();
        this.ignoreVideoEncoderConstraints = options.getIgnoreVideoEncoderConstraints();
        this.adaptiveStall = options.getAdaptiveStall();
        this.wirelessTuning = options.getWirelessTuning();
    }

    private void streamCapture() throws IOException, ConfigurationException {
        Codec codec = streamer.getCodec();
        MediaCodec mediaCodec = createMediaCodec(codec, encoderName);

        MediaCodecInfo.VideoCapabilities caps;
        MediaCodecInfo.CodecCapabilities codecCaps = null;
        int alignment;
        if (ignoreVideoEncoderConstraints) {
            caps = null;
            alignment = 1;
        } else {
            codecCaps = mediaCodec.getCodecInfo().getCapabilitiesForType(codec.getMimeType());
            caps = codecCaps.getVideoCapabilities();
            assert caps != null; // caps cannot be null for a video codec
            alignment = Math.max(caps.getWidthAlignment(), caps.getHeightAlignment());
            Ln.d("Video codec size alignment requirement: " + alignment + "px");
        }
        if (alignment < minSizeAlignment) {
            alignment = minSizeAlignment;
            Ln.d("Actual video size alignment: " + alignment + "px");
        }

        // Do not constrain by the declared video encoder capabilities before encoding actually fails
        videoConstraints = new VideoConstraints(maxSize, alignment, null);
        captureControl.initDefaultsIfUnset(maxSize, maxFps, videoBitRate);

        capture.init(captureControl, videoConstraints);

        try {
            boolean alive;

            streamer.writeVideoHeader();

            int retainedResetReasons = 0;
            boolean useWirelessProtections = adaptiveStall || wirelessTuning;
            boolean intraRefreshSupported = isIntraRefreshSupported(codecCaps);
            boolean intraRefreshDisabled = false;
            boolean bitrateModeDisabled = false;
            boolean explicitBitrateMode = hasOptionKey(codecOptions, MediaFormat.KEY_BITRATE_MODE);

            do {
                int resetReasons = captureControl.consumeReset();
                if ((resetReasons & CaptureControl.RESET_REASON_TERMINATED) != 0) {
                    break;
                }
                if (retainedResetReasons != 0) {
                    // The reasons for the previous failed encoding must be preserved when retrying
                    resetReasons |= retainedResetReasons;
                    retainedResetReasons = 0;
                }
                if (captureControl.consumeConstraintsDirty()) {
                    int nextMaxSize = captureControl.getTargetMaxSizeOrDefault(maxSize);
                    videoConstraints = videoConstraints.withMaxSize(nextMaxSize);
                    capture.applyNewVideoConstraints(videoConstraints);
                }

                capture.prepare();
                Size size = capture.getSize();

                int targetBitRate = captureControl.getTargetBitRateOrDefault(videoBitRate);
                float targetMaxFps = captureControl.getTargetMaxFpsOrDefault(maxFps);
                boolean liveFpsPacing = capture.supportsLiveFpsPacing();
                if (liveFpsPacing) {
                    capture.updateLiveMaxFps(targetMaxFps);
                }
                // Keep MediaCodec input FPS ceiling at the session maximum when GL pacing handles down/up steps live
                float encoderMaxFps = liveFpsPacing && maxFps > 0f ? Math.max(maxFps, targetMaxFps) : targetMaxFps;
                boolean enableIntraRefresh = useWirelessProtections && intraRefreshSupported && !intraRefreshDisabled;
                boolean enableCbr = useWirelessProtections && !bitrateModeDisabled && !explicitBitrateMode;
                MediaFormat format = createFormat(
                        codec.getMimeType(),
                        targetBitRate,
                        encoderMaxFps,
                        codecOptions,
                        useWirelessProtections,
                        enableIntraRefresh,
                        enableCbr
                );
                if (useWirelessProtections) {
                    format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, ADAPTIVE_I_FRAME_INTERVAL);
                }
                format.setInteger(MediaFormat.KEY_BIT_RATE, targetBitRate);
                format.setInteger(MediaFormat.KEY_WIDTH, size.getWidth());
                format.setInteger(MediaFormat.KEY_HEIGHT, size.getHeight());

                Surface surface = null;
                boolean mediaCodecStarted = false;
                boolean captureStarted = false;
                try {
                    mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                    surface = mediaCodec.createInputSurface();

                    capture.start(surface);
                    captureStarted = true;

                    mediaCodec.start();
                    mediaCodecStarted = true;

                    // Set the MediaCodec instance to "interrupt" (by signaling an EOS) on reset
                    captureControl.setRunningMediaCodec(mediaCodec);

                    if (stopped.get()) {
                        alive = false;
                    } else {
                        if (!captureControl.isResetRequested()) {
                            // The reset is due to a resize initiated by the client
                            boolean isClientResize = (resetReasons & CaptureControl.RESET_REASON_CLIENT_RESIZED) != 0
                                    && (resetReasons & CaptureControl.RESET_REASON_DISPLAY_PROPERTIES_CHANGED) == 0;
                            streamer.writeSessionMeta(size.getWidth(), size.getHeight(), isClientResize);

                            // If a reset is requested during encode(), it will interrupt the encoding by an EOS
                            encode(mediaCodec, streamer);
                        }

                        // The capture might have been closed internally (for example if the camera is disconnected)
                        alive = !stopped.get() && !capture.isClosed();
                    }
                } catch (IllegalStateException | IllegalArgumentException | IOException e) {
                    if (IO.isBrokenPipe(e)) {
                        // Do not retry on broken pipe, which is expected on close because the socket is closed by the client
                        throw e;
                    }
                    Ln.e("Capture/encoding error: " + e.getClass().getName() + ": " + e.getMessage());
                    if (useWirelessProtections && intraRefreshSupported && !intraRefreshDisabled && !firstFrameSent) {
                        // Some SoCs advertise FEATURE_IntraRefresh yet fail configure() when paired with virtual displays.
                        intraRefreshDisabled = true;
                        retainedResetReasons = resetReasons;
                        alive = true;
                    } else if (useWirelessProtections && !bitrateModeDisabled && !explicitBitrateMode && !firstFrameSent) {
                        // Fall back cleanly if a vendor encoder rejects BITRATE_MODE_CBR during configure().
                        bitrateModeDisabled = true;
                        retainedResetReasons = resetReasons;
                        alive = true;
                    } else if (!prepareRetry(caps, size)) {
                        throw e;
                    } else {
                        // Keep the current resetReasons flags for the retry
                        retainedResetReasons = resetReasons;
                        alive = true;
                    }
                } finally {
                    captureControl.setRunningMediaCodec(null);
                    if (captureStarted) {
                        capture.stop();
                    }
                    if (mediaCodecStarted) {
                        try {
                            mediaCodec.stop();
                        } catch (IllegalStateException e) {
                            // ignore (just in case)
                        }
                    }
                    mediaCodec.reset();
                    if (surface != null) {
                        surface.release();
                    }
                }
            } while (alive);
        } finally {
            mediaCodec.release();
            capture.release();
        }
    }

    private boolean prepareRetry(MediaCodecInfo.VideoCapabilities caps, Size currentSize) {
        if (firstFrameSent) {
            ++consecutiveErrors;
            if (consecutiveErrors < MAX_CONSECUTIVE_ERRORS) {
                // Wait a bit to increase the probability that retrying will fix the problem
                SystemClock.sleep(50);
                return true;
            }
        }

        if (!downsizeOnError) {
            // Must fail immediately
            return false;
        }

        if (caps != null && videoConstraints.getEncoderCapabilities() == null) {
            assert !ignoreVideoEncoderConstraints : "caps != null implies !ignoreVideoEncoderConstraints";
            Ln.i("Applying video encoder constraints");
            videoConstraints = videoConstraints.withCapabilities(caps);
            boolean accepted = capture.applyNewVideoConstraints(videoConstraints);
            if (accepted) {
                return true;
            }
        }

        if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
            // Definitively fail
            return false;
        }

        // Downsizing on error is only enabled if an encoding failure occurs before the first frame, or if the video constraints were not applied
        // (downsizing later could be surprising)

        int newMaxSize = chooseMaxSizeFallback(currentSize);
        if (newMaxSize == 0) {
            // Must definitively fail
            return false;
        }

        boolean accepted = capture.applyNewVideoConstraints(videoConstraints.withMaxSize(newMaxSize));
        if (!accepted) {
            return false;
        }

        // Retry with a smaller size
        Ln.i("Retrying with -m" + newMaxSize + "...");
        return true;
    }

    private static int chooseMaxSizeFallback(Size failedSize) {
        int currentMaxSize = Math.max(failedSize.getWidth(), failedSize.getHeight());
        for (int value : MAX_SIZE_FALLBACK) {
            if (value < currentMaxSize) {
                // We found a smaller value to reduce the video size
                return value;
            }
        }
        // No fallback, fail definitively
        return 0;
    }

    private void encode(MediaCodec codec, Streamer streamer) throws IOException {
        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        long lastStallAdjustAtMs = 0L;
        int consecutiveStalls = 0;
        boolean dropUntilSyncFrame = false;
        long dropStartedAtMs = 0L;

        boolean eos;
        do {
            int outputBufferId = codec.dequeueOutputBuffer(bufferInfo, -1);
            try {
                eos = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                // On EOS, there might be data or not, depending on bufferInfo.size
                if (outputBufferId >= 0 && bufferInfo.size > 0) {
                    boolean isConfig = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    boolean isKeyFrame = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    if (!isConfig) {
                        // If this is not a config packet, then it contains a frame
                        firstFrameSent = true;
                        consecutiveErrors = 0;
                    }

                    long nowMs = SystemClock.elapsedRealtime();
                    if (dropUntilSyncFrame) {
                        if (isConfig || isKeyFrame || nowMs - dropStartedAtMs >= MAX_STALL_DROP_WAIT_MS) {
                            dropUntilSyncFrame = false;
                        } else {
                            continue;
                        }
                    }

                    ByteBuffer codecBuffer = codec.getOutputBuffer(outputBufferId);
                    long writeStartMs = SystemClock.elapsedRealtime();
                    streamer.writePacket(codecBuffer, bufferInfo);
                    long writeElapsedMs = SystemClock.elapsedRealtime() - writeStartMs;

                    if (!isConfig && firstFrameSent) {
                        if (writeElapsedMs >= STALL_WRITE_THRESHOLD_MS) {
                            consecutiveStalls++;
                            long finishMs = SystemClock.elapsedRealtime();
                            if (consecutiveStalls >= STALL_CONSECUTIVE_REQUIRED
                                    && finishMs - lastStallAdjustAtMs >= STALL_COOLDOWN_MS) {
                                lastStallAdjustAtMs = finishMs;
                                consecutiveStalls = 0;
                                if (adaptiveStall || wirelessTuning) {
                                    int currentBps = captureControl.getTargetBitRateOrDefault(videoBitRate);
                                    int reducedBps = Math.max(STALL_MIN_BITRATE, (int) (currentBps * 0.8));
                                    captureControl.setVideoBitrate(reducedBps);
                                    Ln.d("Write stall (" + writeElapsedMs + " ms); stepped bitrate to " + reducedBps + " bps");
                                }
                                if (writeElapsedMs >= SEVERE_STALL_DROP_THRESHOLD_MS) {
                                    dropUntilSyncFrame = true;
                                    dropStartedAtMs = finishMs;
                                    captureControl.requestSyncFrame();
                                }
                            }
                        } else if (writeElapsedMs < STALL_WRITE_THRESHOLD_MS / 2) {
                            consecutiveStalls = 0;
                        }
                    }
                }
            } finally {
                if (outputBufferId >= 0) {
                    codec.releaseOutputBuffer(outputBufferId, false);
                }
            }
        } while (!eos);
    }

    private static MediaCodec createMediaCodec(Codec codec, String encoderName) throws IOException, ConfigurationException {
        if (encoderName != null) {
            Ln.d("Creating encoder by name: '" + encoderName + "'");
            try {
                MediaCodec mediaCodec = MediaCodec.createByCodecName(encoderName);
                String mimeType = Codec.getMimeType(mediaCodec);
                if (!codec.getMimeType().equals(mimeType)) {
                    Ln.e("Video encoder type for \"" + encoderName + "\" (" + mimeType + ") does not match codec type (" + codec.getMimeType() + ")");
                    throw new ConfigurationException("Incorrect encoder type: " + encoderName);
                }
                return mediaCodec;
            } catch (IllegalArgumentException e) {
                Ln.e("Video encoder '" + encoderName + "' for " + codec.getName() + " not found\n" + LogUtils.buildVideoEncoderListMessage());
                throw new ConfigurationException("Unknown encoder: " + encoderName);
            } catch (IOException e) {
                Ln.e("Could not create video encoder '" + encoderName + "' for " + codec.getName() + "\n" + LogUtils.buildVideoEncoderListMessage());
                throw e;
            }
        }

        try {
            MediaCodec mediaCodec = MediaCodec.createEncoderByType(codec.getMimeType());
            Ln.d("Using video encoder: '" + mediaCodec.getName() + "'");
            return mediaCodec;
        } catch (IOException | IllegalArgumentException e) {
            Ln.e("Could not create default video encoder for " + codec.getName() + "\n" + LogUtils.buildVideoEncoderListMessage());
            throw e;
        }
    }

    private static boolean isIntraRefreshSupported(MediaCodecInfo.CodecCapabilities codecCaps) {
        return Build.VERSION.SDK_INT >= AndroidVersions.API_24_ANDROID_7_0
                && codecCaps != null
                && codecCaps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_IntraRefresh);
    }

    private static boolean hasOptionKey(List<CodecOption> codecOptions, String targetKey) {
        if (codecOptions == null) {
            return false;
        }
        for (CodecOption option : codecOptions) {
            if (targetKey.equals(option.getKey())) {
                return true;
            }
        }
        return false;
    }

    private static MediaFormat createFormat(
            String videoMimeType,
            int bitRate,
            float maxFps,
            List<CodecOption> codecOptions,
            boolean adaptiveMode,
            boolean enableIntraRefresh,
            boolean enableCbr
    ) {
        int nominalFps = maxFps > 0 ? Math.max(1, Math.round(maxFps)) : 60;
        MediaFormat format = new MediaFormat();
        format.setString(MediaFormat.KEY_MIME, videoMimeType);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
        if (enableCbr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            format.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
        }
        // Align KEY_FRAME_RATE with active maxFps so MediaCodec per-frame bit budgets scale cleanly below 60 FPS.
        format.setInteger(MediaFormat.KEY_FRAME_RATE, nominalFps);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_24_ANDROID_7_0) {
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
        }
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, adaptiveMode ? ADAPTIVE_I_FRAME_INTERVAL : DEFAULT_I_FRAME_INTERVAL);
        // Reduce continuous idle static re-encodes on adaptive wireless sessions while keeping OTG untouched.
        long repeatDelayUs = adaptiveMode ? ADAPTIVE_REPEAT_FRAME_DELAY_US : REPEAT_FRAME_DELAY_US;
        format.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, repeatDelayUs);
        if (enableIntraRefresh && Build.VERSION.SDK_INT >= AndroidVersions.API_24_ANDROID_7_0) {
            format.setInteger(MediaFormat.KEY_INTRA_REFRESH_PERIOD, Math.max(20, nominalFps));
        }
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_23_ANDROID_6_0) {
            // real-time priority
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
        }
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_26_ANDROID_8_0) {
            // output 1 frame as soon as 1 frame is queued
            format.setInteger(MediaFormat.KEY_LATENCY, 1);
        }
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_29_ANDROID_10) {
            // avoid lookahead B-frame reordering delay in live screen mirroring
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
        }
        if (maxFps > 0) {
            // The key existed privately before Android 10:
            // <https://android.googlesource.com/platform/frameworks/base/+/625f0aad9f7a259b6881006ad8710adce57d1384%5E%21/>
            // <https://github.com/Genymobile/scrcpy/issues/488#issuecomment-567321437>
            format.setFloat(KEY_MAX_FPS_TO_ENCODER, maxFps);
        }

        if (codecOptions != null) {
            for (CodecOption option : codecOptions) {
                String key = option.getKey();
                Object value = option.getValue();
                CodecUtils.setCodecOption(format, key, value);
                Ln.d("Video codec option set: " + key + " (" + value.getClass().getSimpleName() + ") = " + value);
            }
        }

        return format;
    }

    @Override
    public void start(TerminationListener listener) {
        thread = new Thread(() -> {
            // Some devices (Meizu) deadlock if the video encoding thread has no Looper
            // <https://github.com/Genymobile/scrcpy/issues/4143>
            Looper.prepare();

            try {
                streamCapture();
            } catch (ConfigurationException e) {
                // Do not print stack trace, a user-friendly error-message has already been logged
            } catch (IOException e) {
                // Broken pipe is expected on close, because the socket is closed by the client
                if (!IO.isBrokenPipe(e)) {
                    Ln.e("Video encoding error", e);
                }
            } finally {
                Ln.d("Screen streaming stopped");
                listener.onTerminated(true);
            }
        }, "video");
        thread.start();
    }

    @Override
    public void stop() {
        if (thread != null) {
            stopped.set(true);
            captureControl.reset(CaptureControl.RESET_REASON_TERMINATED);
        }
    }

    @Override
    public void join() throws InterruptedException {
        if (thread != null) {
            thread.join();
        }
    }
}
