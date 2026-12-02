package com.teleport.so2;

import android.app.Activity;
import android.graphics.Rect;
import android.view.Choreographer;
import android.view.Window;

import androidx.metrics.performance.JankStats;
import androidx.tracing.Trace;
import androidx.window.layout.WindowMetrics;
import androidx.window.layout.WindowMetricsCalculator;

import java.util.Locale;

public final class FramePacerMonitor {

    private static volatile boolean running = false;
    private static volatile float liveFps = 0f;
    private static volatile float liveFrameMs = 0f;
    private static volatile int jankFrames = 0;
    private static volatile int totalFrames = 0;
    private static volatile int windowWidth = 0;
    private static volatile int windowHeight = 0;

    private static long lastFrameNanos = 0L;
    private static long windowStartNanos = 0L;
    private static int framesInWindow = 0;
    private static JankStats jankStats = null;

    private static final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (lastFrameNanos > 0L) {
                long deltaNs = frameTimeNanos - lastFrameNanos;
                if (deltaNs > 1000000L && deltaNs < 250000000L) {
                    float ms = deltaNs / 1_000_000.0f;
                    liveFrameMs = (liveFrameMs <= 0f) ? ms : (liveFrameMs * 0.85f + ms * 0.15f);
                }
            }
            lastFrameNanos = frameTimeNanos;
            if (windowStartNanos == 0L) {
                windowStartNanos = frameTimeNanos;
            }
            framesInWindow++;
            long elapsed = frameTimeNanos - windowStartNanos;
            if (elapsed >= 500_000_000L) {
                liveFps = (framesInWindow * 1_000_000_000.0f) / (float) elapsed;
                framesInWindow = 0;
                windowStartNanos = frameTimeNanos;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private FramePacerMonitor() {}

    public static void attach(Activity activity) {
        if (activity == null) return;
        try {
            Trace.beginSection("SO2FramePacerAttach");
            try {
                WindowMetrics wm = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity);
                Rect b = wm.getBounds();
                windowWidth = b.width();
                windowHeight = b.height();
            } catch (Throwable ignored) {}

            Window w = activity.getWindow();
            if (w != null && jankStats == null) {
                try {
                    jankStats = JankStats.createAndTrack(w, frameData -> {
                        totalFrames++;
                        if (frameData != null && frameData.isJank()) {
                            jankFrames++;
                        }
                    });
                } catch (Throwable ignored) {}
            }
            resume();
        } catch (Throwable ignored) {
        } finally {
            try { Trace.endSection(); } catch (Throwable ignored) {}
        }
    }

    public static void resume() {
        try {
            if (jankStats != null) jankStats.setTrackingEnabled(true);
        } catch (Throwable ignored) {}
        if (!running) {
            running = true;
            lastFrameNanos = 0L;
            windowStartNanos = 0L;
            framesInWindow = 0;
            try {
                Choreographer.getInstance().postFrameCallback(frameCallback);
            } catch (Throwable ignored) {}
        }
    }

    public static void pause() {
        running = false;
        try {
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        } catch (Throwable ignored) {}
        try {
            if (jankStats != null) jankStats.setTrackingEnabled(false);
        } catch (Throwable ignored) {}
    }

    public static void detach() {
        pause();
        jankStats = null;
    }

    public static String getTelemetryJson() {
        int maxHz = TeleportEngine.getDeviceMaxRefreshRate();
        float fpsVal = liveFps > 1f ? liveFps : (float) maxHz;
        float msVal = liveFrameMs > 0.5f ? liveFrameMs : (1000.0f / Math.max(60, maxHz));
        float smoothPct = totalFrames > 0
                ? Math.max(0f, Math.min(100f, 100.0f * (1.0f - (jankFrames / (float) totalFrames))))
                : 99.5f;
        return String.format(Locale.US,
                "{\"fps\":%.0f,\"frame_ms\":%.1f,\"max_hz\":%d,\"smooth_pct\":%.1f,\"win_w\":%d,\"win_h\":%d}",
                fpsVal, msVal, maxHz, smoothPct, windowWidth, windowHeight);
    }
}
