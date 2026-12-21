package com.genymobile.scrcpy.video;

import android.media.MediaCodec;
import android.os.Build;
import android.os.Bundle;

public class CaptureControl {

    private static final int MIN_VIDEO_BITRATE = 100_000;
    private static final int MAX_VIDEO_BITRATE = 50_000_000;

    public static final int RESET_REASON_TERMINATED = 1;
    public static final int RESET_REASON_DISPLAY_PROPERTIES_CHANGED = 1 << 1;
    public static final int RESET_REASON_CLIENT_RESET = 1 << 2;
    public static final int RESET_REASON_CLIENT_RESIZED = 1 << 3;

    private int reset = 0;
    private int targetBitRate = 0;
    private int targetMaxSize = -1;
    private float targetMaxFps = -1f;
    private boolean constraintsDirty = false;

    // Current instance of MediaCodec to "interrupt" on reset
    private MediaCodec runningMediaCodec;

    public synchronized void initDefaultsIfUnset(int maxSize, float maxFps, int bitRate) {
        if (targetMaxSize < 0) {
            targetMaxSize = maxSize;
        }
        if (targetMaxFps < 0f) {
            targetMaxFps = maxFps;
        }
        if (targetBitRate <= 0) {
            targetBitRate = bitRate;
        }
    }

    public synchronized boolean isResetRequested() {
        return reset != 0;
    }

    public synchronized int consumeReset() {
        int value = reset;
        reset = 0;
        return value;
    }

    public synchronized void reset(int reason) {
        assert reason != 0;
        reset |= reason;
        if (runningMediaCodec != null) {
            try {
                runningMediaCodec.signalEndOfInputStream();
            } catch (IllegalStateException e) {
                // ignore
            }
        }
    }

    public synchronized void setRunningMediaCodec(MediaCodec runningMediaCodec) {
        this.runningMediaCodec = runningMediaCodec;
    }

    public synchronized int getTargetBitRateOrDefault(int initialBitRate) {
        if (targetBitRate <= 0) {
            targetBitRate = initialBitRate;
        }
        return targetBitRate;
    }

    public synchronized int getTargetMaxSizeOrDefault(int initialMaxSize) {
        return targetMaxSize >= 0 ? targetMaxSize : initialMaxSize;
    }

    public synchronized float getTargetMaxFpsOrDefault(float initialMaxFps) {
        return targetMaxFps >= 0f ? targetMaxFps : initialMaxFps;
    }

    public synchronized boolean consumeConstraintsDirty() {
        boolean dirty = constraintsDirty;
        constraintsDirty = false;
        return dirty;
    }

    public synchronized boolean setVideoConstraints(int maxSize, float maxFps, int bitRate) {
        return setVideoConstraints(maxSize, maxFps, bitRate, true);
    }

    public synchronized boolean setVideoConstraints(int maxSize, float maxFps, int bitRate, boolean resetOnFpsChange) {
        int clampedBitRate = Math.max(MIN_VIDEO_BITRATE, Math.min(MAX_VIDEO_BITRATE, bitRate));
        int nextMaxSize = Math.max(0, maxSize);
        float nextMaxFps = Math.max(0f, maxFps);
        boolean sizeChanged = targetMaxSize >= 0 && nextMaxSize != targetMaxSize;
        boolean fpsChanged = targetMaxFps >= 0f && Math.abs(nextMaxFps - targetMaxFps) > 0.1f;
        targetMaxSize = nextMaxSize;
        targetMaxFps = nextMaxFps;
        if (sizeChanged) {
            constraintsDirty = true;
        }
        if (sizeChanged || (fpsChanged && resetOnFpsChange)) {
            targetBitRate = clampedBitRate;
            return true;
        }
        setVideoBitrate(clampedBitRate);
        return false;
    }

    public synchronized boolean setVideoBitrate(int bitRate) {
        int clamped = Math.max(MIN_VIDEO_BITRATE, Math.min(MAX_VIDEO_BITRATE, bitRate));
        targetBitRate = clamped;
        if (runningMediaCodec == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            return false;
        }
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, clamped);
            runningMediaCodec.setParameters(params);
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public synchronized void requestSyncFrame() {
        if (runningMediaCodec == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            return;
        }
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            runningMediaCodec.setParameters(params);
        } catch (IllegalStateException e) {
            // ignore
        }
    }
}
