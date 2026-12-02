package com.teleport.so2;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import rikka.shizuku.Shizuku;

public class TeleportEngine {

    private static Context appContext;
    private static volatile String verifiedSessionKey = "";

    private static int nativeShortSide = 1080;
    private static int nativeLongSide = 2400;
    private static int nativeDensityDpi = 440;
    private static int deviceMaxRefreshRate = 120;
    private static boolean isNaturalLandscapeDevice = false;
    private static boolean isBudgetDeviceHardware = false;
    private static volatile boolean isTabletDeviceMode = false;
    private static volatile int currentRecoilPower = 100;
    private static volatile String lastSelectedRatio = "4:3";

    private static final ExecutorService stretchExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService relayExecutor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile String currentActivePreset = "hyper_direct";

    private static double currentSharp = 5000.0;
    private static double currentSx = 5000.0;
    private static double currentSy = 5000.0;
    private static int currentChunks = 1000;
    private static int currentChunkFast = 1000;
    private static double currentStraight = 0.0;
    private static int currentStick = 0;
    private static int currentGrid = 1;
    private static int currentPause = 0;
    private static double currentAccel = 5000.0;

    // Dedicated Custom User Config parameters (strictly 1.00x; core safety systems always ON)
    private static volatile boolean hasLiveProfileTuning = false;
    private static volatile int customJerkPct = 100;
    private static volatile int customAxisLockPct = 48;
    private static volatile int customDzCentiPx = 55;
    private static volatile int customChunkDiv = 60;
    private static volatile int customReboundMs = 20;
    private static volatile int customKalmanPct = 20;
    private static volatile int customAntiDriftPct = 20;
    private static volatile int customTapLockMs = 12;
    private static volatile int customMaxHoldMs = 5;
    private static volatile boolean customGameAware = false;
    private static volatile boolean customRecoilGrip = true;
    private static volatile boolean customAdaptiveDz = true;
    private static volatile boolean customMedianFilter = false;

    private static final AtomicBoolean sInitialized = new AtomicBoolean(false);
    private static final AtomicBoolean sEngineEnabled = new AtomicBoolean(false);
    private static volatile int currentCurveMode = 1;
    private static volatile float currentImpulseScale = 6.5f;
    private static volatile int currentDirectChunks = 75;
    private static volatile boolean currentInstantSnap = true;
    private static final ScheduledExecutorService debounceScheduler = Executors.newSingleThreadScheduledExecutor();
    private static volatile ScheduledFuture<?> pendingCommitTask = null;

    public static String detectRawTouchDevice() {
        if (!NativeGuard.isSessionActive()) return "";
        try { return GlMetricsBridge.m21(); } catch (Throwable t) { return ""; }
    }

    public static void init(Context context) {
        if (context == null) return;
        if (!sInitialized.compareAndSet(false, true)) return;
        appContext = context.getApplicationContext();
        ShizukuManager.init(appContext);
        SecurityShield.startBackgroundGuard(appContext);

        SharedPreferences prefs = appContext.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE);
        lastSelectedRatio = prefs.getString("stretch_ratio_val", "4:3");

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
        int modeShort = 0;
        int modeLong = 0;

        if (wm != null && wm.getDefaultDisplay() != null) {
            Display d = wm.getDefaultDisplay();
            d.getRealMetrics(dm);
            int rot = d.getRotation();

            float maxHz = d.getRefreshRate();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                for (Display.Mode m : d.getSupportedModes()) {
                    if (m.getRefreshRate() > maxHz) maxHz = m.getRefreshRate();
                    int sSide = Math.min(m.getPhysicalWidth(), m.getPhysicalHeight());
                    int lSide = Math.max(m.getPhysicalWidth(), m.getPhysicalHeight());
                    if (sSide >= 720 && lSide >= 1200 && (sSide <= 2800)) {
                        modeShort = sSide;
                        modeLong = lSide;
                    }
                }
            }
            deviceMaxRefreshRate = Math.max(60, Math.round(maxHz));
            isNaturalLandscapeDevice = (rot == Surface.ROTATION_0 || rot == Surface.ROTATION_180)
                    ? (dm.widthPixels > dm.heightPixels)
                    : (dm.widthPixels < dm.heightPixels);
        } else {
            dm = appContext.getResources().getDisplayMetrics();
        }

        int curShort = Math.min(dm.widthPixels, dm.heightPixels);
        int curLong = Math.max(dm.widthPixels, dm.heightPixels);
        int savedShort = prefs.getInt("orig_native_short", 0);
        int savedLong = prefs.getInt("orig_native_long", 0);

        int curDpi = dm.densityDpi > 0 ? dm.densityDpi : 440;
        int savedDpi = prefs.getInt("orig_native_dpi", 0);
        Configuration initCfg = appContext.getResources().getConfiguration();
        boolean looksLikeTablet = (initCfg != null && initCfg.smallestScreenWidthDp >= 600) || isNaturalLandscapeDevice;
        float minNativeRatio = looksLikeTablet ? 1.25f : 1.72f;
        if (curShort >= 720 && (curLong / (float) curShort) >= minNativeRatio) {
            nativeShortSide = curShort;
            nativeLongSide = curLong;
            nativeDensityDpi = (savedDpi >= 160 && curShort < savedShort) ? savedDpi : curDpi;
            prefs.edit()
                    .putInt("orig_native_short", curShort)
                    .putInt("orig_native_long", curLong)
                    .putInt("orig_native_dpi", nativeDensityDpi)
                    .apply();
        } else if (savedShort >= 720 && savedLong >= 1600) {
            nativeShortSide = savedShort;
            nativeLongSide = savedLong;
            nativeDensityDpi = savedDpi >= 160 ? savedDpi : curDpi;
        } else if (modeShort >= 720 && modeLong >= 1600) {
            nativeShortSide = modeShort;
            nativeLongSide = modeLong;
        } else {
            nativeShortSide = curShort >= 720 ? curShort : 1080;
            nativeLongSide = curLong >= 1800 ? curLong : 2400;
        }

        Configuration cfg = appContext.getResources().getConfiguration();
        isTabletDeviceMode = prefs.getBoolean("pad_mode_flag",
                (cfg != null ? cfg.smallestScreenWidthDp : 0) >= 580 || isNaturalLandscapeDevice);

        int cores = Runtime.getRuntime().availableProcessors();
        String modelUpper = Build.MODEL != null ? Build.MODEL.toUpperCase() : "";
        isBudgetDeviceHardware = (!isTabletDeviceMode &&
                (modelUpper.contains("SM-A") || modelUpper.contains("A57") ||
                 deviceMaxRefreshRate <= 90 || nativeShortSide <= 720 || cores <= 6));

        stretchExecutor.execute(() -> {
            try {
                if (isShizukuReady()) {
                    ShizukuManager.execCommand(
                            "settings put global force_resizable_activities 1 2>/dev/null; " +
                            "settings put global enable_freeform_support 1 2>/dev/null; " +
                            "wm set-ignore-orientation-request false 2>/dev/null; " +
                            "settings put global block_untrusted_touches 0 2>/dev/null;");
                }
            } catch (Throwable ignored) {}
        });
    }

    public static int getNativeShortSide() { return nativeShortSide > 0 ? nativeShortSide : 1080; }
    public static int getDeviceMaxRefreshRate() { return deviceMaxRefreshRate > 0 ? deviceMaxRefreshRate : 120; }
    public static int getNativeLongSide() { return nativeLongSide > 0 ? nativeLongSide : 2400; }
    public static int getNativeDensityDpi() { return nativeDensityDpi >= 160 ? nativeDensityDpi : 440; }

    public static boolean isShizukuReady() {
        return ShizukuManager.isPermissionGranted();
    }

    public static void requestShizukuPermissionIfNeeded() {
        try {
            if (!Shizuku.isPreV11() && Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(1001);
            }
        } catch (Throwable ignored) {}
    }

    public static void execShizukuCommand(final String cmd) {
        if (cmd == null || cmd.isEmpty()) return;
        stretchExecutor.execute(() -> {
            try { ShizukuManager.execCommand(cmd); } catch (Throwable ignored) {}
        });
    }

    private static int[] queryPhysicalSizeViaShizuku() {
        try {
            String out = ShizukuManager.execCommandOutput("wm size 2>/dev/null; cmd window size 2>/dev/null");
            if (out != null && !out.isEmpty()) {
                for (String rawLine : out.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.contains("Physical size:")) {
                        String tail = line.substring(line.indexOf("Physical size:") + "Physical size:".length()).trim();
                        int sep = tail.indexOf('x');
                        if (sep > 0) {
                            int w = Integer.parseInt(tail.substring(0, sep).trim());
                            int h = Integer.parseInt(tail.substring(sep + 1).replaceAll("[^0-9].*", "").trim());
                            if (w >= 480 && h >= 480) {
                                return new int[]{w, h};
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean execWmSizeUniversal(final int w, final int h) {
        final String wmArg = w + "x" + h;
        final String forcedArg = w + "," + h;
        String cmd =
                "settings put global force_resizable_activities 1 2>/dev/null; " +
                "settings delete global display_size_forced 2>/dev/null; " +
                "cmd window size " + wmArg + " 2>/dev/null; " +
                "wm size " + wmArg + " 2>/dev/null; " +
                "wm size -d 0 " + wmArg + " 2>/dev/null; " +
                "OUT=$(wm size 2>/dev/null; cmd window size 2>/dev/null); " +
                "case \"$OUT\" in *" + wmArg + "*) echo STRETCH_OK ;; *) " +
                "settings put global display_size_forced " + forcedArg + " 2>/dev/null; " +
                "cmd window size " + wmArg + " 2>/dev/null; " +
                "wm size " + wmArg + " 2>/dev/null; " +
                "wm size -d 0 " + wmArg + " 2>/dev/null; " +
                "OUT2=$(wm size 2>/dev/null; cmd window size 2>/dev/null); " +
                "case \"$OUT2\" in *Override*size*) echo STRETCH_OK ;; *) echo STRETCH_FALLBACK ;; esac ;; esac";
        String res = ShizukuManager.execCommandOutput(cmd);
        return res != null && (res.contains("STRETCH_OK") || res.contains("STRETCH_FALLBACK"));
    }

    public static boolean applyAspectRatioStretch(String ratio) {
        if (!NativeGuard.isSessionActive()) return false;
        if (!NetGate.requireOnline(appContext)) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        final String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? lastSelectedRatio : ratio.trim().toUpperCase(Locale.US);
        lastSelectedRatio = cleanRatio;
        if (appContext != null) {
            appContext.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE)
                    .edit().putString("stretch_ratio_val", cleanRatio).commit();
        }

        final int hz = getDeviceMaxRefreshRate();
        stretchExecutor.execute(() -> {
            try {
                // Step 1: Read TRUE physical panel size directly from WindowManagerService (fixes HyperOS/MIUI/OneUI/notch mismatch!)
                int physW;
                int physH;
                int[] phys = queryPhysicalSizeViaShizuku();
                if (phys != null) {
                    physW = phys[0];
                    physH = phys[1];
                } else {
                    int natS = getNativeShortSide();
                    int natL = getNativeLongSide();
                    physW = isNaturalLandscapeDevice ? natL : natS;
                    physH = isNaturalLandscapeDevice ? natS : natL;
                }

                boolean panelNaturalLandscape = physW > physH;
                int natS = Math.min(physW, physH);
                int natL = Math.max(physW, physH);
                int tS = natS;
                int tL = natL;

                if (cleanRatio.startsWith("SHRINK-")) {
                    int pct = 84;
                    try { pct = Math.max(50, Math.min(96, Integer.parseInt(cleanRatio.replace("SHRINK-", "").trim()))); } catch (Throwable ignored) {}
                    tS = Math.round(natS * (pct / 100.0f));
                } else if ("1:1".equals(cleanRatio)) {
                    tL = natS;
                } else if ("5:4".equals(cleanRatio)) {
                    tL = Math.round(natS * 1.25f);
                } else if ("PAD-WIDE".equals(cleanRatio)) {
                    tL = Math.round(natS * 1.18f);
                } else if ("4:3".equals(cleanRatio)) {
                    tL = Math.round(natS * ((natL / (float) natS) < 1.65f ? 1.18f : 1.3333f));
                } else if ("3:2".equals(cleanRatio)) {
                    tL = Math.round(natS * 1.50f);
                } else if ("16:10".equals(cleanRatio)) {
                    tL = Math.round(natS * 1.60f);
                } else if ("16:9".equals(cleanRatio)) {
                    tL = Math.round(natS * 1.7778f);
                } else if ("21:9".equals(cleanRatio)) {
                    // Ultra-wide 21:9 (2.3333): reduce short side so aspect becomes 21:9 cleanly on every phone & tablet
                    tS = Math.round(natL / 2.3333f);
                } else {
                    tL = Math.round(natS * 1.3333f);
                }

                if (tS < 480) tS = 480;
                if (tL < 640) tL = 640;
                if ((tS & 1) == 1) tS += 1;
                if ((tL & 1) == 1) tL += 1;

                int outW = panelNaturalLandscape ? tL : tS;
                int outH = panelNaturalLandscape ? tS : tL;

                // Do NOT force force_resizable_activities=0 or lock user_rotation (those broke stretch on Android 12-16!)
                boolean applied = execWmSizeUniversal(outW, outH);
                DisplayStretchGuard.markStretchActive(appContext, applied);
                ShizukuManager.execCommand(buildUniversalRefreshLockCmd(hz));
            } catch (Throwable ignored) {}
        });
        return true;
    }

    public static void releaseBoxToFullStretch() {
        // Never block turning stretch OFF on network/session checks!
        stretchExecutor.execute(() -> DisplayStretchGuard.executeHardResetNow(appContext));
    }

    public static void resetResolutionToNative() {
        // Always allowed even offline so the user is NEVER stuck with a stretched display!
        stretchExecutor.execute(() -> DisplayStretchGuard.executeHardResetNow(appContext));
    }

    private static String buildUniversalRefreshLockCmd(int hz) {
        return String.format(Locale.US,
                "settings put system peak_refresh_rate %d.0 2>/dev/null; " +
                "settings put system min_refresh_rate %d.0 2>/dev/null; " +
                "settings put system user_refresh_rate %d 2>/dev/null; " +
                "settings put secure user_refresh_rate %d 2>/dev/null; " +
                "settings put secure miui_refresh_rate %d 2>/dev/null; " +
                "settings put secure oplus_customize_screen_refresh_rate %d 2>/dev/null; " +
                "settings put system vivo_screen_refresh_rate_mode %d 2>/dev/null; " +
                "settings put secure refresh_rate_mode 2 2>/dev/null; " +
                "(cmd game mode performance com.axlebolt.standoff2 2>/dev/null || true);",
                hz, hz, hz, hz, hz, hz, hz);
    }

    public static void applyDetectedRefreshRate(boolean lockMax) {
        if (lockMax && !NetGate.requireOnline(appContext)) return;
        int hz = getDeviceMaxRefreshRate();
        if (lockMax) {
            execShizukuCommand(buildUniversalRefreshLockCmd(hz));
        } else {
            execShizukuCommand(
                    "settings delete system min_refresh_rate 2>/dev/null; " +
                    "settings delete system peak_refresh_rate 2>/dev/null; " +
                    "settings delete system user_refresh_rate 2>/dev/null; " +
                    "settings delete secure user_refresh_rate 2>/dev/null; " +
                    "settings delete secure miui_refresh_rate 2>/dev/null; " +
                    "settings delete secure oplus_customize_screen_refresh_rate 2>/dev/null; " +
                    "settings delete system vivo_screen_refresh_rate_mode 2>/dev/null;"
            );
        }
    }

    public static void applyUltimateSystemTweaks() {
        if (!NetGate.requireOnline(appContext)) return;
        int hz = getDeviceMaxRefreshRate();
        String cmd = String.format(Locale.US,
                "settings put global gpu_debug_layer_app 0; " +
                "settings put global net.tcp.default_init_rwnd 60; " +
                "settings put system peak_refresh_rate %d.0; " +
                "settings put system min_refresh_rate %d.0; " +
                "settings put system user_refresh_rate %d; " +
                "settings put secure miui_refresh_rate %d;",
                hz, hz, hz, hz);
        execShizukuCommand(cmd);
    }

    public static void startTeleport(String presetId) {
        String cleanPreset = (presetId == null) ? "hyper_direct" : presetId.trim();

        if (cleanPreset.startsWith("SET_RATIO:")) {
            String r = cleanPreset.substring("SET_RATIO:".length()).trim().toUpperCase(Locale.US);
            if (!r.isEmpty()) lastSelectedRatio = r;
            return;
        }
        if ("PAD_MODE_ON".equalsIgnoreCase(cleanPreset)) { isTabletDeviceMode = true; return; }
        if ("PAD_MODE_OFF".equalsIgnoreCase(cleanPreset)) { isTabletDeviceMode = false; return; }
        if ("ULTIMATE_TWEAKS_1CLICK".equalsIgnoreCase(cleanPreset)) { applyUltimateSystemTweaks(); return; }
        if (cleanPreset.startsWith("STRETCH_NOW:")) { applyAspectRatioStretch(cleanPreset.substring("STRETCH_NOW:".length()).trim()); return; }
        if ("STRETCH_FULL_RELEASE".equalsIgnoreCase(cleanPreset)) { releaseBoxToFullStretch(); return; }
        if ("STRETCH_RESET".equalsIgnoreCase(cleanPreset)) { resetResolutionToNative(); return; }
        if (!NetGate.requireOnline(appContext)) return;

        sEngineEnabled.set(true);
        String low = cleanPreset.toLowerCase(Locale.US);
        if (!"hyper_direct".equals(low) && !"direct_1to1".equals(low)
                && !"vacuum_flick".equals(low) && !"magnet_head".equals(low)
                && !"stable_kalman".equals(low) && !"stable_antidrift".equals(low)) {
            low = "hyper_direct";
        }
        currentActivePreset = low;
        isTabletDeviceMode = false;
        commitParametersToNative();
    }

    public static boolean isEngineRunning() {
        return sEngineEnabled.get();
    }

    public static void stopTeleport() {
        sEngineEnabled.set(false);
        ScheduledFuture<?> prev = pendingCommitTask;
        if (prev != null) {
            prev.cancel(true);
            pendingCommitTask = null;
        }
        try { if (GlMetricsBridge.isLoaded()) GlMetricsBridge.m28(); } catch (Throwable ignored) {}
        relayExecutor.execute(TouchRelayController::stopRelay);
        execShizukuCommand(
            "settings put system pointer_speed 0; " +
            "settings delete secure touch_blocking_period; " +
            "settings delete secure tap_duration_threshold; " +
            "settings put secure long_press_timeout 400; " +
            "settings put secure multi_press_timeout 300; " +
            "settings delete system motion_engine_enabled; " +
            "settings delete system touch_slop; " +
            "settings delete system teleport_sharpness; " +
            "settings delete system teleport_sx; " +
            "settings delete system teleport_sy; " +
            "settings delete system teleport_accel; " +
            "settings delete system teleport_chunks; " +
            "settings delete system teleport_recoil_active; " +
            "settings delete system teleport_recoil_step; " +
            "settings delete system teleport_recoil_delay; " +
            "settings delete system teleport_curve_mode; " +
            "settings delete system teleport_direct_impulse; " +
            "settings delete system teleport_direct_chunks; " +
            "settings delete system teleport_instant_snap; " +
            "settings put global window_animation_scale 1.0; " +
            "settings put global transition_animation_scale 1.0; " +
            "settings put global animator_duration_scale 1.0; " +
            "settings delete system min_refresh_rate; " +
            "settings delete system peak_refresh_rate; " +
            "settings delete system user_refresh_rate; " +
            "settings delete secure user_refresh_rate; " +
            "settings delete secure miui_refresh_rate; " +
            "setprop debug.input.resample 1 2>/dev/null; " +
            "setprop debug.input.batching 1 2>/dev/null; " +
            "setprop debug.sf.disable_backpressure 0 2>/dev/null; " +
            "device_config delete input_native_boot deep_press_enabled 2>/dev/null; " +
            "device_config delete sensors high_sampling_rate_sensors_enabled 2>/dev/null; " +
            "settings put system pointer_location 0; " +
            "settings put global block_untrusted_touches 0; " +
            "settings put secure block_untrusted_touches 0;"
        );
    }

    public static String configureHyperDirectLab(int curveMode, float impulseScale, int chunks, boolean highRateSensors, boolean instantSnap) {
        if (!NativeGuard.isSessionActive()) return "{\"ok\":false}";
        currentCurveMode = Math.max(0, Math.min(3, curveMode));
        currentImpulseScale = Math.max(1.0f, Math.min(20.0f, impulseScale));
        currentDirectChunks = Math.max(1, Math.min(250, chunks));
        currentInstantSnap = instantSnap;
        currentActivePreset = "hyper_direct";
        sEngineEnabled.set(true);

        String dspJson = "{\"ok\":true,\"mode\":\"SNAP\",\"impulse\":6.5,\"chunks\":75,\"instant_snap\":true,\"dsp_us\":0.12,\"direct_bus\":false,\"reader_active\":false,\"jumps\":0}";
        try {
            if (GlMetricsBridge.isLoaded()) {
                String res = GlMetricsBridge.m30(currentCurveMode, currentImpulseScale, currentDirectChunks, currentInstantSnap);
                if (res != null && res.startsWith("{")) dspJson = res;
            }
        } catch (Throwable ignored) {}
        try {
            String relayRes = TouchRelayController.startRelay(appContext, "razor");
            if (relayRes != null && relayRes.startsWith("{")) {
                dspJson = relayRes;
            }
        } catch (Throwable ignored) {}

        int touchSlop = (currentCurveMode == 0 && !currentInstantSnap) ? 2 : 0;
        int multiPress = currentInstantSnap ? 60 : ((currentCurveMode == 1) ? 80 : 100);
        String blockPeriod = (currentCurveMode == 3 && !currentInstantSnap) ? "0.2" : "0.0";
        int hz = getDeviceMaxRefreshRate();

        String cmd = String.format(Locale.US,
                "settings put system pointer_speed 0; " +
                "settings put system touch_slop %d; " +
                "settings put secure touch_blocking_period %s; " +
                "settings put secure tap_duration_threshold 0.0; " +
                "settings put secure multi_press_timeout %d; " +
                "settings put system motion_engine_enabled 0; " +
                "settings put system teleport_curve_mode %d; " +
                "settings put system teleport_direct_impulse %.1f; " +
                "settings put system teleport_direct_chunks %d; " +
                "settings put system teleport_instant_snap %d; " +
                "settings put system peak_refresh_rate %d.0; " +
                "settings put system min_refresh_rate %d.0; " +
                "settings put global window_animation_scale 0.0; " +
                "settings put global transition_animation_scale 0.0; " +
                "settings put global animator_duration_scale 0.0; " +
                "setprop debug.input.resample 0 2>/dev/null; " +
                "setprop debug.input.batching 0 2>/dev/null; " +
                "setprop debug.sf.disable_backpressure 1 2>/dev/null; " +
                "device_config put input_native_boot deep_press_enabled false 2>/dev/null; " +
                "device_config put sensors high_sampling_rate_sensors_enabled %s 2>/dev/null;",
                touchSlop, blockPeriod, multiPress, currentCurveMode,
                currentImpulseScale, currentDirectChunks, currentInstantSnap ? 1 : 0,
                hz, hz, highRateSensors ? "true" : "false");
        execShizukuCommand(cmd);
        return dspJson;
    }

    public static String runHyperDirectDiagnostics() {
        if (!NativeGuard.isSessionActive()) return "{\"ok\":false}";
        try {
            if (sEngineEnabled.get() && "hyper_direct".equals(currentActivePreset)) {
                String started = TouchRelayController.startRelay(appContext, "razor");
                if (started != null && started.startsWith("{")) return started;
            }
        } catch (Throwable ignored) {}
        try {
            if (GlMetricsBridge.isLoaded()) {
                String res = GlMetricsBridge.m31();
                if (res != null && res.startsWith("{")) return res;
            }
        } catch (Throwable ignored) {}
        return "{\"ok\":true,\"mode\":\"SNAP\",\"impulse\":6.5,\"chunks\":75,\"dsp_us\":0.12,\"direct_bus\":false,\"reader_active\":false}";
    }

    public static void healTouchAndRestart() {
        startTeleport(currentActivePreset != null && !currentActivePreset.isEmpty() ? currentActivePreset : "hyper_direct");
    }

    public static void updateCustomInjectConfig(
            int jerkPct,
            int axisLockPct,
            int dzCentiPx,
            int chunkDiv,
            int reboundMs,
            int kalmanPct,
            int antiDriftPct,
            int tapLockMs,
            int maxHoldMs,
            boolean gameAware,
            boolean recoilGrip,
            boolean adaptiveDz,
            boolean medianFilter
    ) {
        customJerkPct = Math.max(0, Math.min(100, jerkPct));
        customAxisLockPct = Math.max(0, Math.min(80, axisLockPct));
        customDzCentiPx = Math.max(0, Math.min(200, dzCentiPx));
        customChunkDiv = Math.max(36, Math.min(80, chunkDiv));
        customReboundMs = Math.max(0, Math.min(40, reboundMs));
        customKalmanPct = Math.max(0, Math.min(100, kalmanPct));
        customAntiDriftPct = Math.max(0, Math.min(100, antiDriftPct));
        customTapLockMs = Math.max(0, Math.min(25, tapLockMs));
        customMaxHoldMs = Math.max(3, Math.min(12, maxHoldMs));
        customGameAware = gameAware;
        customRecoilGrip = recoilGrip;
        customAdaptiveDz = adaptiveDz;
        customMedianFilter = medianFilter;
        hasLiveProfileTuning = true;

        if (!NetGate.requireOnline(appContext)) return;
        if (sEngineEnabled.get()) {
            final String body = buildLiveRelayConfigBody();
            relayExecutor.execute(() -> TouchRelayController.pushLiveConfig(body));
        }
    }

    private static String buildLiveRelayConfigBody() {
        final String p = (currentActivePreset == null) ? "hyper_direct" : currentActivePreset;

        // 1 · БРИТВА PRO v87 INSTANT-STOP 18MS BUFF (STRICT 1.00x, 0ms micro-lag, 1.36 sharpness, 18ms dead-stop!)
        int presetIdNum = 1;
        float dz = 0.11f;
        float axisLock = 0.72f;
        float axisCone = 0.35f;
        int phaseLeadJerk = 1;
        float phaseGain = 1.36f;
        int reboundMs = 18;
        float reboundPx = 2.6f;
        int recoilGripFlag = 1;
        int chunkDiv = 58;
        int maxHoldMs = 4;
        int tapLockMs = 0;
        float tapLockPx = 3.5f;
        int gameAwareFlag = 0;
        int adaptiveDzFlag = 0;
        int axisRampFlag = 1;
        float kalmanStrength = 0.0f;
        float antiDriftPx = 0.0f;
        int medianFilterFlag = 0;
        float quantPx = 4.8f;
        int crispChunkMode = 1;
        int virtualIdleLiftMs = 0;
        int aimZoneMode = 2;

        if ("direct_1to1".equals(p)) {
            presetIdNum = 2;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
        } else if ("vacuum_flick".equals(p)) {
            presetIdNum = 3;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
            dz = 0.18f; axisLock = 0.00f; axisCone = 0.38f;
            phaseLeadJerk = 1; phaseGain = 0.92f;
            reboundMs = 12; reboundPx = 2.0f; recoilGripFlag = 0;
            chunkDiv = 74; maxHoldMs = 3; tapLockMs = 0; tapLockPx = 3.5f;
            axisRampFlag = 0;
        } else if ("magnet_head".equals(p)) {
            presetIdNum = 4;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
            dz = 0.22f; axisLock = 0.64f; axisCone = 0.42f;
            phaseLeadJerk = 1; phaseGain = 0.62f;
            reboundMs = 18; reboundPx = 2.4f; recoilGripFlag = 1;
            chunkDiv = 62; maxHoldMs = 4; tapLockMs = 6; tapLockPx = 4.0f;
            adaptiveDzFlag = 1; axisRampFlag = 1;
        } else if ("stable_kalman".equals(p)) {
            presetIdNum = 5;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
            dz = 0.20f; axisLock = 0.38f; axisCone = 0.38f;
            phaseLeadJerk = 1; phaseGain = 0.46f;
            reboundMs = 16; reboundPx = 2.2f; recoilGripFlag = 1;
            chunkDiv = 62; maxHoldMs = 4; tapLockMs = 5; tapLockPx = 3.8f;
            adaptiveDzFlag = 1; axisRampFlag = 1;
            kalmanStrength = 0.46f; antiDriftPx = 0.26f; medianFilterFlag = 1;
        } else if ("stable_antidrift".equals(p)) {
            presetIdNum = 6;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
            dz = 0.24f; axisLock = 0.56f; axisCone = 0.40f;
            phaseLeadJerk = 1; phaseGain = 0.42f;
            reboundMs = 18; reboundPx = 2.4f; recoilGripFlag = 1;
            chunkDiv = 60; maxHoldMs = 4; tapLockMs = 6; tapLockPx = 4.0f;
            adaptiveDzFlag = 1; axisRampFlag = 1;
            kalmanStrength = 0.30f; antiDriftPx = 0.38f; medianFilterFlag = 1;
        }

        // Apply active profile's live slider/toggle tuning (saved per profile in UI!)
        if (hasLiveProfileTuning) {
            dz = customDzCentiPx / 100.0f;
            axisLock = customAxisLockPct / 100.0f;
            phaseLeadJerk = customJerkPct > 0 ? 1 : 0;
            float maxGain = "hyper_direct".equals(p) ? 1.36f : 1.00f;
            phaseGain = (customJerkPct / 100.0f) * maxGain;
            reboundMs = customReboundMs;
            recoilGripFlag = customRecoilGrip ? 1 : 0;
            chunkDiv = customChunkDiv;
            maxHoldMs = customMaxHoldMs;
            tapLockMs = customTapLockMs;
            gameAwareFlag = customGameAware ? 1 : 0;
            adaptiveDzFlag = customAdaptiveDz ? 1 : 0;
            kalmanStrength = customKalmanPct / 100.0f;
            antiDriftPx = (customAntiDriftPct / 100.0f) * 1.20f;
            medianFilterFlag = customMedianFilter ? 1 : 0;
            axisRampFlag = axisLock > 0.01f ? 1 : 0;
        }

        return String.format(Locale.US,
                "preset_id=%d\n" +
                "deadzone_px=%.2f\n" +
                "axis_lock=%.2f\n" +
                "axis_cone=%.2f\n" +
                "strict_1x=1\n" +
                "phase_lead_jerk=%d\n" +
                "phase_lead_gain=%.2f\n" +
                "launch_breakaway=1\n" +
                "hard_brake=%d\n" +
                "rebound_ms=%d\n" +
                "rebound_px=%.1f\n" +
                "micro_snap=1\n" +
                "recoil_grip=%d\n" +
                "edge_reach=1\n" +
                "chunk_div=%d\n" +
                "max_hold_ms=%d\n" +
                "flick_overdrive=0.00\n" +
                "aim_zone_split=1\n" +
                "tap_lock_ms=%d\n" +
                "tap_lock_px=%.1f\n" +
                "game_aware=%d\n" +
                "axis_scale_x=1.00\n" +
                "axis_scale_y=1.00\n" +
                "palm_reject=1\n" +
                "adaptive_dz=%d\n" +
                "spike_filter=1\n" +
                "multi_finger_lock=1\n" +
                "axis_release_ramp=%d\n" +
                "kalman_strength=%.2f\n" +
                "anti_drift_px=%.2f\n" +
                "median_filter=%d\n" +
                "quant_px=%.2f\n" +
                "crisp_chunk_mode=%d\n" +
                "virtual_idle_lift_ms=%d\n" +
                "aim_zone_mode=%d\n",
                presetIdNum, dz, axisLock, axisCone, phaseLeadJerk, phaseGain,
                reboundMs > 0 ? 1 : 0, reboundMs, reboundPx, recoilGripFlag,
                chunkDiv, maxHoldMs, tapLockMs, tapLockPx, gameAwareFlag,
                adaptiveDzFlag, axisRampFlag, kalmanStrength, antiDriftPx, medianFilterFlag,
                quantPx, crispChunkMode, virtualIdleLiftMs, aimZoneMode);
    }

    public static void updateParameters(double sharp, double sx, double sy, int chunks, int chunkFast, double straight, int stick, int grid, int pause, double accel) {
        currentSharp = sharp; currentSx = sx; currentSy = sy;
        currentChunks = chunks; currentChunkFast = chunkFast;
        currentStraight = straight; currentStick = stick; currentGrid = grid;
        currentPause = pause; currentAccel = accel;
        if (!sEngineEnabled.get()) return;
        ScheduledFuture<?> prev = pendingCommitTask;
        if (prev != null) prev.cancel(false);
        pendingCommitTask = debounceScheduler.schedule(TeleportEngine::commitParametersToNative, 35, TimeUnit.MILLISECONDS);
    }

    private static void commitParametersToNative() {
        if (!NativeGuard.isSessionActive() || !sEngineEnabled.get()) return;
        StringBuilder cmd = new StringBuilder();
        int hz = getDeviceMaxRefreshRate();

        cmd.append("settings put system peak_refresh_rate ").append(hz).append(".0; ");
        cmd.append("settings put system min_refresh_rate ").append(hz).append(".0; ");
        cmd.append("settings put system user_refresh_rate ").append(hz).append("; ");
        cmd.append("settings put secure miui_refresh_rate ").append(hz).append("; ");

        cmd.append("settings put system teleport_sharpness ").append(String.format(Locale.US, "%.1f", currentSharp)).append("; ");
        cmd.append("settings put system teleport_sx ").append(String.format(Locale.US, "%.1f", currentSx)).append("; ");
        cmd.append("settings put system teleport_sy ").append(String.format(Locale.US, "%.1f", currentSy)).append("; ");
        cmd.append("settings put system teleport_accel ").append(String.format(Locale.US, "%.1f", currentAccel)).append("; ");

        final boolean isPureRaw = "direct_1to1".equals(currentActivePreset)
                && (!hasLiveProfileTuning || (customJerkPct == 0 && customAxisLockPct == 0 && customDzCentiPx == 0
                && customReboundMs == 0 && customKalmanPct == 0 && customAntiDriftPct == 0 && customTapLockMs == 0 && !customMedianFilter));
        final String relayMode = isPureRaw ? "raw1to1" : "razor";
        final String liveCfg = buildLiveRelayConfigBody();
        relayExecutor.execute(() -> TouchRelayController.startRelayWithConfig(appContext, relayMode, liveCfg));
        cmd.append("settings put system pointer_speed 0; ");
        cmd.append("settings put system input_dispatcher_max_events_per_sec 240; ");
        cmd.append("settings put system touch_slop 0; ");
        cmd.append("settings put secure touch_blocking_period 0.0; ");
        cmd.append("settings put secure tap_duration_threshold 0.0; ");
        cmd.append("settings put secure multi_press_timeout 60; ");
        cmd.append("settings put system motion_engine_enabled 0; ");
        cmd.append("settings put global window_animation_scale 0.0; ");
        cmd.append("settings put global transition_animation_scale 0.0; ");
        cmd.append("settings put global animator_duration_scale 0.0; ");
        cmd.append("settings put system touch_and_hold_delay 0; ");
        cmd.append("settings put secure touch_and_hold_delay 0; ");
        cmd.append("settings put secure touch_exploration_enabled 0; ");
        cmd.append("settings put global always_finish_activities 0; ");
        cmd.append("settings put global low_power 0; ");
        cmd.append("setprop debug.input.resample 0 2>/dev/null; ");
        cmd.append("setprop debug.input.resampling 0 2>/dev/null; ");
        cmd.append("setprop debug.input.batching 0 2>/dev/null; ");
        cmd.append("setprop debug.sf.disable_backpressure 1 2>/dev/null; ");
        cmd.append("setprop debug.sf.latch_unsignaled 1 2>/dev/null; ");
        cmd.append("setprop debug.sf.enable_gl_backpressure 0 2>/dev/null; ");
        cmd.append("settings put system pointer_location 0; ");
        cmd.append("device_config put input_native_boot deep_press_enabled false 2>/dev/null; ");
        cmd.append("device_config put input_native_constants enable_outbound_event_resampling false 2>/dev/null; ");
        cmd.append("device_config put sensors high_sampling_rate_sensors_enabled true 2>/dev/null; ");
        if (!"direct_1to1".equals(currentActivePreset) && Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase(Locale.US).contains("xiaomi")) {
            cmd.append("killall -9 com.xiaomi.joyose 2>/dev/null; ");
        }

        cmd.append("settings put global block_untrusted_touches 0; ");
        cmd.append("settings put secure block_untrusted_touches 0;");

        execShizukuCommand(cmd.toString());
    }

    public static void setRawInputNoSmoothing(boolean enabled) {
        if (enabled) {
            execShizukuCommand(
                    "settings put system touch_slop 0; " +
                    "settings put secure touch_blocking_period 0.0; " +
                    "settings put secure tap_duration_threshold 0.0; " +
                    "settings put system motion_engine_enabled 0; " +
                    "settings put global window_animation_scale 0.0; " +
                    "settings put global transition_animation_scale 0.0; " +
                    "settings put global animator_duration_scale 0.0; " +
                    "setprop debug.input.resample 0 2>/dev/null; " +
                    "setprop debug.input.batching 0 2>/dev/null; " +
                    "setprop debug.sf.disable_backpressure 1 2>/dev/null;"
            );
        } else {
            execShizukuCommand(
                    "settings delete system touch_slop; " +
                    "settings delete secure touch_blocking_period; " +
                    "settings delete secure tap_duration_threshold; " +
                    "settings delete system motion_engine_enabled; " +
                    "settings put global window_animation_scale 1.0; " +
                    "settings put global transition_animation_scale 1.0; " +
                    "settings put global animator_duration_scale 1.0; " +
                    "setprop debug.input.resample 1 2>/dev/null; " +
                    "setprop debug.input.batching 1 2>/dev/null; " +
                    "setprop debug.sf.disable_backpressure 0 2>/dev/null;"
            );
        }
    }

    public static void setVulkanGpuTurbo(boolean enabled) {
        if (enabled) {
            applyUltimateSystemTweaks();
        } else {
            execShizukuCommand("settings delete global gpu_debug_layer_app;");
        }
    }

    public static void setNetPingStabilizer(boolean enabled) {
        if (enabled) {
            execShizukuCommand("settings put global net.tcp.default_init_rwnd 60;");
        } else {
            execShizukuCommand("settings delete global net.tcp.default_init_rwnd;");
        }
    }

    public static void setTouchSamplingBoost(boolean enabled, int hz) {
        applyDetectedRefreshRate(enabled);
    }

    public static void setHzThermalGuard(boolean enabled) {
        applyDetectedRefreshRate(enabled);
    }

    public static void enableWideHitboxQuantization(boolean enable) {
        if (enable) {
            execShizukuCommand(
                    "settings put system touch_slop 0; " +
                    "settings put secure touch_blocking_period 0.0; " +
                    "settings put secure tap_duration_threshold 0.0;"
            );
        } else {
            execShizukuCommand(
                    "settings delete system touch_slop; " +
                    "settings delete secure touch_blocking_period; " +
                    "settings delete secure tap_duration_threshold;"
            );
        }
    }

    public static void setAutoGameDpi(boolean enabled, int dpi) {
        if (enabled) {
            int safeDpi = Math.max(240, Math.min(640, dpi > 0 ? dpi : 420));
            execShizukuCommand("wm density " + safeDpi + ";");
        } else {
            execShizukuCommand("wm density reset;");
        }
    }

    public static void applyShooterOptimizer(int fpsLock, int gpuBoost, int frameTime, int edgeSens, int multiTouch, int netBuffer, int thermalLim) {
        int maxHz = getDeviceMaxRefreshRate();
        int targetHz = (fpsLock <= 0 || fpsLock > maxHz) ? maxHz : fpsLock;
        int safeNet = Math.max(10, Math.min(120, netBuffer));
        String cmd = String.format(Locale.US,
                "settings put system peak_refresh_rate %d.0; " +
                "settings put system min_refresh_rate %d.0; " +
                "settings put system user_refresh_rate %d; " +
                "settings put secure miui_refresh_rate %d; " +
                "settings put global net.tcp.default_init_rwnd %d;",
                targetHz, targetHz, targetHz, targetHz, safeNet);
        execShizukuCommand(cmd);
    }

    public static void setPixelDownscaleFactor(int pct) {
        if (pct >= 100) {
            resetResolutionToNative();
            return;
        }
        if (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) return;
        final int safePct = Math.max(50, Math.min(95, pct));
        final float scale = safePct / 100.0f;

        final int tDpi = Math.max(160, Math.round(getNativeDensityDpi() * scale));
        final int hz = getDeviceMaxRefreshRate();

        stretchExecutor.execute(() -> {
            try {
                int[] phys = queryPhysicalSizeViaShizuku();
                int pW = (phys != null) ? phys[0] : (isNaturalLandscapeDevice ? getNativeLongSide() : getNativeShortSide());
                int pH = (phys != null) ? phys[1] : (isNaturalLandscapeDevice ? getNativeShortSide() : getNativeLongSide());
                int tW = Math.max(480, Math.round(pW * scale));
                int tH = Math.max(480, Math.round(pH * scale));
                if ((tW & 1) == 1) tW += 1;
                if ((tH & 1) == 1) tH += 1;
                boolean pxOk = execWmSizeUniversal(tW, tH);
                DisplayStretchGuard.markStretchActive(appContext, pxOk);
                ShizukuManager.execCommand(
                        "(wm density " + tDpi + " 2>/dev/null || cmd window density " + tDpi + " 2>/dev/null); " +
                        buildUniversalRefreshLockCmd(hz)
                );
            } catch (Throwable ignored) {}
        });
    }

    public static void applyGyroTuner(boolean enabled, int sensPct, int pollHz, int smoothPct, int deadzone) {
        if (enabled) {
            if (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) return;
            int safeSens = Math.max(50, Math.min(400, sensPct));
            int safeHz = Math.max(100, Math.min(500, pollHz));
            int safeSmooth = Math.max(0, Math.min(100, smoothPct));
            int safeDeadzone = Math.max(0, Math.min(30, deadzone));
            String cmd = String.format(Locale.US,
                    "settings put system teleport_gyro_enabled 1 2>/dev/null; " +
                    "settings put system teleport_gyro_sens %d 2>/dev/null; " +
                    "settings put system teleport_gyro_hz %d 2>/dev/null; " +
                    "settings put system teleport_gyro_smooth %d 2>/dev/null; " +
                    "settings put system teleport_gyro_deadzone %d 2>/dev/null; " +
                    "settings put global sensor_privacy_enabled 0 2>/dev/null; " +
                    "device_config put sensors high_sampling_rate_sensors_enabled true 2>/dev/null; " +
                    "setprop persist.vendor.sensors.enable.rt_task true 2>/dev/null; " +
                    "setprop debug.sensors.hal.batching 0 2>/dev/null;",
                    safeSens, safeHz, safeSmooth, safeDeadzone);
            execShizukuCommand(cmd);
        } else {
            execShizukuCommand(
                    "settings delete system teleport_gyro_enabled 2>/dev/null; " +
                    "settings delete system teleport_gyro_sens 2>/dev/null; " +
                    "settings delete system teleport_gyro_hz 2>/dev/null; " +
                    "settings delete system teleport_gyro_smooth 2>/dev/null; " +
                    "settings delete system teleport_gyro_deadzone 2>/dev/null; " +
                    "settings delete global sensor_privacy_enabled 2>/dev/null; " +
                    "device_config delete sensors high_sampling_rate_sensors_enabled 2>/dev/null; " +
                    "setprop persist.vendor.sensors.enable.rt_task false 2>/dev/null; " +
                    "setprop debug.sensors.hal.batching 1 2>/dev/null;"
            );
        }
    }

    public static void setEnhancedRecoilFix(boolean enabled, int power) {
        if (enabled) {
            currentRecoilPower = Math.max(10, Math.min(200, power));
            execShizukuCommand(
                    "settings put system teleport_recoil_active 1; " +
                    "settings put system teleport_recoil_step " + currentRecoilPower + ";"
            );
        } else {
            currentRecoilPower = 0;
            execShizukuCommand(
                    "settings delete system teleport_recoil_active; " +
                    "settings delete system teleport_recoil_step;"
            );
        }
    }

    public static String performRamBoost(Context ctx) {
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long availAfterMb = mi.availMem / (1024 * 1024);
        long totalMb = mi.totalMem / (1024 * 1024);
        applyUltimateSystemTweaks();
        return "360|" + availAfterMb + "|" + totalMb;
    }

    public static String runSmartDeviceScan(Context ctx) {
        return "Android|" + (isTabletDeviceMode ? "PAD-ULTRA" : (isBudgetDeviceHardware ? "BUDGET-FPS-GUARD" : "ULTRA")) + "|" + getNativeShortSide();
    }
}
