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
            Trace.beginSection(StrVault.d(19936, new byte[]{73,-110,-40,105,38,-103,103,16,-93,35,17,27,70,18,-16,24,1,118,60}));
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
        // Choreographer/JankStats run in Teleport's own process. They measure
        // this app's UI frames, not a separate game's render loop. Never pretend
        // that the panel refresh rate is the game's measured FPS.
        float fpsVal = liveFps > 1f ? liveFps : 0f;
        float msVal = liveFrameMs > 0.5f ? liveFrameMs : 0f;
        float smoothPct = totalFrames > 0
                ? Math.max(0f, Math.min(100f, 100.0f * (1.0f - (jankFrames / (float) totalFrames))))
                : 0f;
        return String.format(Locale.US,
                StrVault.d(23533, new byte[]{50,96,49,27,102,-14,33,69,19,56,125,-83,2,27,41,30,93,-30,82,-87,-111,86,-24,-118,-55,-63,28,55,106,80,-9,36,97,62,59,97,-92,27,6,125,-74,42,-117,-93,-16,9,-81,-96,-89,-70,-62,-29,-90,76,-7,-69,27,55,18,-77,80,-96,-21,-27,-115,-92,117,-101,-6,-57,-101,19,-54,29,30,-40,-88,-12,-73,113}),
                fpsVal, msVal, maxHz, smoothPct, windowWidth, windowHeight);
    }
}
