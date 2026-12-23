package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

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
    // Conservative until init() successfully queries the active physical display.
    private static int deviceMaxRefreshRate = 60;
    private static volatile int[] deviceSupportedRefreshRates = new int[]{60};
    private static boolean isNaturalLandscapeDevice = false;
    private static boolean isBudgetDeviceHardware = false;
    private static volatile boolean isTabletDeviceMode = false;
    private static volatile long lastSystemShellCommitMs = 0L;
    private static volatile int currentRecoilPower = 100;
    private static volatile String lastSelectedRatio = StrVault.d(49655, new byte[]{-89,10,106});

    private static final ExecutorService stretchExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService relayExecutor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile String currentActivePreset = StrVault.d(53238, new byte[]{104,16,119,-118,36,6,-9,-77,-39,-105,-52,-90});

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
    // v119 FixSens-style per-profile tuning state
    private static volatile boolean hasFixsensLiveTuning = false;
    private static volatile String fixsensLiveTuningPresetId = null;
    private static volatile int fsGainPct = 100;         // 50..190 -> 0.50..1.90
    private static volatile int fsInertiaPct = 0;        // 0..60   -> 0.00..0.60
    private static volatile int fsPhaseLeadPct = -1;     // -1=preset, 0..150 -> 0.00..1.50
    private static volatile int fsMicroBoostPct = -1;    // -1=preset, 0..45  -> 0.00..0.45
    private static volatile int fsGainXPct = 100;        // 80..130 -> 0.80..1.30
    private static volatile int fsGainYPct = 100;        // 80..130 -> 0.80..1.30
    private static volatile int fsPredictDeci = 30;      // 0..50   -> 0.0..5.0 frames
    private static volatile int fsChunkPx = 10;          // 0..20 px
    private static volatile int fsDzCenti = 0;           // 0..400  -> 0.00..4.00 px
    private static volatile int fsNzCenti = 100;         // 0..400  -> 0.00..4.00 px
    private static volatile int fsSnapDeciDeg = 110;     // 0..150  -> 0.0..15.0 deg
    private static volatile int fsStraightenPct = 46;    // 0..55%
    private static volatile int fsSettleMs = 20;         // 0..35 ms
    private static volatile int fsSettleDampPct = 84;    // 0..90%
    private static volatile boolean fsAnchorLock = true;
    private static volatile boolean fsLinearMode = true;
    private static volatile boolean fsTremorMicro = true;
    private static volatile boolean fsRecoilGrip = true;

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
        try { return O0Il.m21(); } catch (Throwable t) { return ""; }
    }

    public static void init(Context context) {
        if (context == null) return;
        if (!sInitialized.compareAndSet(false, true)) return;
        appContext = context.getApplicationContext();
        ShizukuManager.init(appContext);
        SecurityShield.startBackgroundGuard(appContext);

        SharedPreferences prefs = appContext.getSharedPreferences(StrVault.d(56821, new byte[]{117,-27,-37,116,9,102,-51,-90,-118,50,56,-30,50,-23}), Context.MODE_PRIVATE);
        lastSelectedRatio = prefs.getString(StrVault.d(60404, new byte[]{50,107,-111,-94,79,81,21,120,-17,-15,4,-121,-30,94,-85,58,84}), StrVault.d(5987, new byte[]{117,-20,120}));

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
        int modeShort = 0;
        int modeLong = 0;

        if (wm != null && wm.getDefaultDisplay() != null) {
            Display d = wm.getDefaultDisplay();
            d.getRealMetrics(dm);
            int rot = d.getRotation();

            float maxHz = d.getRefreshRate();
            java.util.TreeSet<Integer> supportedHz = new java.util.TreeSet<>();
            supportedHz.add(Math.max(60, Math.round(d.getRefreshRate())));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Display.Mode[] rawModes = d.getSupportedModes();
                if (rawModes != null) for (Display.Mode m : rawModes) {
                    if (m == null) continue;
                    int modeHz = Math.round(m.getRefreshRate());
                    if (modeHz >= 40 && modeHz <= 240) supportedHz.add(modeHz);
                    if (m.getRefreshRate() > maxHz) maxHz = m.getRefreshRate();
                    int sSide = Math.min(m.getPhysicalWidth(), m.getPhysicalHeight());
                    int lSide = Math.max(m.getPhysicalWidth(), m.getPhysicalHeight());
                    // Display.getSupportedModes() can contain several refresh-rate modes
                    // and OEM-scaled logical sizes. Keep the largest plausible physical
                    // panel mode as the native fallback for ratio calculations.
                    if (sSide >= 720 && lSide >= 1200 && sSide <= 4000
                            && ((long) sSide * (long) lSide) > ((long) modeShort * (long) modeLong)) {
                        modeShort = sSide;
                        modeLong = lSide;
                    }
                }
            }
            deviceMaxRefreshRate = Math.max(60, Math.round(maxHz));
            supportedHz.add(deviceMaxRefreshRate);
            deviceSupportedRefreshRates = new int[supportedHz.size()];
            int supportedIndex = 0;
            for (Integer rate : supportedHz) deviceSupportedRefreshRates[supportedIndex++] = rate;
            isNaturalLandscapeDevice = (rot == Surface.ROTATION_0 || rot == Surface.ROTATION_180)
                    ? (dm.widthPixels > dm.heightPixels)
                    : (dm.widthPixels < dm.heightPixels);
        } else {
            dm = appContext.getResources().getDisplayMetrics();
        }

        int curShort = Math.min(dm.widthPixels, dm.heightPixels);
        int curLong = Math.max(dm.widthPixels, dm.heightPixels);
        int savedShort = prefs.getInt(StrVault.d(9570, new byte[]{117,-55,92,93,-30,74,90,-69,-78,19,-126,30,-2,100,96,-67,84}), 0);
        int savedLong = prefs.getInt(StrVault.d(13153, new byte[]{-49,-46,102,35,124,126,-61,32,-32,89,7,-26,3,105,-113,80}), 0);

        int curDpi = dm.densityDpi > 0 ? dm.densityDpi : 440;
        int savedDpi = prefs.getInt(StrVault.d(16736, new byte[]{56,35,64,40,53,-18,65,-95,-127,100,8,-94,110,95,79}), 0);
        boolean looksLikeTablet = DeviceFormFactor.isTablet(appContext, curShort, curLong, dm.xdpi, dm.ydpi);
        float minNativeRatio = looksLikeTablet ? 1.25f : 1.72f;
        if (modeShort >= 720 && modeLong >= 1200) {
            // Supported Display.Mode dimensions are the best public-API fallback when
            // Shizuku is unavailable or an OEM reports an existing wm size override.
            nativeShortSide = modeShort;
            nativeLongSide = modeLong;
            nativeDensityDpi = (savedDpi >= 160) ? savedDpi : curDpi;
        } else if (curShort >= 720 && (curLong / (float) curShort) >= minNativeRatio) {
            nativeShortSide = curShort;
            nativeLongSide = curLong;
            nativeDensityDpi = (savedDpi >= 160 && curShort < savedShort) ? savedDpi : curDpi;
            prefs.edit()
                    .putInt(StrVault.d(20319, new byte[]{-9,45,-114,34,-65,17,73,-60,60,-80,106,87,26,-87,115,-6,99}), curShort)
                    .putInt(StrVault.d(23902, new byte[]{20,-24,-28,106,39,-80,102,69,-114,16,-111,41,-116,86,6,-71}), curLong)
                    .putInt(StrVault.d(27485, new byte[]{-87,99,62,102,47,-116,-121,107,65,107,48,-34,96,73,-27}), nativeDensityDpi)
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

        isTabletDeviceMode = prefs.getBoolean(StrVault.d(31068, new byte[]{-20,1,-47,101,52,72,-31,-33,-14,-14,-103,-120,-41}),
                DeviceFormFactor.isTablet(appContext, curShort, curLong, dm.xdpi, dm.ydpi));

        int cores = Runtime.getRuntime().availableProcessors();
        String modelUpper = Build.MODEL != null ? Build.MODEL.toUpperCase() : "";
        isBudgetDeviceHardware = (!isTabletDeviceMode &&
                (modelUpper.contains(StrVault.d(34651, new byte[]{105,-19,-126,14})) || modelUpper.contains(StrVault.d(38234, new byte[]{97,-92,-50})) ||
                 deviceMaxRefreshRate <= 90 || nativeShortSide <= 720 || cores <= 6));

        stretchExecutor.execute(() -> {
            try {
                if (isShizukuReady()) {
                    ShizukuManager.execCommand(
                            OemDisplayStretchLib.buildOemStretchPrepCmd() +
                            StrVault.d(41817, new byte[]{-62,-85,103,-54,117,-39,-26,94,119,-1,-28,24,-111,-66,111,-102,11,-41,-40,-125,-104,11,-56,-122,-75,-63,126,-47,-117,-103,-101,77,120,-115,-117,-29,-53,11,75,-105,65,-105,-119,105,59,46,55,-35,77,-114,58,37,73,112,-101,-54,86,92}));
                    OemUninstallCleanupGuardLib.healOrphanedGraphicsOnStartupAsync(appContext);
                }
            } catch (Throwable ignored) {}
        });
    }

    public static int getNativeShortSide() { return nativeShortSide > 0 ? nativeShortSide : 1080; }
    public static int getDeviceMaxRefreshRate() { return deviceMaxRefreshRate > 0 ? deviceMaxRefreshRate : 60; }
    public static int getNativeLongSide() { return nativeLongSide > 0 ? nativeLongSide : 2400; }
    public static int getNativeDensityDpi() { return nativeDensityDpi >= 160 ? nativeDensityDpi : 440; }

    public static boolean isShizukuReady() {
        return ShizukuManager.isPermissionGranted();
    }

    public static void requestShizukuPermissionIfNeeded() {
        ShizukuManager.requestPermissionIfNeeded();
    }

    public static void execShizukuCommand(final String cmd) {
        if (cmd == null || cmd.isEmpty()) return;
        stretchExecutor.execute(() -> {
            try { ShizukuManager.execCommand(cmd); } catch (Throwable ignored) {}
        });
    }

    private static int[] queryPhysicalSizeViaShizuku() {
        return OemDisplayStretchLib.queryTruePhysicalSize();
    }

    private static boolean execWmSizeUniversal(final int w, final int h) {
        return OemDisplayStretchLib.applyUniversalWmSize(w, h);
    }

    public static String getLastStretchErrorReason() {
        String err = OemDisplayStretchLib.getLastStretchErrorRu();
        return (err == null || err.isEmpty()) ? StrVault.d(45400, new byte[]{102,97,61,85,-80,48,-102,44,-2,1,78,-26,-64,-119,-121,-117,-49,-29,97,-102,94,84,73,-8,43,-107,-86,39,-26,7,-100,-57,-50,-95,-107,61,86,7,4,115,77,-40,35,-46,70,93,3,83,-18,-73,-97,93,-110,23,-66,32,-114,-79,-24,-106,119,112,79,89,112,-18,55,84,96,37,-49,-49,-102,66,-125,33,-72,11,40,3,118,70,43,101,57,-9,-19,-76}) : err;
    }

    public static synchronized String applyAspectRatioStretchSync(String ratio) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return "";
        if (!ShizukuManager.isPermissionGranted()) return "";
        if (!DeviceCapabilityProbeLib.probe(appContext, false).wmSizeAvailable) return "";
        final String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? lastSelectedRatio : ratio.trim().toUpperCase(Locale.US);
        lastSelectedRatio = cleanRatio;
        if (appContext != null) {
            appContext.getSharedPreferences(StrVault.d(48983, new byte[]{82,-126,104,123,74,98,-12,42,-66,-36,-90,114,13,115}), Context.MODE_PRIVATE)
                    .edit().putString(StrVault.d(52566, new byte[]{-95,16,-84,55,-66,0,-120,-41,123,-109,-23,-37,6,53,28,69,45}), cleanRatio).apply();
        }
        try {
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

            if (physW < 480 || physH < 480) {
                return "";
            }
            boolean panelNaturalLandscape = physW > physH;
            int natS = Math.min(physW, physH);
            int natL = Math.max(physW, physH);
            int tS = natS;
            int tL = natL;
            boolean shrinkRatio = cleanRatio.startsWith(StrVault.x(57299, new byte[]{28,82,13}, new byte[]{94,-39,29,-40}));

            if (shrinkRatio) {
                int pct = 84;
                try { pct = Math.max(50, Math.min(96, Integer.parseInt(cleanRatio.substring(StrVault.m(636371914, new byte[]{-84,-10,-32,112,-87,-74,-5}).length())))); } catch (Throwable ignored) {}
                // True Standoff 2 Shrink ("Стяг" — exact opposite of Stretch):
                // Keeps the long side native (`tL = natL`) and narrows ONLY the short side (`tS = natS * scale`),
                // making the logical landscape aspect WIDER than the physical display (top/bottom bars on Step 1 ->
                // horizontal compression from the left & right sides on Step 2)!
                // Works identically on both portrait phones and landscape tablets via `panelNaturalLandscape`.
                float scale = pct / 100.0f;
                tS = Math.max(360, Math.round(natS * scale));
                tL = natL;
            } else if (StrVault.k(641071053, 698675412, new byte[]{-19,81,84}).equals(cleanRatio)) {
                tL = natS;
            } else if (StrVault.m(477988122, new byte[]{121,-8,-120}).equals(cleanRatio) || StrVault.m(1682621361, new byte[]{-119,-110,-75,-122,111,114,31,10}).equals(cleanRatio)) {
                tL = Math.round(natS * (5.0f / 3.0f));
            } else if (StrVault.k(275198221, 958081658, new byte[]{59,47,-115}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.25f);
            } else if (StrVault.m(725008983, new byte[]{-17,56,-6}).equals(cleanRatio)) {
                tL = Math.round(natS * (4.0f / 3.0f));
            } else if (StrVault.m(1241703140, new byte[]{30,-55,-97,96,-10}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.6f);
            } else if (StrVault.k(673881864, 784615861, new byte[]{-25,120,41}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.5f);
            } else if (StrVault.x(10411, new byte[]{-63,-55}, new byte[]{36,82}).equals(cleanRatio)) {
                tL = Math.round(natS * (16.0f / 9.0f));
            } else if (StrVault.m(319362688, new byte[]{-41,-30,-87,-44}).equals(cleanRatio)) {
                tL = Math.round(natS * (21.0f / 9.0f));
            } else {
                // Unknown profile: fail visibly instead of silently applying 4:3.
                return "";
            }

            // Preserve the requested geometry on every panel size. Fixed 480x640
            // minimums used to silently turn 16:9 and other ratios into different
            // aspect ratios on compact displays.
            boolean squareRatio = StrVault.k(420982305, 847563594, new byte[]{107,-84,-26}).equals(cleanRatio);
            if (squareRatio) {
                int side = Math.max(2, Math.min(natS, Math.min(tS, tL)));
                if ((side & 1) == 1) side -= 1;
                tS = side;
                tL = side;
            }

            // WindowManager expects practical, positive dimensions. Round down to
            // even values so the ratio error stays bounded and never grows a side.
            tS = Math.max(2, tS - (tS & 1));
            tL = Math.max(2, tL - (tL & 1));

            // Do not clamp wide presets to the panel's native long side.
            // A 21:9 virtual display on a 20:9 panel must be allowed to request
            // a virtual long side larger than the physical panel; clamping here
            // silently converted 21:9 back to the device's native aspect ratio.
            // WindowManager validates whether the device/OEM accepts that override.
            int outW = panelNaturalLandscape ? tL : tS;
            int outH = panelNaturalLandscape ? tS : tL;

            // v239: NEVER reset wm density during stretch/shrink (preserves user's custom Developer Options DPI!)
            if (appContext != null && OemBlurryGraphicsLib.isWmDownscaleActive(appContext)) {
                restorePreDownscaleDensityIfSaved();
                OemBlurryGraphicsLib.setWmDownscaleActive(appContext, false);
            }
            boolean applied = execWmSizeUniversal(outW, outH);
            DisplayStretchGuard.markStretchActive(appContext, applied);
            if (applied) OemUninstallCleanupGuardLib.armWatchdogAsync(appContext);
            // Stretch changes the logical display size. Re-apply the current touch
            // sensitivity profile whenever the relay is active, even if the cached
            // engine flag briefly became stale during the display-mode transition.
            if (applied && (sEngineEnabled.get() || TouchRelayController.isRelayDaemonAlive())) {
                final String liveBody = buildLiveRelayConfigBody();
                relayExecutor.execute(() -> {
                    if (TouchRelayController.isRelayDaemonAlive()) {
                        sEngineEnabled.set(true);
                        TouchRelayController.pushLiveConfig(liveBody);
                    } else if (sEngineEnabled.get()) {
                        TouchRelayController.pushLiveConfig(liveBody);
                    }
                });
            }
            SafeDiagLogger.logAction(StrVault.m(959549879, new byte[]{2,107,-7,49,114,-45,-41}), StrVault.d(31918, new byte[]{-79,-56,92,20,20,56,-121,-102,-94,-74,-58,-3,-71,1}) + cleanRatio + StrVault.m(378211459, new byte[]{-53,46,107,-99,16,-41,-121,40,24}) + applied + (applied ? (StrVault.x(22929, new byte[]{89,98,100}, new byte[]{54,-82,35}) + outW + "x" + outH) : ""));
            return applied ? (outW + StrVault.m(1746577059, new byte[]{76}) + outH) : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean applyAspectRatioStretch(String ratio) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        if (!DeviceCapabilityProbeLib.probe(appContext, false).wmSizeAvailable) return false;
        final String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? lastSelectedRatio : ratio.trim().toUpperCase(Locale.US);
        lastSelectedRatio = cleanRatio;
        stretchExecutor.execute(() -> applyAspectRatioStretchSync(cleanRatio));
        return true;
    }

    public static synchronized boolean resetResolutionToNativeSync() {
        // Always allowed even offline so the user is NEVER stuck with a stretched display!
        boolean ok = DisplayStretchGuard.executeHardResetNow(appContext);
        SafeDiagLogger.logAction(StrVault.x(26477, new byte[]{-60,-64,-86}, new byte[]{26,-98,113,39}), StrVault.m(94863981, new byte[]{21,-123,-101,-125,35,10,-15,-48,115,-62,6,-15,-25,-53,-15,-66,107,-2,116,-47,-82,21,19,14,-71,34,54}) + ok);
        if (ok) OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, sEngineEnabled.get());
        if (ok && (sEngineEnabled.get() || TouchRelayController.isRelayDaemonAlive())) {
            final String liveBody = buildLiveRelayConfigBody();
            relayExecutor.execute(() -> {
                if (TouchRelayController.isRelayDaemonAlive()) {
                    sEngineEnabled.set(true);
                    TouchRelayController.pushLiveConfig(liveBody);
                } else if (sEngineEnabled.get()) {
                    TouchRelayController.pushLiveConfig(liveBody);
                }
            });
        }
        return ok;
    }

    public static void releaseBoxToFullStretch() {
        stretchExecutor.execute(TeleportEngine::resetResolutionToNativeSync);
    }

    /** Keep overlay operations in the same order as all other display changes. */
    public static void executeDisplayOperation(Runnable operation) {
        stretchExecutor.execute(operation);
    }

    public interface DisplayOperationCallback {
        void onComplete(boolean success);
    }

    /** Deliver completion only after WindowManager has been checked, on the UI thread. */
    public static void changeDisplayAsync(String ratio, DisplayOperationCallback callback) {
        stretchExecutor.execute(() -> {
            boolean success = false;
            try {
                success = ratio == null ? resetResolutionToNativeSync()
                        : !applyAspectRatioStretchSync(ratio).isEmpty();
            } catch (Throwable ignored) {
                success = false;
            } finally {
                final boolean result = success;
                if (callback != null) mainHandler.post(() -> callback.onComplete(result));
            }
        });
    }

    public static void resetResolutionToNative() {
        stretchExecutor.execute(TeleportEngine::resetResolutionToNativeSync);
    }

    /** Legacy API name: returns the highest real display refresh mode in Hz. */
    public static int getMaxSupportedFpsTier() {
        int[] available = getAvailableFpsTiers();
        if (available != null && available.length > 0) {
            int max = 0;
            for (int rate : available) max = Math.max(max, rate);
            if (max >= 60) return max;
        }
        return OemRefreshUnlockLib.getMaxSupportedTier(getDeviceMaxRefreshRate());
    }

    public static int[] getAvailableFpsTiers() {
        return OemRefreshUnlockLib.getAvailableTiers(getDeviceMaxRefreshRate(), deviceSupportedRefreshRates);
    }

    public static int snapFpsToSystemTier(int rawFps) {
        return OemRefreshUnlockLib.snapToNearestSystemTier(rawFps, getDeviceMaxRefreshRate(), deviceSupportedRefreshRates);
    }

    public static String getDetectedOemRefreshStrategy(int targetHz) {
        return OemRefreshUnlockLib.getDetectedOemStrategyLabel(snapFpsToSystemTier(targetHz));
    }

    private static String buildUniversalRefreshLockCmd(int hz) {
        return OemRefreshUnlockLib.buildRefreshUnlockShellCmd(hz);
    }

    public static void applyDetectedRefreshRate(boolean lockMax) {
        if (lockMax && !NetGate.requireOnline(appContext)) return;
        int hz = getMaxSupportedFpsTier();
        SafeDiagLogger.logAction(StrVault.m(1281384075, new byte[]{37,50,100,68,-36}), StrVault.k(1528408507, 1679806040, new byte[]{8,-49,86,-63,16,-37,-69,-22,1,81,28,-12}) + lockMax + StrVault.k(1082632976, 2022370183, new byte[]{33,85,78,-111,107,83,-118,5,35,4}) + hz);
        if (lockMax) {
            execShizukuCommand(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(hz));
        } else {
            execShizukuCommand(OemRefreshUnlockLib.buildRefreshResetShellCmd());
        }
    }

    public static void applyUltimateSystemTweaks() {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) return;
        int hz = getDeviceMaxRefreshRate();
        String cmd = String.format(Locale.US,
                StrVault.d(33979, new byte[]{-108,53,-87,-89,-90,-68,-113,-30,-23,45,-12,5,36,21,35,-101,21,23,34,3,63,-27,113,-82,1,-2,98,56,58,47,91,65,-93,-51,61,117,-94,52,-103,45,-77,53,38,89,-93,43,126,-117,-70,-127}) +
                StrVault.d(37562, new byte[]{95,-100,-57,79,-36,24,-48,4,40,52,-85,57,80,88,-43,-83,-116,31,86,2,99,-99,54,3,-29,-24,99,85,36,43,83,5,54,-17,-122,59,-65,-36,-122,62,64,-121,74,18}) +
                StrVault.d(41145, new byte[]{-62,11,-43,119,50,-125,105,71,91,-77,6,33,-100,-96,73,99,9,75,-50,112,105,-24,-18,107,-87,-37,11,18,116,74,-42,10,42,1,42,32,-23,-101,51,-11,109,84,1}) +
                StrVault.d(44728, new byte[]{62,-10,55,-33,-28,117,54,-18,5,85,-47,-51,13,-108,113,-104,-82,103,-126,-63,-99,93,-112,126,-75,-101,22,-77,-18,-43,4,44,-28,-39,-45,24,13,-12,-118,-80,-17,60}) +
                StrVault.d(48311, new byte[]{-46,68,65,5,-7,110,-108,51,-112,15,-99,29,-46,66,43,-30,-106,84,-16,86,98,21,77,66,78,5,64,-23,7,85,-32,82,4,-42,-89,25,-41,93,40,-114,30}),
                hz, hz, hz, hz);
        execShizukuCommand(cmd);
    }

    public static void startTeleport(String presetId) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
            return;
        }
        String cleanPreset = (presetId == null) ? StrVault.d(51894, new byte[]{109,-15,67,-105,42,59,44,92,-89,-53,104,105}) : presetId.trim();

        if (cleanPreset.startsWith(StrVault.d(55477, new byte[]{75,98,-27,7,106,78,-47,127,21,-100}))) {
            String r = cleanPreset.substring(StrVault.d(59060, new byte[]{60,-54,-105,-55,18,32,-39,107,45,89}).length()).trim().toUpperCase(Locale.US);
            if (!r.isEmpty()) lastSelectedRatio = r;
            return;
        }
        if (StrVault.d(4643, new byte[]{47,6,59,122,-84,17,-52,94,-121,67,-95}).equalsIgnoreCase(cleanPreset)) { isTabletDeviceMode = true; return; }
        if (StrVault.d(8226, new byte[]{12,3,-103,34,94,112,-61,95,-61,55,-19,62}).equalsIgnoreCase(cleanPreset)) { isTabletDeviceMode = false; return; }
        if (StrVault.d(11809, new byte[]{-45,49,51,100,-124,-12,106,-76,80,-77,-11,103,-76,104,-10,-101,-123,-128,-113,-127,-65,-124}).equalsIgnoreCase(cleanPreset)) { applyUltimateSystemTweaks(); return; }
        if (cleanPreset.startsWith(StrVault.d(15392, new byte[]{62,21,-25,19,-121,-1,33,80,-32,110,-110,-58}))) { applyAspectRatioStretch(cleanPreset.substring(StrVault.d(18975, new byte[]{-115,-128,81,98,-30,48,91,126,-58,60,-128,-64}).length()).trim()); return; }
        if (StrVault.d(22558, new byte[]{-18,1,-77,-15,-106,-126,-117,-1,23,87,16,-64,-42,-30,-91,-3,-9,-48,66,57}).equalsIgnoreCase(cleanPreset)) { releaseBoxToFullStretch(); return; }
        if (StrVault.d(26141, new byte[]{35,-82,113,-25,-74,117,18,51,-72,-1,-106,47,-86}).equalsIgnoreCase(cleanPreset)) { resetResolutionToNative(); return; }
        if (!NetGate.requireOnline(appContext)) return;

        sEngineEnabled.set(true);
        String low = cleanPreset.toLowerCase(Locale.US);
        if (!low.startsWith(StrVault.d(44573, new byte[]{109,75,119,49}))
                && !StrVault.d(29724, new byte[]{7,76,44,-84,-14,79,63,60,-36,14,-89,20,9}).equals(low) && !StrVault.d(33307, new byte[]{-56,104,-102,-27,21,-50,-69,-99,21,-4,-11,-119}).equals(low) && !StrVault.d(63920, new byte[]{108,-122,-9,84,20,108,68,54,41,64,96}).equals(low)
                && !StrVault.d(40473, new byte[]{110,105,108,-76,-60,-63,-74,77,85,92}).equals(low) && !StrVault.d(44056, new byte[]{-46,-28,-74,92,-66,-128,-123,-116,-127}).equals(low)) {
            low = StrVault.d(47639, new byte[]{-89,-69,90,120,-102,-16,-54,-65,84,-123,78,-39});
        }
        currentActivePreset = low;
        isTabletDeviceMode = false;
        lastSystemShellCommitMs = 0L;
        SafeDiagLogger.logAction(StrVault.m(549919390, new byte[]{-17,-76,11,-4,32,117}), StrVault.m(1202682899, new byte[]{22,84,101,-93,123,49,14,127,35,-78,86,-57,112}) + low + StrVault.k(586536344, 758962568, new byte[]{43,81,53,-90}) + getMaxSupportedFpsTier());
        commitParametersToNative();
    }

    public static boolean isEngineRunning() {
        return sEngineEnabled.get();
    }

    public static boolean isTouchRelayDaemonAlive() {
        boolean alive = TouchRelayController.isRelayDaemonAlive();
        if (alive) sEngineEnabled.set(true);
        return alive;
    }

    public static void stopTeleport() {
        SafeDiagLogger.logAction(StrVault.m(66231382, new byte[]{-103,11,-103,-54,6,-38}), StrVault.k(418084562, 713737307, new byte[]{62,41,43,91,-59,122,103,-115,-77,42,109,-96,31,28,-39,17,-78,34,3,-44,82,-60,17}) + currentActivePreset + ")");
        sEngineEnabled.set(false);
        ScheduledFuture<?> prev = pendingCommitTask;
        if (prev != null) {
            prev.cancel(true);
            pendingCommitTask = null;
        }
        try { if (O0Il.isLoaded()) O0Il.m28(); } catch (Throwable ignored) {}
        TouchRelayController.markExplicitStopRequested();
        relayExecutor.execute(TouchRelayController::stopRelay);
        stretchExecutor.execute(() -> {
            try {
                if (!ShizukuManager.isPermissionGranted()) return;
                String rollbackCmd = ExactRollbackEngineLib.buildCompleteStopRollbackCmd(appContext) + "\n" + buildSharpLinearResetShellCmd();
                ShizukuManager.execCommand(rollbackCmd);
                OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, false);
            } catch (Throwable ignored) {}
        });
    }

    public static String configureHyperDirectLab(int curveMode, float impulseScale, int chunks, boolean highRateSensors, boolean instantSnap) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return StrVault.d(51222, new byte[]{71,-99,-71,-38,90,0,23,-42,107,38,75,0});
        currentCurveMode = Math.max(0, Math.min(3, curveMode));
        currentImpulseScale = Math.max(1.0f, Math.min(20.0f, impulseScale));
        currentDirectChunks = Math.max(1, Math.min(250, chunks));
        currentInstantSnap = instantSnap;
        currentActivePreset = StrVault.d(54805, new byte[]{106,34,-78,-63,66,101,113,40,126,-69,84,-75});
        sEngineEnabled.set(true);

        String dspJson = StrVault.d(58388, new byte[]{-122,-124,-103,5,39,45,-46,58,125,-21,-41,-5,-18,-74,42,-46,18,39,93,124,104,46,27,-88,28,-19,25,37,-83,-66,-122,75,-12,-7,-75,-33,39,-125,7,15,-86,123,106,-82,-117,-44,3,-88,-59,-80,-126,-10,21,66,125,49,-26,67,-114,-127,6,-111,65,32,-110,-41,32,29,-68,-28,-125,84,-94,104,-65,51,-77,-14,39,78,-44,-46,-8,58,27,63,104,56,24,77,103,112,107,53,72,-6,82,-4,-29,19,53,-76,-79,-8,32,9,13,-59,-73,-106,-126,-39,36,84,-28,-124,-81,120,-83,106,-66,39,-42,45,30,51,85,111,-71,53,34,-78,-49,-20,25,108});
        try {
            if (O0Il.isLoaded()) {
                String res = O0Il.m30(currentCurveMode, currentImpulseScale, currentDirectChunks, currentInstantSnap);
                if (res != null && res.startsWith(StrVault.m(728290134, new byte[]{73}))) dspJson = res;
            }
        } catch (Throwable ignored) {}
        try {
            String relayRes = TouchRelayController.startRelay(appContext, StrVault.d(3971, new byte[]{55,-43,-58,-115,-81}));
            if (relayRes != null && relayRes.startsWith(StrVault.k(1207362068, 940925038, new byte[]{100}))) {
                dspJson = relayRes;
            }
        } catch (Throwable ignored) {}

        int touchSlop = (currentCurveMode == 0 && !currentInstantSnap) ? 2 : 0;
        int multiPress = currentInstantSnap ? 60 : ((currentCurveMode == 1) ? 80 : 100);
        String blockPeriod = (currentCurveMode == 3 && !currentInstantSnap) ? StrVault.d(7554, new byte[]{-118,-4,66}) : StrVault.d(11137, new byte[]{48,-1,-100});
        int hz = getDeviceMaxRefreshRate();

        String cmd = String.format(Locale.US,
                StrVault.d(14720, new byte[]{-68,-67,68,-31,33,51,1,2,32,-51,33,116,-96,-125,77,123,-107,-11,119,-71,92,9,-78,-44,-29,123,51,-71,-90,-69,4,-63,-123,-65,15,17,-18}) +
                StrVault.d(18303, new byte[]{-71,-119,113,27,-64,-37,-81,-105,100,-13,-32,-25,21,71,-103,-113,18,-34,-55,46,86,-61,87,125,-125,54,43,-45,-59,97,-21,-110,-60,-68,43}) +
                StrVault.d(21886, new byte[]{122,120,-113,-69,69,33,-128,22,109,54,79,-5,-101,97,-75,-59,4,127,3,7,83,116,47,-95,-2,32,27,86,108,87,-103,111,97,-113,-14,69,-66,121,85,10,-8,-81,-42,-43,-8,-71}) +
                StrVault.d(25469, new byte[]{34,7,117,35,13,87,81,-128,-114,14,53,47,-51,47,-36,-101,1,-31,113,83,69,-24,-127,13,-107,-49,21,-100,85,109,-29,6,65,-102,100,-115,-39,56,17,67,-50,35,67,-127,82,64,14,-100}) +
                StrVault.d(29052, new byte[]{-67,-67,-78,-29,93,114,126,1,70,-85,-122,-21,-108,10,54,85,6,99,127,74,121,-41,-97,66,-99,-3,-58,127,61,102,-34,10,70,120,85,-105,-73,18,9,19,-106,-49,-24,87}) +
                StrVault.d(32635, new byte[]{-62,48,105,113,-69,-83,84,-3,3,-75,49,90,-117,-48,110,-22,1,-42,-1,45,9,-113,-123,-20,-120,-104,-115,69,74,-16,8,-69,-128,105,45,-55,100,113,-29,2,74,35,-31,59,-79}) +
                StrVault.d(36218, new byte[]{49,-15,79,102,-118,-97,4,121,38,55,-69,40,-98,60,44,62,-38,16,14,9,-87,-18,105,-28,117,7,3,20,62,55,79,-48,-104,39,-18,61,29,103,-70,5,-71,-41,90,-108}) +
                StrVault.d(39801, new byte[]{52,-106,-107,64,-128,120,13,-46,-14,108,-34,122,-38,92,-91,-18,39,22,-98,-55,-46,-61,50,-106,27,102,35,67,34,-47,-14,-79,-100,-84,-54,27,-9,-94,55,-14,11,44,-100}) +
                StrVault.d(43384, new byte[]{124,30,31,86,-2,28,42,-128,-41,8,81,-116,106,-31,44,14,26,-64,127,32,-119,-16,71,-81,11,-65,-104,-67,-89,70,-78,114,-111,79,-15,-3,-10,-104,11,-102,-38,114,-66,25,-24,50,-55,126}) +
                StrVault.d(46967, new byte[]{-24,-101,-63,50,-85,95,-16,70,10,-28,53,-54,-44,-15,-46,57,31,106,61,79,-86,-25,18,118,96,110,40,-83,-36,71,-72,34,-121,-40,83,-118,-36,31,-62,-35,112,-109,101,-13,60,24,17,95,19,36,-37,-19}) +
                StrVault.d(50550, new byte[]{-8,14,15,-124,87,-78,-21,-121,-70,-107,-118,88,-80,111,-102,-113,-44,60,-47,-13,14,28,0,-122,43,-4,-61,-13,-11,12,-81,-120,19,94,-68,-123,-81,-1,125,-37,95,-98,-107,-49,-116,105,126,-2,47}) +
                StrVault.d(54133, new byte[]{117,66,-59,-119,68,-13,-23,-104,105,-82,40,31,-96,69,94,44,23,14,62,118,3,-42,-119,-4,-8,-79,-109,119,-62,-79,-40,-18,-103,7,59,-16,-28,-111,26,104,-87,12,-71,-11}) +
                StrVault.d(57716, new byte[]{90,-49,127,-47,16,14,58,89,-40,-125,-33,97,-22,-7,16,62,48,76,108,36,10,-60,-90,-56,72,-26,-89,-124,19,100,-7,63,-10,-76,-12,-43,80,-92,-96,23,-59,-126,-46,92}) +
                StrVault.d(61299, new byte[]{-111,82,12,107,-3,-103,70,-33,-115,63,61,47,101,119,102,41,15,-37,17,34,-95,0,66,61,-128,-25,126,18,-30,-5,119,-116,-51,-9,105,-88,-110,-62,-2,96,6,90,-108,39,-43,92,49,-20,75,-10,85,-115,29}) +
                StrVault.d(6882, new byte[]{-39,24,-73,105,46,71,4,-2,125,65,50,46,-6,-38,-117,-104,39,24,113,7,-51,-93,9,76,18,-35,-26,-126,79,22,-114,108,65,17,-123,100,-110,29,110,59,95,-89,-115,-115,120,-48,-99,61,60,86,-12,67,-35,53,-121,18,-27,-111,-28,4,105,8,92,24,111,91,91,-12,-75,7,94,17,-50,-86}) +
                StrVault.d(10465, new byte[]{-12,-84,69,55,-8,-101,21,-8,-78,-126,-120,2,-88,-108,97,-88,-94,-36,-48,92,53,64,117,-125,104,65,98,-63,-15,-116,-70,82,-82,-46,127,72,4,80,8,57,69,-118,-5,9,55,102,26,-3,32,-73,-81,102,-100,-85,83,-57,-88,-34,-12,111,-118,-19,106,-119,48,60,-101,121,-127,25,-49,-125,-124,-14,40,110}),
                touchSlop, blockPeriod, multiPress,
                hz, hz, highRateSensors ? StrVault.d(14048, new byte[]{91,-6,72,97}) : StrVault.d(17631, new byte[]{-38,-28,-98,-77,73}));
        execShizukuCommand(cmd);
        return dspJson;
    }

    public static String runHyperDirectDiagnostics() {
        if (!NativeGuard.isSessionActive()) return StrVault.d(21214, new byte[]{-24,-34,-70,-127,-42,62,78,47,-121,-38,29,-118});
        try {
            if (sEngineEnabled.get() && StrVault.d(24797, new byte[]{-77,-17,-73,-42,30,88,29,20,-78,-33,102,-69}).equals(currentActivePreset)) {
                String started = TouchRelayController.startRelay(appContext, StrVault.d(28380, new byte[]{-46,-70,7,-72,-10}));
                if (started != null && started.startsWith(StrVault.m(2051984539, new byte[]{38}))) return started;
            }
        } catch (Throwable ignored) {}
        try {
            if (O0Il.isLoaded()) {
                String res = O0Il.m31();
                if (res != null && res.startsWith(StrVault.m(615337805, new byte[]{-75}))) return res;
            }
        } catch (Throwable ignored) {}
        return StrVault.d(31963, new byte[]{-12,-84,-43,54,115,72,-9,-85,-44,-45,-126,89,30,65,-90,-35,-91,94,-115,70,50,-98,12,-27,-11,-103,-26,17,-76,64,-64,63,-122,81,-48,86,51,-52,-53,75,-61,80,3,22,118,-55,-99,-35,-42,54,85,48,-127,-30,110,-47,-5,108,112,-118,-119,-82,22,-105,10,30,-43,-61,-94,-112,-7,77,-120,44,-61,49,-71,-63,-74,75,-49,41,95,-34,124,96,-11,61,-37,-118,94,76,-40,-92,-2,-89,-44,-44,110,103,-99,25,-62,90,44,-95});
    }

    public static void healTouchAndRestart() {
        startTeleport(currentActivePreset != null && !currentActivePreset.isEmpty() ? currentActivePreset : StrVault.d(35546, new byte[]{-36,-63,-42,-124,121,120,68,9,-78,102,86,-33}));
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

    public static String getAdaptiveHardwareSummaryJson() {
        return OemDynamicDeviceLib.getAdaptiveHardwareSummaryJson(appContext, getMaxSupportedFpsTier());
    }

    public static void setAdaptiveInertiaPct(int inertiaPct) {
        fsInertiaPct = Math.max(0, Math.min(60, inertiaPct));
    }

    public static void setExtendedDspParams(int inertiaPct, int phaseLeadPct, int microBoostPct) {
        fsInertiaPct = Math.max(0, Math.min(60, inertiaPct));
        fsPhaseLeadPct = (phaseLeadPct < 0) ? -1 : Math.max(0, Math.min(200, phaseLeadPct));
        fsMicroBoostPct = (microBoostPct < 0) ? -1 : Math.max(0, Math.min(36, microBoostPct));
    }

    public static String getInjectProtectionStatusJson() {
        return InjectProtectionLib.getProtectionStatusJson(appContext);
    }

    public static String getDeviceOptimizationTelemetryJson() {
        return OemDeviceOptimizerLib.getLiveTelemetryJson(appContext, getMaxSupportedFpsTier());
    }

    public static boolean setFullDeviceOptimization(boolean enabled) {
        if (enabled && (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext))) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        if (enabled && !DeviceCapabilityProbeLib.probe(appContext, false).masterOptAvailable) return false;
        final int hz = getMaxSupportedFpsTier();
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    // This profile no longer writes opaque CPU/GPU/RAM/thermal
                    // properties. It only requests an Android-reported refresh tier.
                    ShizukuManager.execCommand(OemDeviceOptimizerLib.buildFullDeviceOptimizeCmd(true, hz));
                } else {
                    String resetOpt = OemDeviceOptimizerLib.buildFullDeviceOptimizeCmd(false, hz);
                    String rollback = ExactRollbackEngineLib.buildCompleteStopRollbackCmd(appContext);
                    ShizukuManager.execCommandOutput(resetOpt + StrVault.k(905863089, 17117953, new byte[]{6,-80,-19}) + rollback);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    public static void setFixsensProfileTuningSilent(
            int gainPct,
            int gainXPct,
            int gainYPct,
            int predictDeci,
            int chunkPx,
            int dzCenti,
            int nzCenti,
            int snapDeciDeg,
            int straightenPct,
            int settleMs,
            int settleDampPct,
            boolean anchorLock,
            boolean linearMode,
            boolean tremorMicro,
            boolean recoilGrip
    ) {
        fsGainPct = Math.max(50, Math.min(250, gainPct));
        fsGainXPct = Math.max(70, Math.min(150, gainXPct));
        fsGainYPct = Math.max(70, Math.min(150, gainYPct));
        fsPredictDeci = Math.max(0, Math.min(50, predictDeci));
        fsChunkPx = Math.max(0, Math.min(36, chunkPx));
        fsDzCenti = Math.max(0, Math.min(400, dzCenti));
        fsNzCenti = Math.max(0, Math.min(800, nzCenti));
        fsSnapDeciDeg = Math.max(0, Math.min(150, snapDeciDeg));
        fsStraightenPct = Math.max(0, Math.min(55, straightenPct));
        fsSettleMs = (settleMs < 0) ? -1 : Math.max(0, Math.min(35, settleMs));
        fsSettleDampPct = (settleDampPct < 0) ? -1 : Math.max(0, Math.min(90, settleDampPct));
        fsAnchorLock = anchorLock;
        fsLinearMode = linearMode;
        fsTremorMicro = tremorMicro;
        fsRecoilGrip = recoilGrip;
        hasFixsensLiveTuning = true;
        fixsensLiveTuningPresetId = currentActivePreset;
    }

    public static void updateFixsensProfileConfig(
            int gainPct,
            int gainXPct,
            int gainYPct,
            int predictDeci,
            int chunkPx,
            int dzCenti,
            int nzCenti,
            int snapDeciDeg,
            int straightenPct,
            int settleMs,
            int settleDampPct,
            boolean anchorLock,
            boolean linearMode,
            boolean tremorMicro,
            boolean recoilGrip
    ) {
        fsGainPct = Math.max(50, Math.min(250, gainPct));
        fsGainXPct = Math.max(70, Math.min(150, gainXPct));
        fsGainYPct = Math.max(70, Math.min(150, gainYPct));
        fsPredictDeci = Math.max(0, Math.min(50, predictDeci));
        fsChunkPx = Math.max(0, Math.min(36, chunkPx));
        fsDzCenti = Math.max(0, Math.min(400, dzCenti));
        fsNzCenti = Math.max(0, Math.min(800, nzCenti));
        fsSnapDeciDeg = Math.max(0, Math.min(150, snapDeciDeg));
        fsStraightenPct = Math.max(0, Math.min(55, straightenPct));
        fsSettleMs = (settleMs < 0) ? -1 : Math.max(0, Math.min(35, settleMs));
        fsSettleDampPct = (settleDampPct < 0) ? -1 : Math.max(0, Math.min(90, settleDampPct));
        fsAnchorLock = anchorLock;
        fsLinearMode = linearMode;
        fsTremorMicro = tremorMicro;
        fsRecoilGrip = recoilGrip;
        hasFixsensLiveTuning = true;
        fixsensLiveTuningPresetId = currentActivePreset;

        final String body = buildLiveRelayConfigBody();
        relayExecutor.execute(() -> {
            if (sEngineEnabled.get() || TouchRelayController.isRelayDaemonAlive()) {
                sEngineEnabled.set(true);
                TouchRelayController.pushLiveConfig(body);
            }
        });
    }

    private static void hydrateSavedUiProfileTuningIfNeeded(String presetId) {
        if (appContext == null || presetId == null || presetId.isEmpty()) return;
        if (hasFixsensLiveTuning && presetId.equals(fixsensLiveTuningPresetId)) return;
        hasFixsensLiveTuning = false;
        fixsensLiveTuningPresetId = null;
        try {
            SharedPreferences up = appContext.getSharedPreferences(StrVault.d(49209, new byte[]{-45,-70,65,-76,-101,40,95,-103,120,-66,26,115,3,93,19,-9,-39}), Context.MODE_PRIVATE);
            String prefix = StrVault.x(58478, new byte[]{-36,61,-91,77,96}, new byte[]{42,79,117,-62,111}) + presetId + "_";
            if (!up.contains(prefix + StrVault.d(28851, new byte[]{92,-102,20,-19,36,-62,66,-109,-17})) && !up.contains(prefix + StrVault.d(25576, new byte[]{-42,40,114,122}))) return;
            fsGainPct = Math.max(50, Math.min(250, up.getInt(prefix + StrVault.x(62597, new byte[]{-58,-102}, new byte[]{99,101}), 100)));
            fsGainXPct = Math.max(70, Math.min(150, up.getInt(prefix + StrVault.m(1223777948, new byte[]{67,-64,27,-102,55}), 100)));
            fsGainYPct = Math.max(70, Math.min(150, up.getInt(prefix + StrVault.d(42751, new byte[]{-98,73,18,82,-2}), 100)));
            fsChunkPx = Math.max(0, Math.min(36, up.getInt(prefix + StrVault.m(1126994831, new byte[]{118,121,-123,-77,-102}), 9)));
            fsPredictDeci = Math.max(0, Math.min(50, up.getInt(prefix + StrVault.k(1292476610, 90379859, new byte[]{69,40,-66,-27,3,108,109}), 2) * 10));
            fsInertiaPct = Math.max(0, Math.min(25, up.getInt(prefix + StrVault.m(1080103979, new byte[]{-29,99,109,91,66,86,79}), 0)));
            fsPhaseLeadPct = Math.max(0, Math.min(200, up.getInt(prefix + StrVault.k(1276294510, 971497109, new byte[]{-127,-10,44,-112,114,81,-49,55,-45}), 115)));
            fsMicroBoostPct = Math.max(0, Math.min(36, up.getInt(prefix + StrVault.d(49307, new byte[]{61,38,-28,67,40,-115,16,-106,-119,-20}), 18)));
            fsSettleMs = Math.max(0, Math.min(35, up.getInt(prefix + StrVault.x(40476, new byte[]{-49,36,-115,-36}, new byte[]{13,-18,-83,-73}), 0)));
            fsSettleDampPct = Math.max(0, Math.min(90, up.getInt(prefix + StrVault.d(5675, new byte[]{38,-126,-23,8,107,-92,-12,46,58,-43,71}), 24)));
            fsDzCenti = Math.max(0, Math.min(400, up.getInt(prefix + StrVault.d(57542, new byte[]{89,11}), 0)));
            fsNzCenti = Math.max(0, Math.min(800, up.getInt(prefix + StrVault.d(61316, new byte[]{22,-7}), 0) * 100));
            fsSnapDeciDeg = Math.max(0, Math.min(150, up.getInt(prefix + StrVault.x(53945, new byte[]{15,-13}, new byte[]{72,-90}), 3) * 10));
            fsStraightenPct = Math.max(0, Math.min(55, up.getInt(prefix + StrVault.m(43267331, new byte[]{-71,-76,74,-21,72,16,-61,-62,75,-65}), 16)));
            fsAnchorLock = up.getBoolean(prefix + StrVault.m(1934855954, new byte[]{2,10,8,-32,-98,62}), false);
            fsLinearMode = true;
            boolean atr = up.getBoolean(prefix + StrVault.x(58473, new byte[]{-42,24,37,1,-25}, new byte[]{94,-105,120,115,51}), true);
            fsTremorMicro = atr;
            fsRecoilGrip = atr;
            hasFixsensLiveTuning = true;
            fixsensLiveTuningPresetId = presetId;
        } catch (Throwable ignored) {}
    }

    private static String buildLiveRelayConfigBody() {
        final String p = (currentActivePreset == null) ? StrVault.d(39129, new byte[]{81,-18,106,53,-21,38,49,-115,-55,-32,-49,11}) : currentActivePreset;
        // Keep live Apply values for their owning profile; hydrate only when the active
        // profile changes so settings from a previous profile cannot leak across.
        hydrateSavedUiProfileTuningIfNeeded(p);

        // 1 · БРИТВА PRO v240 (1:1 • Ноль вязкости • Сильный отклик и резкость под устройство!)
        final int devHz = getMaxSupportedFpsTier();
        OemDynamicDeviceLib.DynamicDspHints dyn = OemDynamicDeviceLib.getDynamicDspHints(devHz);
        int presetIdNum = 1;
        float gain = 1.00f;
        float gainX = 1.00f;
        float gainY = 1.00f;
        float predictFrames = 0.0f;
        float chunkPx = 12.0f;
        float inertiaComp = 0.0f;
        int linearMode = 1;
        int anchorLock = 0;

        float dz = 0.00f;
        float noiseZonePx = 0.00f;
        float predictGain = 0.00f;
        int settleMs = 0;
        float settleDamp = 0.00f;
        float snapDeg = 4.0f;
        float snapRPx = 1.35f;
        float snapCapPx = 3.20f;
        float chunkSpdPxS = (devHz >= 140) ? 1450.0f : ((devHz >= 115) ? 1550.0f : 1680.0f);
        float straightenGain = 0.26f;
        float kdecGain = 0.00f;
        float tremorThPx = 0.00f;
        int tremorHoldMs = 0;
        float tremorDamp = 0.00f;
        float microBoostGain = 0.00f;

        float axisLock = 0.22f;
        float axisCone = 0.28f;
        int phaseLeadJerk = 0;
        float phaseGain = 0.00f;
        int reboundMs = 0;
        float reboundPx = 0.0f;
        int recoilGripFlag = 0;
        int chunkDiv = 68;
        int maxHoldMs = 1;
        int tapLockMs = 0;
        float tapLockPx = 0.0f;
        int gameAwareFlag = 0;
        int adaptiveDzFlag = 0;
        int axisRampFlag = 1;
        float kalmanStrength = 0.00f;
        float antiDriftPx = 0.0f;
        int medianFilterFlag = 0;
        float quantPx = 0.0f;
        int crispChunkMode = 1;
        int virtualIdleLiftMs = 0;
        int aimZoneMode = 1;

        if (StrVault.d(42712, new byte[]{72,66,43,-78,-9,-47,28,80,-106,-59,70,-105,-39}).equals(p)) {
            // 0 · АДАПТАЦИЯ (v271 2D ONE-EURO SILKY MICRO-AIM • ISOTROPIC 0-BEND LEAD • ZERO INERTIA):
            presetIdNum = 5;
            gain = 1.00f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 0.0f; chunkPx = 10.0f; inertiaComp = 0.00f; linearMode = 1; anchorLock = 0;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.00f; settleMs = 0; settleDamp = 0.00f;
            snapDeg = 3.0f; snapRPx = 1.45f; snapCapPx = 2.65f;
            chunkSpdPxS = (devHz >= 140) ? 1680.0f : ((devHz >= 115) ? 1760.0f : 1880.0f);
            straightenGain = 0.22f; kdecGain = 0.00f;
            tremorThPx = 0.00f; tremorHoldMs = 0; tremorDamp = 0.00f; microBoostGain = 0.00f;
            axisLock = 0.18f; axisCone = 0.24f;
            phaseLeadJerk = 0; phaseGain = 0.00f;
            reboundMs = 0; reboundPx = 0.0f; recoilGripFlag = 1;
            chunkDiv = 70; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 0.0f;
            kalmanStrength = 0.00f; antiDriftPx = 0.0f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 1; virtualIdleLiftMs = 0; aimZoneMode = 1;
        } else if (StrVault.d(55632, new byte[]{15,-93,9,-102,-71,-49,-16,74,11,4,94}).equals(p) || p.startsWith(StrVault.m(1954170948, new byte[]{14,-71,20,-111}))) {
            // 5 · СВОЙ КОНФИГ (пользовательская ручная настройка по 14 ползункам)
            presetIdNum = 6;
            gain = 1.00f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 2.0f; chunkPx = 8.0f; inertiaComp = 0.00f; linearMode = 1; anchorLock = 1;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.44f; settleMs = 12; settleDamp = 0.62f;
            snapDeg = 4.0f; straightenGain = 0.22f; kdecGain = 0.14f;
            tremorThPx = 0.78f; tremorHoldMs = 20; tremorDamp = 0.54f; microBoostGain = 0.22f;
            axisLock = 0.20f; axisCone = 0.32f;
            phaseLeadJerk = 1; phaseGain = 1.05f;
            reboundMs = 14; reboundPx = 2.0f; recoilGripFlag = 1;
            chunkDiv = 70; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 3.0f;
            kalmanStrength = 0.0f; antiDriftPx = 0.0f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 1; virtualIdleLiftMs = 0; aimZoneMode = 1;
        } else if (StrVault.d(49878, new byte[]{48,92,-3,-89,-119,-16,78,-78,-47,64}).equals(p)) {
            // 3 · iOS ПЛАВНЫЙ: мягкое шёлковое ведение без рывков и дребезга, как на iPhone!
            presetIdNum = 3;
            gain = 1.00f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 1.0f; chunkPx = 4.0f; linearMode = 1; anchorLock = 1;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.23f; settleMs = 14; settleDamp = 0.52f;
            snapDeg = 8.0f; straightenGain = 0.44f; kdecGain = 0.12f;
            tremorThPx = 0.90f; tremorHoldMs = 22; tremorDamp = 0.58f; microBoostGain = 0.22f;
            axisLock = 0.30f; axisCone = 0.34f;
            phaseLeadJerk = 1; phaseGain = 1.18f;
            reboundMs = 12; reboundPx = 1.4f; recoilGripFlag = 1;
            chunkDiv = 66; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 3.0f;
            adaptiveDzFlag = 0; axisRampFlag = 1;
            kalmanStrength = 0.34f; antiDriftPx = 0.00f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 0; virtualIdleLiftMs = 0; aimZoneMode = 1;
        } else if (StrVault.d(53461, new byte[]{78,119,-107,89,58,54,-37,116,98}).equals(p)) {
            // 4 · ROG PHONE: чёткий киберспортивный отклик (чуть мягче Бритвы PRO, полный контроль!)
            presetIdNum = 4;
            gain = 1.00f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 2.0f; chunkPx = 8.0f; linearMode = 1; anchorLock = 1;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.46f; settleMs = 16; settleDamp = 0.74f;
            snapDeg = 9.0f; straightenGain = 0.34f; kdecGain = 0.12f;
            tremorThPx = 0.75f; tremorHoldMs = 22; tremorDamp = 0.60f; microBoostGain = 0.28f;
            axisLock = 0.32f; axisCone = 0.34f;
            phaseLeadJerk = 1; phaseGain = 1.50f;
            reboundMs = 16; reboundPx = 2.4f; recoilGripFlag = 1;
            chunkDiv = 70; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 3.0f;
            kalmanStrength = 0.24f; antiDriftPx = 0.0f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 1; virtualIdleLiftMs = 0; aimZoneMode = 1;
        }

        // Apply active profile's FixSens-style live editor tuning (applied explicitly via "Применить" button!)
        if (hasFixsensLiveTuning) {
            gain = fsGainPct / 100.0f;
            gainX = fsGainXPct / 100.0f;
            gainY = fsGainYPct / 100.0f;
            predictFrames = fsPredictDeci / 10.0f;
            predictGain = Math.min(0.90f, predictFrames * 0.22f);
            inertiaComp = fsInertiaPct / 100.0f;
            if (fsPhaseLeadPct >= 0) {
                phaseGain = fsPhaseLeadPct / 100.0f;
                phaseLeadJerk = (phaseGain > 0.01f) ? 1 : 0;
            }
            if (fsMicroBoostPct >= 0 && fsTremorMicro) {
                microBoostGain = fsMicroBoostPct / 100.0f;
            }
            chunkPx = (float) fsChunkPx;
            dz = fsDzCenti / 100.0f;
            noiseZonePx = fsNzCenti / 100.0f;
            snapDeg = fsSnapDeciDeg / 10.0f;
            straightenGain = fsStraightenPct / 100.0f;
            if (fsSettleMs >= 0) {
                settleMs = fsSettleMs;
                reboundMs = fsSettleMs;
            }
            if (fsSettleDampPct >= 0) {
                float tf = fsSettleDampPct / 100.0f;
                settleDamp = (settleMs > 0) ? tf : 0.0f;
                if (fsTremorMicro && tf > 0.01f) {
                    // v242 Short-Swipe Touch Filter Wiring: real integer tremor band (1.35..3.28px) + 1:1 micro-Kalman!
                    tremorThPx = 1.35f + tf * 2.15f;
                    tremorHoldMs = 14 + Math.round(tf * 16.0f);
                    tremorDamp = Math.min(0.80f, tf * 0.88f);
                    // v297 Zero-Lag Micro-Aim: tf <= 6% keeps One-Euro strictly OFF (0ms latency at 100% sharpness!)
                    kalmanStrength = (tf <= 0.06f) ? 0.0f : Math.min(0.60f, (tf - 0.06f) * 0.68f);
                } else if (tf <= 0.01f) {
                    tremorThPx = 0.0f;
                    tremorDamp = 0.0f;
                    kalmanStrength = 0.0f;
                }
            }
            anchorLock = fsAnchorLock ? 1 : 0;
            linearMode = fsLinearMode ? 1 : 0;
            recoilGripFlag = fsRecoilGrip ? 1 : 0;
            if (!fsTremorMicro) {
                tremorThPx = 0.0f;
                tremorDamp = 0.0f;
                kalmanStrength = 0.0f;
                microBoostGain = 0.0f;
            }
            if (snapDeg <= 0.1f) {
                axisLock = 0.0f;
                axisRampFlag = 0;
            } else {
                axisLock = Math.min(0.42f, (snapDeg / 15.0f) * 0.42f);
                axisRampFlag = 1;
            }
        }

        // Pure 1:1 Linear Teleport Chunks: ZERO acceleration, ZERO post-flick brakes!
        if (!hasFixsensLiveTuning) {
            if (presetIdNum == 5) { gain = 1.00f; chunkPx = 32.0f; phaseGain = 2.00f; }       // Автоподбор (макс до 36)
            else if (presetIdNum == 1) { gain = 1.00f; chunkPx = 28.0f; phaseGain = 1.80f; }  // БРИТВА PRO
            else if (presetIdNum == 4) { gain = 1.00f; chunkPx = 20.0f; phaseGain = 1.40f; }  // ROG PHONE
            else if (presetIdNum == 3) { gain = 1.00f; chunkPx = 8.0f; phaseGain = 0.60f; }   // iOS Плавный
            else { gain = 1.00f; chunkPx = 28.0f; phaseGain = 1.80f; }                        // Свой конфиг
        }
        gain = Math.max(0.50f, Math.min(2.50f, gain));
        gainX = Math.max(0.70f, Math.min(1.50f, gainX));
        gainY = Math.max(0.70f, Math.min(1.50f, gainY));
        chunkPx = Math.max(0.0f, Math.min(36.0f, chunkPx));
        phaseGain = Math.max(0.0f, Math.min(2.00f, phaseGain));
        phaseLeadJerk = (phaseGain > 0.01f) ? 1 : 0;
        linearMode = 1; anchorLock = 0; crispChunkMode = 1;
        predictFrames = 0.0f; predictGain = 0.0f; inertiaComp = 0.0f;
        settleMs = 0; settleDamp = 0.0f; reboundMs = 0; reboundPx = 0.0f;
        microBoostGain = 0.0f; tremorThPx = 0.0f; tremorHoldMs = 0; tremorDamp = 0.0f;
        kalmanStrength = 0.0f; antiDriftPx = 0.0f; tapLockMs = 0;
        snapDeg = 0.0f; axisLock = 0.0f; straightenGain = 0.0f;
        quantPx = 0.0f; virtualIdleLiftMs = 0;

        return String.format(Locale.US,
                StrVault.d(57044, new byte[]{-17,31,7,90,-9,22,-104,82,50,-80,105,63,-97}) +
                StrVault.d(60627, new byte[]{-1,-46,-41,30,58,0,7,-32,-55,-3}) +
                StrVault.d(6210, new byte[]{120,-16,-51,-99,-6,-81,-39,123,50,-123,76,12}) +
                StrVault.d(9793, new byte[]{109,39,13,112,-124,73,-108,-48,-127,-45,9,-10}) +
                StrVault.d(13376, new byte[]{-47,-30,-2,-95,88,26,-15,-87,-103,24,-27,51,48,111,62}) +
                StrVault.d(16959, new byte[]{125,-117,-62,-107,-84,52,79,-71,-19,-113,30,13,53,-51,122}) +
                StrVault.d(20542, new byte[]{5,-56,94,16,-46,-71,7,3,-10,-20,96,-97,15,111}) +
                StrVault.d(24125, new byte[]{67,-76,-20,48,71,38,2,-89,-41,-87,50,1,126,-62,65,-80,88,-119,22,-18}) +
                StrVault.d(27708, new byte[]{41,45,-18,-100,-94,-98,116,102,-73,77,122,-70,-77,32,29,19,103,98}) +
                StrVault.d(31291, new byte[]{-5,-101,28,-46,-94,-57,1,13,-66,110,-92,37,72,78,-43,109,-3}) +
                StrVault.d(34874, new byte[]{102,-56,42,-45,-107,18,-66,-46,-103,71,4,-46,-25,-117,72,-18,-107,-46,-46}) +
                StrVault.d(38457, new byte[]{-110,61,-84,5,-118,-124,1,-39,123,-48,-50,58,93,53,81,92,76,-22}) +
                StrVault.d(42040, new byte[]{22,-25,51,-43,-123,64,-6,-5,-2,-75,85,78,-18}) +
                StrVault.d(45623, new byte[]{21,-14,120,-41,-83,-76,96,-94,-64,-92,11,-70,43,9,40,86,-47}) +
                StrVault.d(49206, new byte[]{6,-63,50,-69,-69,59,37,-67,21,37,-59,-118,40,73}) +
                StrVault.d(52789, new byte[]{-101,124,-29,-2,65,30,25,101,14,9,-51,84,-93,42,100,30,-56,14,-5,43,121}) +
                StrVault.d(56372, new byte[]{-111,-51,-18,-89,83,43,55,-27,24,12,-84,77,21,60,43}) +
                StrVault.d(59955, new byte[]{52,-22,109,-51,-115,-123,-119,41,-36,-128,119,-101,-47,15,-25,31,-87,-18}) +
                StrVault.d(5538, new byte[]{87,-97,-12,-41,33,103,-88,-96,-65,63,-52,-51,95,-19,-43,66,69,21}) +
                StrVault.d(9121, new byte[]{-46,-56,-90,-30,14,64,-55,-24,-82,-4,-111,76,124,-89,-53,-48,2}) +
                StrVault.d(12704, new byte[]{13,-74,-118,-115,-72,45,39,90,-14,-33,17,94,72,16,74,122,-62,-30,125,33,117,9}) +
                StrVault.d(16287, new byte[]{23,9,47,18,0,125,-12,115,-77,73,123,6,-83,29,-51}) +
                StrVault.d(19870, new byte[]{-71,96,99,-46,105,63,-89,59,104,29,-64,112,67,1,79}) +
                StrVault.d(23453, new byte[]{-70,67,-52,61,-43,108,-70,119,-49,58,-88,-90}) +
                StrVault.d(27036, new byte[]{-122,-22,115,109,91,63,-94,-41,-41,-103,41,-20,-93,-116,11,-126,-122,63,7}) +
                StrVault.d(30619, new byte[]{-127,-46,-113,-87,97,-19,-10,67,114,-5,-2,107,68,47,44,-96,-100,42,-51,112,-108}) +
                StrVault.d(34202, new byte[]{62,-118,-17,38,102,54,-26,-67,52,75,-80,105,-11,-76,11,80,111,77,-71}) +
                StrVault.d(37785, new byte[]{64,41,-28,38,-4,124,-121,64,61,19,77,-47,-112,45}) +
                StrVault.d(41368, new byte[]{113,36,0,-22,-116,81,126,115,-118,124,-34,27,-4,-111}) +
                StrVault.d(44951, new byte[]{-58,74,4,-105,-100,-110,-70,-82,110,-63,116,77,64,7,119,-40}) +
                StrVault.d(48534, new byte[]{-110,-5,69,89,39,-49,-58,26,43,-117,11,-121,108}) +
                StrVault.d(52117, new byte[]{-40,-108,-7,-80,-35,99,-41,92,111,-19,-105,105,-121,-102,-65}) +
                StrVault.d(55700, new byte[]{125,88,-7,-106,-25,-1,-30,112,-101,9,-111,-1,117}) +
                StrVault.d(59283, new byte[]{-119,12,108,-1,-106,57,-123,-122,-56,-127,-123,-49,-122}) +
                StrVault.d(4866, new byte[]{-20,61,0,49,11,84,120,61,-95,-113,48,48,-53,127,-125}) +
                StrVault.d(8449, new byte[]{122,-29,69,99,-38,-94,-26,88,0,83,-70,23,4,-119,-107,32,46,-73,67,-29,3}) +
                StrVault.d(12032, new byte[]{-22,-89,-11,-28,-87,108,32,23,-89,-104,-52,57,46,-61,-99,-40,-49}) +
                StrVault.d(15615, new byte[]{-69,-109,-31,109,1,116,127,113,123,61,54,52,-65,-87,-58}) +
                StrVault.d(19198, new byte[]{112,37,55,75,123,-27,112,109,-9,-24,-22,-8,-46,-110,45,-119,99}) +
                StrVault.d(22781, new byte[]{-26,106,76,-52,34,-85,125,120,101,86,-74,112,-71,-4}) +
                StrVault.d(26364, new byte[]{-104,-110,-94,-50,-33,65,-122,26,-30,-104,-105,-19,-2,-123,-42,-56,95,85}) +
                StrVault.d(29947, new byte[]{-36,66,-4,-60,-7,-14,-84,-20,-52,26,-53,72,90,56,-19,12,10,-5}) +
                StrVault.d(33530, new byte[]{69,-78,-61,-122,-35,34,5,-82,-120,-107,-33,8,21,107}) +
                StrVault.d(37113, new byte[]{-91,96,-80,-17,46,-51,-109,53,109,-14,-32,56,46,33,-103}) +
                StrVault.d(40696, new byte[]{-52,29,-30,-125,-38,-22,-64,-40,-37,111,77,11,-13,-8,-9}) +
                StrVault.d(44279, new byte[]{17,122,-56,124,62,-27,108,-42,5,74,-6,22,62,124,37,98,98,-103,109,-105}) +
                StrVault.d(47862, new byte[]{-106,-82,-3,121,14,-40,-71,-59,-37,98,99,-48,47,-32,-113,-92,-46,97,-24,-76,-96}) +
                StrVault.d(51445, new byte[]{48,-64,28,-43,23,-17,-70,-111,-63,-78,-85,107,83,68,-22,-103,-15,-122,3,8,-37}) +
                StrVault.d(55028, new byte[]{-55,-74,-56,-57,33,-9,104,-29,102,-63,-86,-11,24,-109,75,124,97,102,-49}) +
                StrVault.d(58611, new byte[]{126,61,120,67,97,82,37,-104,43,32,-106,41,44,-34,101,-6,-101}) +
                StrVault.d(4194, new byte[]{104,57,-33,91,76,30,100,46,67,115,-90,-42,26,-29}) +
                StrVault.d(7777, new byte[]{-98,1,-85,78,96,-84,90,-123,-113,88,-18,53,-75,50,100,-43,-73,36,-122,78}) +
                StrVault.d(11360, new byte[]{-104,71,92,18,-76,-32,85,-21,-74,75,122,125,-62,-60,122,13,-128,56,-47,33,-76,-5,39,-57}) +
                StrVault.d(14943, new byte[]{-72,-105,79,53,67,21,-47,88,-87,40,-103,-59,19,97,-38,-63,-78}) +
                StrVault.d(57732, new byte[]{-35,-81,-18,46,51,-27,-66,67,-117,-86,70,-67,51,-7,100}) +
                StrVault.d(61553, new byte[]{3,7,-29,70,89,-59,-77,125,-40,-10,-2,96,73,109,-31,-20,68}) +
                StrVault.d(65374, new byte[]{-94,-96,-42,73,49,95,-34,-37,125,75,22,-76,-67,-84,-33,-103,-88,109,-79,5}),
                presetIdNum, gain, gainX, gainY, linearMode, anchorLock, chunkPx, predictFrames, inertiaComp,
                dz, noiseZonePx, predictGain, settleMs, settleDamp,
                snapDeg, straightenGain, kdecGain, tremorThPx, tremorHoldMs, tremorDamp, microBoostGain,
                axisLock, axisCone, phaseLeadJerk, phaseGain,
                reboundMs > 0 ? 1 : 0, reboundMs, reboundPx, recoilGripFlag,
                chunkDiv, maxHoldMs, tapLockMs, tapLockPx, gameAwareFlag,
                adaptiveDzFlag, axisRampFlag, kalmanStrength, antiDriftPx, medianFilterFlag,
                quantPx, crispChunkMode, virtualIdleLiftMs, aimZoneMode,
                snapRPx, snapCapPx, chunkSpdPxS);
    }

    public static void updateParameters(double sharp, double sx, double sy, int chunks, int chunkFast, double straight, int stick, int grid, int pause, double accel) {
        currentSharp = sharp; currentSx = sx; currentSy = sy;
        currentChunks = chunks; currentChunkFast = chunkFast;
        currentStraight = straight; currentStick = stick; currentGrid = grid;
        currentPause = pause; currentAccel = accel;
        if (!sEngineEnabled.get() || !NativeGuard.isSessionActive()) return;
        ScheduledFuture<?> prev = pendingCommitTask;
        if (prev != null) prev.cancel(false);
        pendingCommitTask = debounceScheduler.schedule(() -> {
            try {
                if (!sEngineEnabled.get() || !NativeGuard.isSessionActive()) return;
                final String liveBody = buildLiveRelayConfigBody();
                relayExecutor.execute(() -> TouchRelayController.pushLiveConfig(liveBody));
            } catch (Throwable ignored) {}
        }, 35, TimeUnit.MILLISECONDS);
    }

    private static int resolveActivePresetNum() {
        final String p = (currentActivePreset == null) ? "" : currentActivePreset;
        if (StrVault.d(42712, new byte[]{72,66,43,-78,-9,-47,28,80,-106,-59,70,-105,-39}).equals(p)) return 5;
        if (StrVault.d(55632, new byte[]{15,-93,9,-102,-71,-49,-16,74,11,4,94}).equals(p) || p.startsWith(StrVault.m(1954170948, new byte[]{14,-71,20,-111}))) return 6;
        if (StrVault.d(49878, new byte[]{48,92,-3,-89,-119,-16,78,-78,-47,64}).equals(p)) return 3;
        if (StrVault.d(53461, new byte[]{78,119,-107,89,58,54,-37,116,98}).equals(p)) return 4;
        return 1;
    }

    private static String buildSharpLinearInputShellCmd(int presetIdNum) {
        final String strat = (presetIdNum == 3) ? "int1" : "impulse";
        final String profTag;
        final int ptrSpeed, lpMs, mpMs;
        if (presetIdNum == 6 && hasFixsensLiveTuning) {
            profTag = "custom_godmode";
            ptrSpeed = Math.max(-7, Math.min(7, Math.round((fsGainPct - 100) / 14.0f) + 3));
            lpMs = 100; mpMs = 80;
        } else if (presetIdNum == 4) {
            profTag = "rog_teleport"; ptrSpeed = 0; lpMs = 100; mpMs = 80;
        } else if (presetIdNum == 3) {
            profTag = "ios_teleport"; ptrSpeed = 0; lpMs = 150; mpMs = 110;
        } else if (presetIdNum == 5) {
            profTag = "adaptive_teleport"; ptrSpeed = 0; lpMs = 100; mpMs = 80;
        } else {
            profTag = "razor_teleport"; ptrSpeed = 0; lpMs = 100; mpMs = 80;
        }
        return "sp() { [ \"$(getprop \"$1\")\" = \"$2\" ] || setprop \"$1\" \"$2\" 2>/dev/null; }; "
                + "dc() { cmd device_config put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; "
                + "st() { settings put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; "
                + "sp debug.so2.sens_profile " + profTag + "; "
                + "sp debug.velocitytracker.strategy " + strat + "; "
                + "sp debug.velocitytracker.alt.strategy impulse; "
                + "sp debug.input.filter.type none; "
                + "sp debug.touch.size.calibration none; sp debug.touch.pressure.calibration none; "
                + "sp debug.touch.orientation.calibration none; sp debug.touch.distance.calibration none; "
                + "sp debug.oplus.touch.report_rate 4; "
                + "for k in debug.inputconsumer.resample debug.inputconsumer.smoothing debug.inputconsumer.batch debug.inputconsumer.filter debug.inputconsumer.prediction debug.inputconsumer.sync debug.inputconsumer.latency debug.input.resampling.enabled debug.input.resampling.latency_ns debug.input.resampling.min_delay_ns debug.input.resampling.max_predict_ns debug.input.coalesce_motion_events debug.input.enable_motion_prediction debug.input.enable_stylus_prediction debug.input.motion_predictor.enabled debug.input.motion_predictor.enable debug.input.motion_predictor.smoothing debug.input.motion_predictor.prediction_interval_ns debug.motion_predictor.smoothing debug.input.smoothing debug.input.smooth debug.input.sample_smoothing debug.input.move_smooth debug.input.swipe_smooth debug.input.pointer_smoothing debug.input.forward_smoothing debug.input.force_smoothing debug.input.ramp_up_smoothing debug.input.adaptive_smoothing debug.input.velocity_smoothing debug.input.trajectory_smoothing debug.input.smoothing_filter debug.input.angle_smoothing debug.input.path_smoothing debug.input.bezier_smoothing debug.input.kalman_filter debug.input.kalman.enabled debug.input.one_euro_filter.enabled debug.input.ema_filter debug.input.moving_average debug.input.averaging debug.input.multi_touch_averaging debug.input.velocity_averaging debug.input.filter debug.input.filter.enabled debug.input.filter_enable debug.input.filtering debug.input.accessibility_filter debug.input.window_filter debug.input.coordinate_correction_enabled debug.input.auto_correction debug.input.correction debug.input.arc_correction debug.input.curve_fitting debug.input.curve debug.input.stabilization debug.input.resample debug.input.prediction debug.input.interp debug.input.glide debug.input.float debug.input.acceleration debug.input.deceleration debug.input.inertia debug.input.damping debug.input.friction debug.input.decay debug.input.delay debug.input.scaling debug.input.adaptive debug.input.clipping debug.input.velocity_limit debug.input.deadzone debug.input.jitter debug.input.slop debug.input.tap_slop debug.input.touch_slop debug.input.raw_latency debug.input.dispatch_timeout_ms debug.input.blocking_timeout_ms debug.input.defer_dispatch debug.input.focus_request_timeout_ms debug.input.queue debug.input.queue_delay debug.input.vsync debug.input.sync debug.input.surface_sync debug.input.cushion_response debug.input.post_processing debug.input.subpixel_precision debug.input.log_events debug.input.log_resample_events debug.input.log_input_events debug.input.trace debug.inputflinger.trace debug.inputflinger.filter debug.inputflinger.lowpass_filter debug.inputflinger.lookahead_smoothing debug.inputflinger.contact_softening debug.inputflinger.history_averaging debug.input_reader.smoothing debug.input_reader.filter debug.input_reader.latency debug.input_reader.calibration debug.input_reader.resample debug.input_reader.prediction debug.input_reader.batch debug.inputreader.noise_filter debug.inputreader.soft_motion debug.inputreader.sample_averaging debug.input_dispatcher.smoothing debug.input_dispatcher.filter debug.input_dispatcher.latency debug.input_dispatcher.queue debug.input_dispatcher.sync debug.input_dispatcher.resample debug.input_dispatcher.prediction debug.input_manager.smoothing debug.input_manager.filter debug.input_transport.smoothing debug.input_transport.resample debug.input_transport.latency debug.input_transport.sync debug.input_channel.filter debug.input_channel.smoothing debug.input_channel.latency debug.input_channel.queue debug.motion_event.smoothing debug.motion_event.filter debug.motion_event.resample debug.motion_event.batch debug.motion_event.coalesce debug.motion_event.interp debug.motion_event.prediction debug.gameactivity.motion_filter debug.velocitytracker.enable_prediction debug.velocitytracker.prediction debug.velocitytracker.extrapolate debug.velocitytracker.smoothing debug.velocitytracker.weight debug.velocitytracker.filter debug.velocitytracker.inertia debug.velocitytracker.clamp debug.velocitytracker.decay debug.touch.smoothing debug.touch.smooth debug.touch.move_smooth debug.touch.swipe_smooth debug.touch.softness debug.touch.filter debug.touch.filter.level debug.touch.filter_enable debug.touch.filtering debug.touch.noise.filter debug.touch.kalman_filter debug.touch.ema_filter debug.touch.moving_average debug.touch.averaging debug.touch.adaptive_smoothing debug.touch.velocity_smoothing debug.touch.trajectory_smoothing debug.touch.smoothing_filter debug.touch.angle_smoothing debug.touch.path_smoothing debug.touch.bezier_smoothing debug.touch.correction debug.touch.arc_correction debug.touch.curve_fitting debug.touch.curve debug.touch.stabilization debug.touch.resample debug.touch.prediction debug.touch.interp debug.touch.glide debug.touch.float debug.touch.acceleration debug.touch.deceleration debug.touch.inertia debug.touch.damping debug.touch.friction debug.touch.decay debug.touch.delay debug.touch.scaling debug.touch.adaptive debug.touch.deadzone debug.touch.jitter debug.touch.slop debug.touch.sample_batch debug.touch.queue debug.touch.queue_delay debug.touch.vsync debug.touch.sync debug.touch.surface_sync debug.touch.window_filter debug.touch.post_processing debug.touch.dynamic_scaling debug.pointer.smoothing debug.pointer.smooth debug.pointer.filter debug.pointer.filtering debug.pointer.kalman_filter debug.pointer.smoothing_filter debug.pointer.velocity_smoothing debug.pointer.path_smoothing debug.pointer.averaging debug.pointer.correction debug.pointer.curve debug.pointer.stabilization debug.pointer.resample debug.pointer.prediction debug.pointer.interp debug.pointer.glide debug.pointer.float debug.pointer.acceleration debug.pointer.deceleration debug.pointer.inertia debug.pointer.damping debug.pointer.friction debug.pointer.delay debug.pointer.deadzone debug.pointer.jitter debug.pointer.coalesce debug.pointer.queue_delay debug.oplus.touch.smooth_level debug.oplus.touch.smooth_filter debug.oplus.touch.kalman_filter debug.oplus.touch.coord_averaging debug.oplus.touch.jitter_filter debug.oplus.touch.edge_filter debug.oplus.touch.anti_mistouch_filter debug.oplus.touch.adaptive_filter debug.oplus.touch.algo_postprocess debug.oplus.touch.service_filter debug.oplus.touch.middleware_enabled debug.oplus.touch.ahead_filter debug.oplus.touch.prediction_level debug.oplus.touch.damp_level debug.oplus.touch.friction_level debug.oplus.touch.inertia_level debug.oplus.touch.deadzone debug.oplus.touch.swipe_filter debug.oplus.touch.direction_filter debug.oplus.touch.release_filter debug.oplus.touch.angle_snap debug.oplus.touch.line_stabilizer debug.oplus.touch.log_level debug.vendor.touch.kalman_filter debug.vendor.touch.filter debug.vendor.touch.filter.enable debug.vendor.touch.postprocess debug.vendor.touch.algo_enabled debug.vendor.touch.log_level debug.vendor.qti.inputopts.movetouchslop; do sp \"$k\" 0; done; "
                + "for k in debug.input.disable_smoothing debug.input.no_resampling debug.input.no_resampling_consumer debug.input.unbuffered_dispatch debug.input.unbuffered debug.touch.unbuffered debug.input.touch_filter_disabled debug.input.stabilizer_disabled debug.input.raw debug.touch.raw debug.pointer.raw debug.motion_event.raw debug.input.raw_events debug.touch.raw_events debug.pointer.raw_events debug.input_reader.raw debug.input_dispatcher.raw debug.input_manager.raw debug.inputconsumer.raw debug.inputflinger.raw debug.input_transport.raw debug.input_channel.raw debug.oplus.touch.raw debug.vendor.touch.raw debug.input.raw_coords debug.touch.raw_coords debug.input.raw_delta debug.touch.raw_delta debug.pointer.raw_delta debug.input.raw_input debug.touch.raw_input debug.input.raw_samples debug.touch.raw_samples debug.input.raw_tracking debug.touch.raw_tracking debug.input.bypass_processing debug.touch.bypass_processing debug.input.low_latency debug.touch.low_latency debug.input.native_input debug.touch.native_input debug.input.direct debug.touch.direct debug.input.fast_path debug.touch.fast_path debug.input.historical_samples debug.input.weight debug.touch.weight debug.pointer.weight debug.motion_event.weight debug.input.coord_weight debug.touch.coord_weight debug.input.event_weight debug.touch.event_weight debug.oplus.touch.game_mode debug.vendor.qti.inputopts.enable; do sp \"$k\" 1; done; "
                + "dc input_native_boot velocitytracker_strategy " + strat + "; "
                + "dc input_native_boot resampling_enabled false; "
                + "dc input_native_boot motion_predictor_enabled false; "
                + "dc input_native_boot deep_press_enabled false; "
                + "st system touch_sensitivity 1; st system sem_enhanced_cpu_responsiveness 1; "
                + "st system pointer_speed " + ptrSpeed + "; "
                + "st secure tap_duration_threshold 0.0; st secure touch_blocking_period 0.0; "
                + "st secure touch_slop 0; st global touch_slop 0; "
                + "st secure long_press_timeout " + lpMs + "; st secure multi_press_timeout " + mpMs + "; "
                + "st global block_untrusted_touches 0; "
                + "sp debug.sf.disable_backpressure true; sp debug.sf.enable_gl_backpressure false; "
                + "sp debug.sf.latch_unsignaled 1; sp debug.sf.set_idle_timer_ms 0; sp debug.sf.set_touch_timer_ms 0; "
                + "sp debug.hwui.skip_empty_damage true; sp debug.hwui.use_buffer_age false;";
    }

    private static String buildSharpLinearResetShellCmd() {
        return "sp() { setprop \"$1\" \"$2\" 2>/dev/null; }; "
                + "dcd() { cmd device_config delete \"$1\" \"$2\" 2>/dev/null; }; "
                + "sp debug.so2.sens_profile \"\"; sp debug.inputconsumer.resample 1; "
                + "sp debug.input.no_resampling 0; sp debug.input.no_resampling_consumer 0; "
                + "sp debug.input.resampling.enabled 1; sp debug.input.coalesce_motion_events 1; "
                + "sp debug.input.unbuffered_dispatch 0; sp debug.input.disable_smoothing 0; "
                + "sp debug.input.smoothing 1; sp debug.velocitytracker.strategy \"\"; "
                + "sp debug.velocitytracker.alt.strategy \"\"; sp debug.velocitytracker.enable_prediction 1; "
                + "sp debug.input.enable_motion_prediction 1; sp debug.input.enable_stylus_prediction 1; "
                + "sp debug.input.motion_predictor.enabled 1; sp debug.oplus.touch.game_mode 0; "
                + "sp debug.sf.disable_backpressure false; sp debug.sf.enable_gl_backpressure true; "
                + "sp debug.sf.latch_unsignaled 0; "
                + "dcd input_native_boot velocitytracker_strategy; dcd input_native_boot resampling_enabled; "
                + "dcd input_native_boot motion_predictor_enabled; dcd input_native_boot deep_press_enabled; "
                + "settings put system pointer_speed 0 2>/dev/null; settings put system touch_sensitivity 0 2>/dev/null; "
                + "settings delete secure tap_duration_threshold 2>/dev/null; settings delete secure touch_blocking_period 2>/dev/null; "
                + "settings delete secure touch_slop 2>/dev/null; settings delete global touch_slop 2>/dev/null; "
                + "settings delete secure long_press_timeout 2>/dev/null; settings delete secure multi_press_timeout 2>/dev/null; "
                + "settings delete global block_untrusted_touches 2>/dev/null;";
    }

    private static void commitParametersToNative() {
        if (!NativeGuard.isSessionActive() || !sEngineEnabled.get()) return;
        int hz = getMaxSupportedFpsTier();
        boolean explicitFpsLock = false;
        if (appContext != null) {
            SharedPreferences cfgP = appContext.getSharedPreferences(StrVault.d(18526, new byte[]{29,96,28,-117,51,27,-97,123,68,44,26,-121,-6,-98}), Context.MODE_PRIVATE);
            if (cfgP.getBoolean(StrVault.d(22109, new byte[]{-23,52,69,125,65,10,110,127,-90,-67,-49,-66,-52,-102,98}), false)) {
                int savedFps = cfgP.getInt(StrVault.d(25692, new byte[]{73,-107,97,106,92,71,-19,-2,119,123,-9,-48,18,100}), hz);
                explicitFpsLock = true;
                if (savedFps >= 60) hz = snapFpsToSystemTier(savedFps);
            }
        }

        try {
            if (O0Il.isLoaded()) {
                int activeChunk = Math.max(1, fsChunkPx > 0 ? fsChunkPx : 12);
                O0Il.m30(0, 1.0f, activeChunk, true);
            }
        } catch (Throwable ignored) {}

        final String liveCfg = buildLiveRelayConfigBody();
        relayExecutor.execute(() -> TouchRelayController.startRelayWithConfig(appContext, "direct", liveCfg));

        StringBuilder cmd = new StringBuilder();
        // Multi-OEM Refresh Rate Unlock (Realme/OPPO min=1 -> targetHz, all others 100% hard lock)
        // v208 Anti-Overheat: ONLY lock display min_refresh_rate if user explicitly enabled FPS Lock!
        if (explicitFpsLock) {
            cmd.append(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(hz)).append(StrVault.m(2109492741, new byte[]{-23}));
        }
        // Multi-OEM 240Hz Touch Sampling + Dynamic Per-Device/ROM Fixes (MIUI 14, Realme Note 50, Infinix Edge, etc.)
        DeviceHardwareCatalogLib.PhoneSpec dbPhone = DeviceHardwareCatalogLib.detect(hz);
        cmd.append(OemTouchRateLib.buildForce240HzShellCmd(Math.max(OemTouchRateLib.TARGET_POLL_HZ, dbPhone.touchHz))).append(StrVault.m(2107910062, new byte[]{2}));
        cmd.append(OemDynamicDeviceLib.buildDynamicDeviceFixShellCmd(hz)).append(StrVault.k(718085874, 592435122, new byte[]{68}));
        // v135: Engage 120-Minute Endurance, Light Auto-Opt & Hygiene Scrub (factory snapshots captured atomically on stretchExecutor!)
        cmd.append(OemLightAutoOptLib.buildLightAutoOptCmd(true)).append(StrVault.m(1018362765, new byte[]{65}));
        cmd.append(SessionEndurance120Lib.buildSustained120MinCmd(hz)).append(StrVault.m(2029879950, new byte[]{-118}));
        cmd.append(InjectProtectionLib.buildHygieneScrubCmd()).append(StrVault.k(686310522, 292086922, new byte[]{-15}));

        cmd.append(StrVault.d(32858, new byte[]{28,87,-2,99,-73,55,-42,122,111,89,-5,41,-119,-92,-6,3,117,58,-33,22,-53,-70,-81,-50,23,76,-19,-14,-106,71,-1,30,-56,34,69,-71,83,84,111,-103,37,40,65,66,-103,108,66,23}));
        cmd.append(StrVault.d(36441, new byte[]{41,124,-94,107,24,48,-77,-31,120,78,1,-39,-66,-1,-38,77,104,0,71,36,47,-72,-113,-120,-64,28,30,-95,59,-52,82,10,-77,122,-109,-40,80,6,18,-57,-27,-46,74,103,84,60,4,84,37,-123,109,32}));
        cmd.append(StrVault.d(40024, new byte[]{14,40,-98,11,-26,68,-75,32,57,-106,26,-3,-114,-67,98,2,7,-118,-122,61,84,-113,63,-81,-93,90,64,127,54,-69,56,120,99,8,40,23,123,20,50,-15,-75,-67,-64,-18,-47,-60,39,-66,29}));
        cmd.append(StrVault.d(43607, new byte[]{-35,101,29,-39,70,23,113,-39,41,18,-11,-107,101,-35,-15,-48,9,28,-122,42,99,-83,-31,-4,-17,10,30,-7,114,59,-1,3,32,-24,38,-31,-108,7,89,-23,-118,-21,10,26,97,117,-25,0}));



        cmd.append("\n").append(buildSharpLinearInputShellCmd(resolveActivePresetNum()));

        final String finalCmd = cmd.toString();
        long nowShellMs = System.currentTimeMillis();
        if (nowShellMs - lastSystemShellCommitMs >= 15000L) {
            lastSystemShellCommitMs = nowShellMs;
            stretchExecutor.execute(() -> {
                try {
                    ExactRollbackEngineLib.captureAllPreStartSnapshots(appContext);
                    ShizukuManager.execCommand(finalCmd);
                    OemUninstallCleanupGuardLib.armWatchdogAsync(appContext);
                } catch (Throwable ignored) {}
            });
        }
    }

    public static void setRawInputNoSmoothing(boolean enabled) {
        if (enabled) {
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return;
            execShizukuCommand(
                    StrVault.d(47190, new byte[]{30,-92,-109,-71,100,122,42,-40,-80,23,71,-71,4,72,-78,112,-51,-39,-59,-96,47,-71,-6,-124,-105,45,-22,-30,74,104,115,-68,-127,-121,66,-105,100,110,74,64,-12,76,-116,2,-80,17,-72}) +
                    StrVault.d(50773, new byte[]{-2,83,57,8,103,-90,-105,6,-21,97,-78,-71,-72,-40,76,-12,-83,124,63,23,100,32,69,-121,-9,-127,-121,4,-100,-41,126,-61,-92,-55,-59,6,-74,101,43,35,23,-30,18,-41,-121}) +
                    StrVault.d(54356, new byte[]{33,-95,62,86,83,102,-108,-121,54,-64,5,-107,49,-96,15,-73,-117,-30,123,19,80,57,-122,-86,-59,-74,-70,125,61,80,-10,69,-58,80,107,123,-27,104,87,-124,-22,85,-20,-91,80,85,-19,70}) +
                    StrVault.d(57939, new byte[]{62,116,93,90,97,-68,62,-97,16,36,-103,125,110,-74,44,-5,77,108,84,36,24,-112,73,59,-99,42,-41,-115,17,-75,35,-125,6,3,-123,-80,79,-105,30,82,96,-115,51,127,-20,75,101,23,-25,36,-127,-59}) +
                    StrVault.d(3522, new byte[]{-32,-6,1,57,-15,16,-102,87,-60,-119,106,-76,-80,13,21,123,119,-41,39,102,49,-1,26,86,119,101,10,-38,58,51,78,-49,65,-92,-20,50,99,-9,31,-55,-16,-103,-53,-63,126,65,43,-96,-25}) +
                    StrVault.d(7105, new byte[]{5,81,27,-55,121,17,61,23,3,-113,64,91,-56,-34,72,-32,-50,90,6,-121,22,65,105,107,-94,97,115,-92,-120,-68,90,-85,-126,-123,81,77,-109,118,-6,103,27,-105,-93,-49,108,96,106,-102,40,-50,22,23,95}) +
                    StrVault.d(10688, new byte[]{-49,83,32,97,-97,72,-122,-127,109,-25,15,117,66,-60,-37,-94,17,-18,55,81,-78,-20,-105,71,-26,-109,75,-83,-48,-119,-62,113,-86,-83,115,126,117,-22,-26,85,-3,-113,-28,-40,101,34,-86,127,-10}) +
                    StrVault.d(14271, new byte[]{-54,-1,85,-77,-103,-105,-65,76,-73,56,-53,-93,119,-64,88,110,-30,84,-35,-89,-57,46,47,-114,-123,19,0,37,-124,-20,-75,75,41,-108,-119,79,4,91,-112,-118,-15,-103,69,-100,103,37,95,11,-61,4,-53,-11,-120,-122})
            );
        } else {
            execShizukuCommand(
                    StrVault.d(17854, new byte[]{9,-62,43,-89,24,-105,-37,46,70,87,-117,-84,77,120,117,-10,-96,-122,-16,103,-103,12,43,75,-16,-48,34,-101,-21,109,-29,29,60,86,73}) +
                    StrVault.d(21437, new byte[]{-45,-103,-111,119,118,-115,41,-75,-7,100,-42,-122,58,-73,89,-112,-59,16,40,22,-70,-115,105,-114,-49,1,-119,112,16,-108,-77,91,39,-117,-54,72,-68,-30,-52,85,-45,-84,21,-7,-112,18}) +
                    StrVault.d(25020, new byte[]{-52,16,-109,24,24,68,86,-71,-24,93,-63,0,-32,-109,73,27,-57,90,41,-22,-93,69,20,26,-116,-9,5,-63,56,109,-101,121,70,-52,-30,-88,-106,-95,-72,-23,23,-103,-21,127,90,-46,59}) +
                    StrVault.d(28603, new byte[]{99,-18,104,-24,-27,-73,60,-123,114,108,-99,-74,124,85,-49,1,63,72,-122,24,107,-30,-28,40,25,-12,84,-128,-83,26,-71,-53,20,57,-86,-42,51,76,-115,3,-37,-94,17,96,31,-34}) +
                    StrVault.d(32186, new byte[]{112,-37,124,-102,109,-59,-113,-127,55,1,106,76,51,51,69,26,17,46,-40,5,-75,44,-90,27,-76,60,-28,-25,-113,50,-8,13,68,75,-49,-48,86,122,-61,-60,45,5,-34,-112,-1,-55,7,-28}) +
                    StrVault.d(35769, new byte[]{117,32,116,-20,69,118,26,-38,64,-74,-17,70,93,-111,95,-118,-100,68,50,77,53,-106,-90,-13,-33,124,-84,108,73,86,-22,83,71,-26,-32,-5,86,-16,-127,106,-51,-7,3,-70,22,122,105,-102,-79,-103,-66,-23}) +
                    StrVault.d(39352, new byte[]{-17,121,8,2,5,22,-95,91,-84,-66,-96,-120,84,-61,49,49,19,-58,-88,100,6,25,107,2,104,122,-89,-110,72,77,-27,-7,-41,52,-78,28,81,54,99,-52,26,101,-74,46,-62,-38,-110,125,76}) +
                    StrVault.d(42935, new byte[]{-55,-31,96,50,-13,-52,2,53,21,-125,29,-125,60,-74,-80,-76,-64,-76,-28,-55,-122,110,-76,-55,115,-114,68,5,78,102,18,-87,-42,116,5,119,-107,87,106,-42,90,-70,22,-23}) +
                    StrVault.d(46518, new byte[]{-113,-96,60,-55,81,70,113,116,-44,-26,-90,-103,-126,-85,43,82,11,42,-75,29,-102,85,-74,-45,39,15,-97,118,79,68,67,-72,-75,-69,98,95,-36,-58,-60,-79,-57,-32,-58,-77}) +
                    StrVault.d(50101, new byte[]{-30,-81,-60,37,11,-55,92,47,87,48,-73,35,-67,75,13,20,84,-99,-48,112,-26,111,81,109,7,-27,-18,-71,51,-106,69,97,-39,81,10,-5,-32,37,83,49,-51,24,34,-123,-96,-2,-19,-36,116,23,-19,-118})
            );
        }
    }

    public static void setVulkanGpuTurbo(boolean enabled) {
        if (enabled) {
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return;
            applyUltimateSystemTweaks();
        } else {
            if (!OemBlurryGraphicsLib.isAnyVulkanGfxModActive(appContext)) {
                execShizukuCommand(StrVault.d(53684, new byte[]{77,-11,-16,17,22,32,-19,-22,-19,92,116,16,3,53,-25,73,102,-49,-50,20,76,-114,7,-68,-15,-27,9,99,-47,68,-61,-26,18,53,-60,45,-123,-65,-120,-2,-74,-68,-55}));
            }
        }
    }

    public static void setNetPingStabilizer(boolean enabled) {
        if (enabled) {
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return;
            execShizukuCommand(StrVault.d(57267, new byte[]{34,-72,-24,-125,-101,35,1,116,-104,76,51,93,100,-125,60,-124,-87,80,39,61,116,-99,-31,-122,-126,92,-110,63,-32,-40,94,-16,-36,-2,59,-123,-96,74,27,87,-56,-104,-72,-19,23,-12,47,-18,-46}));
        } else {
            execShizukuCommand(StrVault.d(60850, new byte[]{17,41,28,-61,79,22,58,117,-47,20,56,84,-71,-10,41,111,-77,-65,56,-25,27,63,-120,-102,98,-72,61,12,-22,-85,-9,8,15,87,81,126,-109,70,38,65,-80,73,-20,-42,0,124,-16,83,121}));
        }
    }

    public static void setTouchSamplingBoost(boolean enabled, int hz) {
        if (enabled) {
            int safePoll = Math.max(OemTouchRateLib.TARGET_POLL_HZ, Math.min(480, hz <= 0 ? 240 : hz));
            execShizukuCommand(OemTouchRateLib.buildForce240HzShellCmd(safePoll));
        }
    }

    public static void setHzThermalGuard(boolean enabled) {
        if (enabled && (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext))) return;
        if (!ShizukuManager.isPermissionGranted()) return;
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.THERMAL_KEYS);
                    ShizukuManager.execCommand(OemThermalCoolingLib.buildAntiOverheatCmd(true));
                } else {
                    String exact = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.THERMAL_KEYS);
                    String baseOff = OemThermalCoolingLib.buildAntiOverheatCmd(false);
                    ShizukuManager.execCommand(baseOff + StrVault.m(248569907, new byte[]{43}) + exact);
                }
            } catch (Throwable ignored) {}
        });
    }

    public static float getBatteryTempCelsius() {
        return OemThermalCoolingLib.readBatteryTempC(appContext);
    }

    public static void enableWideHitboxQuantization(boolean enable) {
        if (enable) {
            execShizukuCommand(
                    StrVault.d(6433, new byte[]{-120,49,90,-102,99,-18,-118,-27,52,-126,-116,-105,98,109,-59,58,-112,72,3,-87,65,61,116,11,-23,-100,-45,-60,118,-51,14,28,-72,57,60,35,117,18,119,-94,70,33,94,-90,27,23,14}) +
                    StrVault.d(10016, new byte[]{119,27,62,-83,63,-69,89,-71,5,-90,-73,91,46,-32,37,125,-59,-53,75,57,9,-97,-57,67,61,52,124,-87,117,-100,-20,-87,51,-62,-53,-70,-59,-62,98,115,-53,-87,-41,65,58,-124,71,-100,113,91,-108,-43,-20,-89,-87,61,100,11})
            );
        } else {
            execShizukuCommand(
                    StrVault.d(13599, new byte[]{108,14,-54,-8,-126,-124,-35,21,21,26,-57,79,-35,21,75,66,-11,107,-73,22,-3,-44,-27,-20,-53,-10,99,-65,-78,-111,69,-127,101,-35,23}) +
                    StrVault.d(17182, new byte[]{7,-37,62,63,48,-120,-101,124,-92,103,-116,43,121,-35,-100,52,22,-69,-11,74,86,-42,0,-112,-91,101,-117,114,-65,117,44,55,0,-110,-39,-61,7,-63,-14,-74,30,25,21,-126,-2,84}) +
                    StrVault.d(20765, new byte[]{-14,-120,98,55,22,99,-66,-126,15,-111,85,87,102,117,-58,-86,59,47,74,94,-119,-105,-12,28,56,-83,-28,77,90,62,43,39,115,30,-38,104,15,4,-62,51,64,-54,-28,-83,-61,-58})
            );
        }
    }

    public static void setAutoGameDpi(boolean enabled, int dpi) {
        if (enabled) {
            int safeDpi = Math.max(240, Math.min(640, dpi > 0 ? dpi : 420));
            execShizukuCommand(StrVault.d(24348, new byte[]{-86,84,90,79,68,-3,-55,37,86,9,-49}) + safeDpi + StrVault.m(1541306691, new byte[]{-30}));
        } else {
            execShizukuCommand(StrVault.d(27931, new byte[]{70,-127,65,-11,-47,-26,93,24,88,29,101,96,-112,15,-48,3,-39}));
        }
    }

    public static void applyShooterOptimizer(int fpsLock, int gpuBoost, int frameTime, int edgeSens, int multiTouch, int netBuffer, int thermalLim) {
        int targetHz = snapFpsToSystemTier(fpsLock <= 0 ? getMaxSupportedFpsTier() : fpsLock);
        int safeNet = Math.max(10, Math.min(120, netBuffer));
        applyGameFpsLock(targetHz);
        String cmd = OemTouchRateLib.buildForce240HzShellCmd(OemTouchRateLib.TARGET_POLL_HZ) +
                String.format(Locale.US, StrVault.d(31514, new byte[]{38,80,59,13,69,27,114,-121,21,-4,51,48,-49,37,6,84,-49,23,15,-75,88,-89,61,-109,125,-24,114,11,38,4,80,91,59,22,-117,122,12,28,-8,-30,56,-38,118,30,29,-121,92,6,0,-49,-65,52,-75,11,29,14,103,85,55,-12,17}), safeNet);
        execShizukuCommand(cmd);
    }


    private static final Object GFX_MOD_LOCK = new Object();
    private static volatile String lastBlurryApplyError = "";
    private static volatile String lastBlurryApplyMethod = "";

    public static String getLastBlurryApplyError() { return lastBlurryApplyError; }
    public static String getLastBlurryApplyMethod() { return lastBlurryApplyMethod; }

    private static String applyProportionalRenderDownscaleSync(int scalePct) {
        if (appContext == null || scalePct >= 100) return "";
        if (!OemBlurryGraphicsLib.isWmDownscaleActive(appContext)
                && DisplayStretchGuard.isStretchMarkedActive(appContext)
                && DisplayStretchGuard.hasActiveOverrideOnDevice()) {
            return "";
        }
        try {
            int[] phys = OemDisplayStretchLib.queryTruePhysicalSize();
            if (phys == null || phys[0] < 480 || phys[1] < 480) return "";
            float sc = Math.max(40, Math.min(95, scalePct)) / 100.0f;
            int outW = Math.max(280, Math.round(phys[0] * sc));
            int outH = Math.max(280, Math.round(phys[1] * sc));
            outW -= (outW & 1);
            outH -= (outH & 1);
            SharedPreferences dpiPrefs = appContext.getSharedPreferences(StrVault.d(3297, new byte[]{-65,38,-115,-15,107,22,-55,-28,-109,91,81,113,126,104}), Context.MODE_PRIVATE);
            int savedOverrideDpi = dpiPrefs.getInt(StrVault.d(10883, new byte[]{-98,73,-22,-76,-114,-108,-87,-116,8,-33,-123,123,-45,83,-81,-32,-11,64,28,16,-118}), -1);
            if (!dpiPrefs.getBoolean(StrVault.d(7090, new byte[]{-124,24,-93,-98,-124,-31,-28,94,-96,5,-50,-10,-57,-77,18,53,-93,38,18,-18,86,84,10}), false)) {
                savedOverrideDpi = OemDisplayStretchLib.queryCurrentOverrideDensity();
                dpiPrefs.edit()
                        .putBoolean(StrVault.d(7090, new byte[]{-124,24,-93,-98,-124,-31,-28,94,-96,5,-50,-10,-57,-77,18,53,-93,38,18,-18,86,84,10}), true)
                        .putInt(StrVault.d(10883, new byte[]{-98,73,-22,-76,-114,-108,-87,-116,8,-33,-123,123,-45,83,-81,-32,-11,64,28,16,-118}), savedOverrideDpi)
                        .apply();
            }
            boolean applied = OemDisplayStretchLib.applyUniversalWmSize(outW, outH);
            if (applied) {
                int baseDpi = (savedOverrideDpi >= 120) ? savedOverrideDpi : OemDisplayStretchLib.queryTruePhysicalDensity();
                if (baseDpi < 120) baseDpi = getNativeDensityDpi();
                int targetDpi = Math.max(120, Math.round(baseDpi * sc));
                OemDisplayStretchLib.applyUniversalWmDensity(targetDpi);
                OemBlurryGraphicsLib.setWmDownscaleActive(appContext, true);
                return outW + StrVault.k(1007455582, 349442765, new byte[]{88}) + outH;
            }
            return "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void restorePreDownscaleDensityIfSaved() {
        if (appContext == null) return;
        try {
            SharedPreferences dpiPrefs = appContext.getSharedPreferences(StrVault.d(3297, new byte[]{-65,38,-115,-15,107,22,-55,-28,-109,91,81,113,126,104}), Context.MODE_PRIVATE);
            if (!dpiPrefs.getBoolean(StrVault.d(7090, new byte[]{-124,24,-93,-98,-124,-31,-28,94,-96,5,-50,-10,-57,-77,18,53,-93,38,18,-18,86,84,10}), false)) return;
            int prevOverride = dpiPrefs.getInt(StrVault.d(10883, new byte[]{-98,73,-22,-76,-114,-108,-87,-116,8,-33,-123,123,-45,83,-81,-32,-11,64,28,16,-118}), 0);
            if (prevOverride >= 120 && prevOverride <= 960) {
                OemDisplayStretchLib.applyUniversalWmDensity(prevOverride);
            } else {
                OemDisplayStretchLib.resetWmDensity();
            }
            dpiPrefs.edit()
                    .putBoolean(StrVault.d(7090, new byte[]{-124,24,-93,-98,-124,-31,-28,94,-96,5,-50,-10,-57,-77,18,53,-93,38,18,-18,86,84,10}), false)
                    .remove(StrVault.d(10883, new byte[]{-98,73,-22,-76,-114,-108,-87,-116,8,-33,-123,123,-45,83,-81,-32,-11,64,28,16,-118}))
                    .apply();
        } catch (Throwable ignored) {}
    }

    private static void clearGfxWmDownscaleIfNeeded() {
        if (appContext != null && OemBlurryGraphicsLib.isWmDownscaleActive(appContext)) {
            if (!DisplayStretchGuard.isStretchMarkedActive(appContext)) {
                DisplayStretchGuard.executeHardResetNow(appContext);
            }
            restorePreDownscaleDensityIfSaved();
            OemBlurryGraphicsLib.setWmDownscaleActive(appContext, false);
        }
    }

    public static String probeGraphicsSupportSummary() {
        return DeviceCapabilityProbeLib.probe(appContext, true).summaryLine;
    }

    public static String getDeviceCapabilitiesJson(boolean forceRefresh) {
        int[] tiers = getAvailableFpsTiers();
        int cnt = (tiers != null) ? tiers.length : 1;
        return DeviceCapabilityProbeLib.toJson(appContext, cnt, forceRefresh);
    }

    public static boolean isStretchSupportedNow() {
        return DeviceCapabilityProbeLib.probe(appContext, false).wmSizeAvailable;
    }

    public static String getStretchUnavailableReason() {
        return DeviceCapabilityProbeLib.probe(appContext, false).wmReason;
    }

    public static boolean isUniversalGfxDownscaleEnabled() {
        return OemBlurryGraphicsLib.isUniversalDownscaleFallbackEnabled(appContext);
    }

    public static void setUniversalGfxDownscaleEnabled(boolean enabled) {
        OemBlurryGraphicsLib.setUniversalDownscaleFallbackEnabled(appContext, enabled);
        if (!enabled) {
            synchronized (GFX_MOD_LOCK) {
                clearGfxWmDownscaleIfNeeded();
            }
        }
    }

    private static String runGraphicsShellSync(String cmd) {
        String out = ShizukuManager.execCommandOutput(cmd);
        if (out != null && (out.contains(StrVault.d(45589, new byte[]{-128,87,119,-86,78,59,-42,-114,-1})) || out.contains(StrVault.d(49220, new byte[]{33,28,25,103,32,111,-54,-63,-105,-84})))) {
            return out;
        }
        ShizukuExecutor.CommandResult direct = ShizukuManager.execDirectWithOutput(cmd);
        if (direct != null && direct.output != null && !direct.output.isEmpty()) {
            return direct.output;
        }
        return out == null ? "" : out;
    }

    public static boolean applyBlurryGraphics(boolean enable, int lodLevel, int renderScalePct) {
        return applyBlurryGraphics(enable, lodLevel, renderScalePct, OemBlurryGraphicsLib.isPlasticineMode(appContext));
    }

    public static boolean applyBlurryGraphics(boolean enable, int lodLevel, int renderScalePct, boolean plasticineMode) {
        if (appContext == null) return false;
        if (enable) {
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) {
                return false;
            }
        }
        if (!ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(appContext);
            if (!ShizukuManager.isPermissionGranted()) return false;
        }
        final int safeLevel = Math.max(1, Math.min(4, lodLevel));
        final int safeScale = Math.max(40, Math.min(100, renderScalePct));
        synchronized (GFX_MOD_LOCK) {
            try {
                boolean blackSkyOn = OemBlackSkyLib.isBlackSkyActive(appContext);
                if (enable) {
                    lastBlurryApplyError = "";
                    lastBlurryApplyMethod = "";
                    DeviceCapabilityProbeLib.Capabilities caps = DeviceCapabilityProbeLib.probe(appContext, false);
                    boolean angleEnsured = caps.angleAvailable;
                    if (!angleEnsured && caps.globalSettingsWrite) {
                        if (OemGraphicsDriverLib.ensureAngleDriverReady(appContext)) {
                            angleEnsured = true;
                            caps = DeviceCapabilityProbeLib.probe(appContext, true);
                        }
                    }
                    boolean univOn = OemBlurryGraphicsLib.isUniversalDownscaleFallbackEnabled(appContext);
                    if (!caps.canApplyBlurry(safeScale, univOn)) {
                        lastBlurryApplyError = caps.blurryUnavailableReason(safeScale, univOn);
                        SafeDiagLogger.logAction(StrVault.m(1542384721, new byte[]{-57,-59,66}), StrVault.x(41433, new byte[]{43,-11,80,-46,-65,-86,110,83,-93,72,-43}, new byte[]{6,-42,116,-21,-70,119,72,-86,-10,-15,60}) + lastBlurryApplyError);
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, StrVault.d(34005, new byte[]{-44,90,-105,73,38,-53,35,-63,-120,81,110,-42,-117}));
                        return false;
                    }
                    // v265 Auto-Potato Downscale: on stock ROMs without system ANGLE & ro.debuggable=0,
                    // user org.chromium.angle is ignored by Android 12, so automatically engage real GameMode/WM downscale!
                    int effectiveScale = safeScale;
                    boolean autoDownscaled = false;
                    if (!caps.vulkanLayerAvailable && !caps.angleAvailable && effectiveScale >= 100) {
                        if (plasticineMode) {
                            switch (safeLevel) {
                                case 1:  effectiveScale = 80; break;
                                case 2:  effectiveScale = 70; break;
                                case 3:  effectiveScale = 60; break;
                                default: effectiveScale = 50; break;
                            }
                        } else {
                            switch (safeLevel) {
                                case 1:  effectiveScale = 75; break;
                                case 2:  effectiveScale = 60; break;
                                case 3:  effectiveScale = 50; break;
                                default: effectiveScale = 40; break;
                            }
                        }
                        autoDownscaled = true;
                    }

                    String cmd = OemBlurryGraphicsLib.buildCombinedApplyCmd(appContext, true, safeLevel, effectiveScale, blackSkyOn, plasticineMode);
                    String out = runGraphicsShellSync(cmd);
                    boolean ok = out.contains(StrVault.d(57104, new byte[]{-21,10,102,30,-83,91,-5,7,111}));
                    if (!ok) {
                        lastBlurryApplyError = StrVault.d(2749, new byte[]{-86,15,-119,-82,61,121,108,43,-50,70,70,118,-52,78,-128,61,37,-92,54,81,-37,-57,-82,-57,-56,58,-11,37,-52,53,54,-55,6,-9,-10,0,81,-96,-85,-119,74,24,13,123,116,116,55,-112,-106,30,-25,14,-93,54,56,10,-103,-49,67,54,-106,3,52,127,54,-29,103,47,-91,15,36,110,-26,1,-119,-26,-37,-89,83,-41,-16,-89,-77,61,-64,120,25,-75,121,51,40,98,-101,72,-95,74,-99,75,76,78,-18,95,-61,123,-56,-93,-113});
                        SafeDiagLogger.logAction(StrVault.m(622527874, new byte[]{-38,-98,-117}), StrVault.k(1771074273, 732226533, new byte[]{-53,-65,10,39,-23,-76,35,-19,-64,-86,15,125,-90,125,74,33,113,-27,-8,61,92,-69,48,103,-34,-106,-69,114,-9,-41,110,63,19,-123,-46,105,15,93,90,7,-78}));
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, StrVault.x(28614, new byte[]{-6,-25,59,9,92}, new byte[]{84,-110,-19,26,40}));
                        return false;
                    }
                    boolean vkWorked = caps.vulkanLayerAvailable;
                    // Honest ANGLE gate: M1 (system ANGLE) works everywhere; M2 (user APK) only works when ro.debuggable=1!
                    boolean angleWorked = out.contains(StrVault.d(40648, new byte[]{-86,112,-84,-103,-59,78,-103,-65,-115,14,-37,-107,97,-88,-62,-76,-96,80,18})) || (vkWorked && out.contains(StrVault.x(31215, new byte[]{-69,42,-9,-54,1,56,-41,31,3}, new byte[]{90,8,-125,58,45,84,82,81,55,95})));
                    boolean gmWorked = (effectiveScale < 100) && out.contains(StrVault.d(60654, new byte[]{76,-33,33,-99,90,-14,-114,-111,-71,24,71,-3,-68,53,-35}));
                    String wmRes = "";

                    if (effectiveScale < 100 && !gmWorked) {
                        DeviceCapabilityProbeLib.markGameModeRejected();
                        if (univOn || autoDownscaled || caps.wmSizeAvailable) {
                            wmRes = applyProportionalRenderDownscaleSync(effectiveScale);
                        } else {
                            clearGfxWmDownscaleIfNeeded();
                        }
                    } else {
                        clearGfxWmDownscaleIfNeeded();
                    }
                    boolean wmWorked = !wmRes.isEmpty();

                    // STRICT TRUTH GATE: never pretend Plasticine/Potato worked if neither Vulkan LOD nor real Downscale applied!
                    if (!vkWorked && !angleWorked && !gmWorked && !wmWorked) {
                        try {
                            clearGfxWmDownscaleIfNeeded();
                            runGraphicsShellSync(OemBlurryGraphicsLib.buildDisableCmd(appContext));
                        } catch (Throwable ignored) {}
                        if (safeScale < 100 && caps.wmSizeAvailable && !univOn) {
                            lastBlurryApplyError = StrVault.d(64387, new byte[]{29,59,-7,6,-35,94,74,-47,34,-119,97,-20,-99,111,48,3,103,60,127,32,-86,0,-46,26,-50,-35,120,74,105,86,16,-44,42,-123,101,-91,-26,-112,104,16,40,74,-63,49,31,-58,92,-74,81}) + safeScale + StrVault.d(2584, new byte[]{59,-72,-123,-95,-88,64,-108,-50,-2,-28,40,-116,-122,5,-9,-46,43,-67,23,110,86,43,23,-104,-15,90,61,115,46,-97,-8,114,-41,-32,46,-30,46,46,-3,84,13,48,-114,80,80,-2,77,7,-121,-96,35,-56,-43,-48,-96,32,3,-49,24,-23,-21,80,42,-92,-7,-40,-50,123,-30,-4,-64,103,-42,39,-67,-81,-115,86,122,120,-12,-62,-118,-44,127,-27,-35,11,81,-85,65,-126,-108,111,19,-99,-25,-117,80,-47,-48,121,62,102,-38,-42,-53,-89,117,98,19,122,-32,95,11,-118,39,-93,-47,23,101,77,-103});
                        } else if (safeScale >= 100) {
                            lastBlurryApplyError = StrVault.d(37462, new byte[]{99,-112,101,-16,107,-26,-78,-80,19,79,-108,-117,86,-126,125,-67,-46,-72,-115,46,67,-28,-11,-116,13,-55,76,52,-83,-76,114,107,95,-126,-117,-35,127,-63,-124,121,94,-82,-38,11,66,16,-37,-90,42,90,-38,106,-126,-117,0,-16,-73,-123,1,-17,-38,82,-67,-17,-128,-26,-123,29,-126,-39,-46,16,-80,7,-29,5,85,74,102,32,49,-9,-2,-110,87,-20,42,-63,99,115,-70,-102,85,-85,39,-76,84,-107,7,92,-69,-16,3,97,96,-97,-104,49,-73,14,-50,-81,-24,-34,88,-76,111,30,-62,-37,-117,-53,-49,-62,-22,81,124,13,11,89,25,-21,6,-51,9,17,9,-77,85,-47,67,-45,-4,-22,31,-69,-101,-95,-23,68,-115,80,48,42,-22,35,8,-16,103,72,81,-46,-90,93,85,61,38,114,-36,100,117,91,-4,14});
                        } else {
                            lastBlurryApplyError = StrVault.d(10050, new byte[]{-46,39,-75,71,-112,24,-107,31,-106,-31,-66,-65,97,-30,105,50,32,-47,116,-18,24,24,126,60,-74,-28,16,-84,-15,92,-49,4,-77,11,-7,-50,-30,23,89,-124,-93,-26,-49,122,-6,-10,-10,-16,-75,-101,19,-48,99,42,88,-116,42,100,17,9,0,-72,-36,55,80,-83,65,103,26,-108,26,-55,1,79,-45,-119,-75,-108,25,89,-100,105,-115,-26,86,-31,94,29,-110,2,-95,46,85,49,15,-7,29,95,61,-62,55,101,-31,116,-1,127,-117,-39,114,-120,4,19,97,72,-1,-28,60,-12,108,-55,-11,17,-99,56,44,-67,-75,-58,1,51,-19,-26,91});
                        }
                        SafeDiagLogger.logAction(StrVault.x(62657, new byte[]{68,38,-54}), StrVault.d(34835, new byte[]{-8,-105,69,96,83,9,-75,110,-50,-48,36,-86,80,5,-56,58,64,126,-78}) + vkWorked + StrVault.x(32857, new byte[]{-47,-12,-103}, new byte[]{12,97,32,-116}) + angleWorked + StrVault.d(28608, new byte[]{106,-61,-13,54}) + gmWorked + StrVault.x(27187, new byte[]{-111,-58}, new byte[]{40,73}) + wmWorked + StrVault.d(18365, new byte[]{-28,93,103,-71,94}) + lastBlurryApplyError);
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, StrVault.m(2009845765, new byte[]{77,-116,-70,-59,2,7,-82,-35,108,-31,47,55,-4,-5,101}));
                        return false;
                    }

                    StringBuilder mLbl = new StringBuilder();
                    if (vkWorked) mLbl.append(StrVault.x(36261, new byte[]{127,-92,77,-25,44}, new byte[]{-15,-16,-106,19,-43}));
                    if (angleWorked) { if (mLbl.length() > 0) mLbl.append(StrVault.m(1239221185, new byte[]{111,107,-18})); mLbl.append(StrVault.k(677847482, 1252040008, new byte[]{58,-98,113,1,-23})); }
                    if (gmWorked) { if (mLbl.length() > 0) mLbl.append(StrVault.m(88741493, new byte[]{-122,74,88})); mLbl.append(StrVault.m(376650733, new byte[]{105,15,-87,126,43,41,-71,67,51})).append(effectiveScale).append(autoDownscaled ? StrVault.x(39068, new byte[]{-14,-2,97,88,-75}, new byte[]{51,-44,108,58,92}) : "%"); }
                    if (wmWorked) { if (mLbl.length() > 0) mLbl.append(StrVault.m(1476989682, new byte[]{-105,100,-97})); mLbl.append(StrVault.d(13783, new byte[]{8,60,-109,-19,-20,-33,-109,91,94,-124,-2,-73,-21,-57,-10,-15,22,118,-105})).append(effectiveScale).append(autoDownscaled ? StrVault.d(33642, new byte[]{-92,-65,22,-77,-119,-85,-99,36,-25,-86,23,-3,-70,70,-29}) : StrVault.k(184715522, 1324811788, new byte[]{96,-34,116,44,-118,50})).append(wmRes); }
                    lastBlurryApplyMethod = mLbl.toString();

                    OemBlurryGraphicsLib.persistState(appContext, true, safeLevel, safeScale, plasticineMode);
                    OemUninstallCleanupGuardLib.armWatchdogAsync(appContext);
                    SafeDiagLogger.logAction(StrVault.k(830614148, 1062090016, new byte[]{-58,8,-128}), StrVault.k(1634944637, 675433715, new byte[]{46,35,-117,60,108,-82,22,118,-96,86,-116,-122}) + (plasticineMode ? StrVault.k(159130725, 1516514612, new byte[]{107,-53,-7,23,-73,71,0,-64,-45,62}) : StrVault.k(1454718445, 72368807, new byte[]{94,-46,-89,-35,-70,69})) + StrVault.x(54629, new byte[]{101,3}, new byte[]{-24,-125,-68}) + safeLevel + StrVault.k(645115028, 156709545, new byte[]{87,-74,-28,-118,32,-10,-2,-123,37,30}) + safeScale + StrVault.m(1378053434, new byte[]{-35,13,51,83,-52,69,94,-119,-8,-8,-48}) + effectiveScale + StrVault.d(36846, new byte[]{-45,-61,22,13,0,-66,-110,109,-64}) + lastBlurryApplyMethod + StrVault.k(1550816278, 2037016682, new byte[]{80,-79,105,95,73,90,80,-107}));
                    OemGraphicsDriverLib.diagnosePotatoStatus(appContext, plasticineMode ? StrVault.k(1601929343, 1951689476, new byte[]{31,43,100,-7,-123,127,34,0,26,69,-102,-84,-2}) : StrVault.d(5535, new byte[]{-40,28,-8,-74,-91,8,-90,-23,-75}));
                    return true;
                } else if (blackSkyOn) {
                    clearGfxWmDownscaleIfNeeded();
                    String cmd = OemBlurryGraphicsLib.buildCombinedApplyCmd(appContext, false, safeLevel, 100, true, plasticineMode);
                    String out = runGraphicsShellSync(cmd);
                    boolean ok = out.contains(StrVault.d(52328, new byte[]{85,60,-60,58,-92,-116,123,2,-67}));
                    if (ok) {
                        OemBlurryGraphicsLib.persistState(appContext, false, safeLevel, 100, plasticineMode);
                    }
                    return ok;
                } else {
                    clearGfxWmDownscaleIfNeeded();
                    OemSettingsSnapshotLib.clearKeys(appContext, OemBlurryGraphicsLib.BLURRY_KEYS);
                    String baseOff = OemBlurryGraphicsLib.buildDisableCmd(appContext);
                    String out = runGraphicsShellSync(baseOff);
                    boolean ok = out.contains(StrVault.d(55965, new byte[]{40,102,60,-69,-47,94,-101,-80,14,-44}));
                    if (ok) {
                        OemBlurryGraphicsLib.persistState(appContext, false, safeLevel, 100, plasticineMode);
                        OemBlackSkyLib.persistState(appContext, false);
                        OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, sEngineEnabled.get());
                    }
                    return ok;
                }
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    public static boolean applyBlackSky(boolean enable) {
        if (appContext == null) return false;
        if (enable) {
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) {
                return false;
            }
        }
        if (!ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(appContext);
            if (!ShizukuManager.isPermissionGranted()) return false;
        }
        synchronized (GFX_MOD_LOCK) {
            try {
                boolean blurryOn = OemBlurryGraphicsLib.isBlurryGraphicsActive(appContext);
                int savedLvl = OemBlurryGraphicsLib.getSavedLodLevel(appContext);
                int savedScale = OemBlurryGraphicsLib.getSavedRenderScale(appContext);
                boolean plast = OemBlurryGraphicsLib.isPlasticineMode(appContext);
                if (enable) {
                    DeviceCapabilityProbeLib.Capabilities caps = DeviceCapabilityProbeLib.probe(appContext, false);
                    if (!caps.angleAvailable && caps.globalSettingsWrite) {
                        if (OemGraphicsDriverLib.ensureAngleDriverReady(appContext)) {
                            caps = DeviceCapabilityProbeLib.probe(appContext, true);
                        }
                    }
                    if (!caps.blackSkyAvailable) {
                        SafeDiagLogger.logAction(StrVault.d(50423, new byte[]{-2,87,-119,-101,120,57,125,-34}), StrVault.d(16575, new byte[]{42,59,49,33,81,104,-60,13,86}) + caps.blackSkyReason);
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, StrVault.k(1248750468, 977945963, new byte[]{37,105,56,31,118,-69,114,-76,-123,70,41,-87,32,-69,-88,-77}));
                        return false;
                    }
                }
                if (enable || blurryOn) {
                    String cmd = OemBlurryGraphicsLib.buildCombinedApplyCmd(appContext, blurryOn, savedLvl, savedScale, enable, plast);
                    String out = runGraphicsShellSync(cmd);
                    boolean ok = out.contains(StrVault.d(63744, new byte[]{47,-76,-33,-93,35,96,7,-69,-31}));
                    if (ok) {
                        OemBlackSkyLib.persistState(appContext, enable);
                        if (enable) OemUninstallCleanupGuardLib.armWatchdogAsync(appContext);
                        SafeDiagLogger.logAction(StrVault.x(9224, new byte[]{53,96,13,-9}, new byte[]{34,18,-116,-22}), StrVault.x(63263, new byte[]{-124,113,-33,79,-62,-102,-104}, new byte[]{-88,-93,-74,-20,-7,109,102}) + enable + StrVault.m(428172391, new byte[]{3,-85,-30,92,126,-26,-60,56}));
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, enable ? StrVault.x(8810, new byte[]{7,-77,-89,74,-113}, new byte[]{48,79,75,77,-37,125}) : StrVault.k(859475223, 1477219260, new byte[]{71,111,84,28,-78,4,-64,-85,-75,-113,43,-114}));
                    } else {
                        SafeDiagLogger.logAction(StrVault.d(40162, new byte[]{-83,-33,-90,-7,12,63,-34,-30}), StrVault.m(265121668, new byte[]{110,116,-115,33,-121,-39,-94,59,71,-67,123,10,-37,36}) + enable + StrVault.m(188513627, new byte[]{118,34,66,58,-119,117,119,-91,10}));
                        OemGraphicsDriverLib.diagnosePotatoStatus(appContext, StrVault.m(949152934, new byte[]{-7,-104,-80,31,-79,-39,95,-24,-17,40,-18,19,71}));
                    }
                    return ok;
                } else {
                    // Full guaranteed stock wipe
                    OemSettingsSnapshotLib.clearKeys(appContext, OemBlurryGraphicsLib.BLURRY_KEYS);
                    String baseOff = OemBlurryGraphicsLib.buildDisableCmd(appContext);
                    String out = runGraphicsShellSync(baseOff);
                    boolean ok = out.contains(StrVault.d(1839, new byte[]{76,69,56,-29,-12,19,-72,17,-4,72}));
                    if (ok) {
                        OemBlurryGraphicsLib.persistState(appContext, false, savedLvl, 100, plast);
                        OemBlackSkyLib.persistState(appContext, false);
                        OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, sEngineEnabled.get());
                    }
                    return ok;
                }
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    /**
     * Atomic Stock Reset (used by "Сток" button): turns OFF BOTH Blurry/Plasticine AND Black Sky,
     * wipes ANGLE, Vulkan layers, Game Mode downscale, GPU overrides, and restarts game cleanly.
     */
    public static boolean resetAllGraphicsToStock() {
        if (appContext == null) return false;
        if (!ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(appContext);
            if (!ShizukuManager.isPermissionGranted()) return false;
        }
        synchronized (GFX_MOD_LOCK) {
            try {
                int savedLvl = OemBlurryGraphicsLib.getSavedLodLevel(appContext);
                boolean plast = OemBlurryGraphicsLib.isPlasticineMode(appContext);
                clearGfxWmDownscaleIfNeeded();
                OemSettingsSnapshotLib.clearKeys(appContext, OemBlurryGraphicsLib.BLURRY_KEYS);
                String baseOff = OemBlurryGraphicsLib.buildDisableCmd(appContext);
                String out = runGraphicsShellSync(baseOff);
                boolean ok = out.contains(StrVault.d(59602, new byte[]{-29,-84,-63,11,97,-88,-52,82,-71,-82}));
                if (ok) {
                    OemBlurryGraphicsLib.persistState(appContext, false, savedLvl, 100, plast);
                    OemBlackSkyLib.persistState(appContext, false);
                    OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, sEngineEnabled.get());
                }
                return ok;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    public static boolean isPlasticineMode() {
        return OemBlurryGraphicsLib.isPlasticineMode(appContext);
    }

    public static boolean isBlurryGraphicsActive() {
        return OemBlurryGraphicsLib.isBlurryGraphicsActive(appContext);
    }

    public static int getBlurryGraphicsLodLevel() {
        return OemBlurryGraphicsLib.getSavedLodLevel(appContext);
    }

    public static int getBlurryGraphicsRenderScale() {
        return OemBlurryGraphicsLib.getSavedRenderScale(appContext);
    }

    public static boolean isBlackSkyActive() {
        return OemBlackSkyLib.isBlackSkyActive(appContext);
    }

    public static String getBlurryTargetPackage() {
        return OemBlurryGraphicsLib.getSavedTargetPackage(appContext);
    }

    public static String getBlurryTargetLabel() {
        return OemBlurryGraphicsLib.getSavedTargetLabel(appContext);
    }

    public static void setBlurryTargetPackage(String pkg, String label) {
        if (appContext == null) return;
        synchronized (GFX_MOD_LOCK) {
            String prevPkg = OemBlurryGraphicsLib.getSavedTargetPackage(appContext);
            String nextPkg = OemBlurryGraphicsLib.sanitizePkgName(pkg);
            OemBlurryGraphicsLib.setSavedTargetPackage(appContext, nextPkg, label);
            if (!prevPkg.equals(nextPkg) && OemBlurryGraphicsLib.isAnyVulkanGfxModActive(appContext) && ShizukuManager.isPermissionGranted()) {
                try {
                    runGraphicsShellSync(OemBlurryGraphicsLib.buildDisableCmd(appContext, prevPkg));
                } catch (Throwable ignored) {}
            }
        }
    }


    public static boolean setBoostGpuOptimization(boolean enabled) {
        if (enabled && (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext))) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        if (appContext != null) {
            appContext.getSharedPreferences(StrVault.d(45846, new byte[]{16,-113,-79,-93,-125,19,-7,29,36,-3,12,126,-73,-121}), Context.MODE_PRIVATE)
                    .edit().putBoolean(StrVault.d(49429, new byte[]{85,53,42,-98,97,74,-85,110,88,6,-119,62,-110}), enabled).commit();
        }
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.GPU_KEYS);
                    ShizukuManager.execCommand(OemGpuBoostLib.buildGpuOptimizeCmd(true));
                } else {
                    String exact = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.GPU_KEYS);
                    String baseOff = OemGpuBoostLib.buildGpuOptimizeCmd(false);
                    ShizukuManager.execCommand(baseOff + StrVault.k(2103091089, 1079553555, new byte[]{-45}) + exact);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    public static boolean setBoostCpuOptimization(boolean enabled) {
        if (enabled && (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext))) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        if (appContext != null) {
            appContext.getSharedPreferences(StrVault.d(53012, new byte[]{23,40,-15,66,-12,-40,48,20,-115,-32,-45,106,59,110}), Context.MODE_PRIVATE)
                    .edit().putBoolean(StrVault.d(56595, new byte[]{-111,-59,102,-68,82,-96,70,9,-29,-90,-68,118,100}), enabled).commit();
        }
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.CPU_KEYS);
                    ShizukuManager.execCommand(OemCpuBoostLib.buildCpuOptimizeCmd(true));
                } else {
                    String exact = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.CPU_KEYS);
                    String baseOff = OemCpuBoostLib.buildCpuOptimizeCmd(false);
                    ShizukuManager.execCommand(baseOff + StrVault.m(270036257, new byte[]{-59}) + exact);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    public static boolean setBoostRamOptimization(boolean enabled) {
        if (enabled && (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext))) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        if (appContext != null) {
            appContext.getSharedPreferences(StrVault.d(60178, new byte[]{7,35,1,16,118,-51,-35,116,-107,-41,63,38,-95,-88}), Context.MODE_PRIVATE)
                    .edit().putBoolean(StrVault.d(5761, new byte[]{-45,75,36,-19,-54,-103,30,-68,-125,-88,-123,-113,98}), enabled).commit();
        }
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.RAM_KEYS);
                    ShizukuManager.execCommand(OemRamOptLib.buildSafeRamOptimizeCmd(true));
                } else {
                    String exact = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.RAM_KEYS);
                    String baseOff = OemRamOptLib.buildSafeRamOptimizeCmd(false);
                    ShizukuManager.execCommand(baseOff + StrVault.m(1300556643, new byte[]{75}) + exact);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    private static String buildUnifiedGameOverlayValue(boolean fpsLockOn, int fpsLockVal, int maxTierHz) {
        String factorStr = StrVault.d(9344, new byte[]{62,96,102,-95,-79,110,-126});
        int effectiveFps = fpsLockOn ? snapFpsToSystemTier(fpsLockVal) : maxTierHz;
        String loadingBoostPart = fpsLockOn
                ? StrVault.d(16510, new byte[]{80,94,51,-85,-45,-67,-42,3,-18,112,-20,-27,-30,-70,92,4,77,119,-102,19,103,-51,70}) : "";
        return StrVault.d(20093, new byte[]{35,6,104,-63,36,-46,-19,108,-28,-18,-15,39,-7,110,20,112,-65,27,-12,64,-55,-38,-3}) + factorStr + StrVault.d(23676, new byte[]{17,7,99,-83,10}) + effectiveFps + loadingBoostPart
                + StrVault.d(27259, new byte[]{88,-87,71,38,-6,79,-51,11,116,-61,76,-67,-33,41,-5,62,-45,36,-20,9,-103,84,-6,27}) + factorStr + StrVault.d(30842, new byte[]{113,-61,-36,58,67}) + effectiveFps;
    }

    private static void dispatchUnifiedGameInterventionLocked(final boolean fpsLockOn, final int fpsLockVal) {
        final int maxTierHz = getMaxSupportedFpsTier();
        final String factorStr = StrVault.d(57636, new byte[]{117,25,23,-15,-69,-52,110});
        final int effectiveFps = fpsLockOn ? snapFpsToSystemTier(fpsLockVal) : maxTierHz;
        final String modeOverlay = buildUnifiedGameOverlayValue(fpsLockOn, effectiveFps, maxTierHz);
        stretchExecutor.execute(() -> {
            try {
                if (!ShizukuManager.isPermissionGranted()) return;
                boolean keepGfxMod = OemBlurryGraphicsLib.isAnyVulkanGfxModActive(appContext);
                StringBuilder cmd = new StringBuilder();
                cmd.append(StrVault.d(61355, new byte[]{-22,88,120,-10,21,-105,-58,31,-6,31,-64,9,115,111,92,122,91,-63,86,-94,46,-108,-32,-109,-23,108,20,-96,-78,13,-56}));
                cmd.append(StrVault.d(65074, new byte[]{-94,-81,12,64,-15,99,46,-48,-121,-116,118,73,110,106,93,-111,1,2,-92,125,-32,104,2,68,-34,117,111,73,-99,-23,92,-79,-32,2,-127,82,-37,61,-82,-128,-31,-25,42,-109,81,-109,55,104,58,19,50,-78,-25,-80,6,-126,-56,79,-10,99,-16,114,119,-34,9,63,-89,100,-101,122,39,-82,-78,-88,7,83,34,-58,-38,-51,-107,33,-72,96,11,-77,53,-45,-110,-117,58,50,43,-27,-87,101,-66,-27,-45,-120,-104,-30,-59,-16,-110,122,-60,121,104,-73,-4,110,97,-94,-9,117,-18,-36,-58,63,-108,-8,-121,-78,-56,-10,14,-95,48,-65,-64,63,-98,-92,15,-104,127,106,18,108,112,-35}));
                cmd.append(StrVault.d(27450, new byte[]{-24,-79,-33,-70,-89,-8,-75,-120,12,-125,-107,87,-106,68,-59,34,56,-95,36,51,91,-25,2,-45,87,96,-37,16,19,58,97,-127,90,-105,112,-26,37,25,20,61,-30,15,-107,25,125,-59,-98,115,-30,13,115,46,-98,74,44,-128,-86,15,-96,40,-94,-111,122,29,-121,-7,21,93,-82,-15,58,39,4,55,-58,-48,80,113,-55,-76,-76,74,62,-83,-13,98,86,45,18,-34,85,66,85,-16,-13,70,113,-75,19,-53,-118,28,38,-44,-4,2}));
                cmd.append(StrVault.d(6976, new byte[]{-84,123,107,50,115,-43}));
                if (!fpsLockOn) {
                    String exactRef = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.REFRESH_KEYS);
                    cmd.append(!exactRef.isEmpty() ? exactRef : OemRefreshUnlockLib.buildRefreshResetShellCmd()).append(StrVault.k(1632957204, 1596582223, new byte[]{42}));
                    cmd.append(StrVault.d(10695, new byte[]{-113,-6,-104,43,-70,-106,6,-85,-33,101,-79,77,86,14,-75,-35,-60,-13,105,14,10,60,-6,-116,96,-15,10,61,75,64,111,126,-1,-23,97,48,-86,77,-52,-114,102,107,63,7,15,48,73,-101,50,94,37,-93,113,-16,-53,-79,-4,-127,107,-64}));
                    cmd.append(StrVault.d(14414, new byte[]{-100,-22,115,-109,-86,115,90,42,-54,55,58,-31,24,18,-39,-121,-13,-87,-54,-1,39,64,-31,-109,-83,92,98,112,-48,88,-120,-108,92,-73,-80,53,-121,55,10,-12,-108,-82,52,107,115,-111,82,-69,103,112,-58,-20,-107,109,45,-33,-87,79,105,-6,87,50,73,-62,-67,33,-107,-124,0,49,46,15,-38,-95}));
                    if (!keepGfxMod) {
                        cmd.append(StrVault.d(21852, new byte[]{101,-30,-54,-49,94,-81,-50,-23,-39,46,94,119,-100,64,-29,90,16,-118,-48,-8,15,78,111,93,-61,-74,-73,-45}));
                        cmd.append(StrVault.d(29290, new byte[]{48,37,37,123,-85,-41,-122,2,-87,-41,-114,91,98,29,-96,-21,-48,37,100,32,-42,100,4,47,119,-52,-6,54,-19,54,-20,-112,-44,-56,-15,9,121,-34,108,-38,-94,15,8,-22,69,113,72,-116,-89,-57,1,-121}));
                        cmd.append(StrVault.d(33009, new byte[]{-46,-69,84,-95,32,-118,45,60,92,-52,-44,63,56,-97,61,-61,-9,20,6,112,9,-21,-9,-81,-97,50,30,-33,0,-128,97,-54,-24}));
                        cmd.append(StrVault.d(36728, new byte[]{-82,32,77,-104,74,-7,-74,-36,-19,-85,33,-62,-19,28,105,-57,127,101,5,-101,-34,-73,-73,-77,-122,82,123,110,1,11,-54,-83,106,-2,43,31,-6,53,110,2,4}));
                        cmd.append(StrVault.d(40447, new byte[]{101,82,30,9,83,73,92,-36,-85,109,81,-105,59,-67,-14,-105,49,99,88,76,120,-27,30,-119,-74,-106,-115,66,1,67,106,-111,81,56,100,-114,48,51,-107,-30,53,122,80,31,-87}));
                        cmd.append(StrVault.d(25571, new byte[]{98,120,-112,61,-90,-83,122,87,127,113,-38,-92,4,88,12,88,-67}));
                    }
                    ShizukuManager.execCommand(cmd.toString());
                    OemUninstallCleanupGuardLib.disarmIfAllCleanAsync(appContext, sEngineEnabled.get());
                    return;
                }

                cmd.append(StrVault.d(18133, new byte[]{-79,-49,-124,124,86,-89,102,8,117,12,91,94,12,20,104,-120,-60,-116,-64,-110,-101,126,-52,18,-117,56,-113,-71,54,118,53,96,69,-81,39,-37,-88,48,-105,23,-3,-113,80,16,-93,34,-124,75,20,16,44,-21,-56,-30,-60,-31,-89,30,-40,27,80,-49,-41,-67,-58,-59,-7,-14,-90,29,2,-21,-128,11,95,-126}));
                if (!keepGfxMod) {
                    cmd.append(StrVault.d(21852, new byte[]{101,-30,-54,-49,94,-81,-50,-23,-39,46,94,119,-100,64,-29,90,16,-118,-48,-8,15,78,111,93,-61,-74,-73,-45}));
                    cmd.append(StrVault.d(44166, new byte[]{79,86,-17,108,-68,106,47,-30,-50,-7,-72,95,76,29,-48,2,42,37,33,110,-119,84,29,110,-122,-5,-99,83,12,20,97,-120,122,-102,13,115,41})).append(modeOverlay).append(StrVault.d(47885, new byte[]{-111,-30,-47,60,-93,102,-103,-113,-27,-22,-98,124,-69,-101,49}));
                    cmd.append(StrVault.d(51604, new byte[]{-25,-83,-126,-97,-113,-20,90,-100,-64,48,-97,-114,-78,44,-90,32,-58,-74,60,-30,79,-20,126,-65,-107,-123,-14,-86,17,-101,-97,-9,14,85,39,99,-98,-121,-95,86,33,-111,51,-34}));
                    cmd.append(StrVault.d(55323, new byte[]{53,86,-56,102,90,82,-84,-9,41,-124,-63,27,74,54,-35,-55,-48,9,75,62,-23,40,-1,13,57,-45,-51,-121,127,32,3,121,-89,-116})).append(factorStr).append(StrVault.d(62761, new byte[]{-91,-1,-122,-63,40,58,-58})).append(effectiveFps).append(StrVault.d(5241, new byte[]{2,66,-34,-77,-90,-117,-111,50,-10,-103,-71,-25,2,2,108,-48,-46,15,-16}));
                    cmd.append(StrVault.d(59042, new byte[]{27,-79,12,31,100,13,83,-72,93,-87,-66,-73,19,8,-10,89,-79,110,34,-43,-17,92,-16,-98,15,53,-34,24,-25,-127,125,105,-80,-112})).append(factorStr).append(StrVault.d(62761, new byte[]{-91,-1,-122,-63,40,58,-58})).append(effectiveFps).append(StrVault.d(5241, new byte[]{2,66,-34,-77,-90,-117,-111,50,-10,-103,-71,-25,2,2,108,-48,-46,15,-16}));
                    cmd.append(StrVault.d(8960, new byte[]{-8,71,28,111,44,98,55,-69,-124,51,87,-82,-35,80,-85,-116,-31,66,-106})).append(factorStr).append(StrVault.d(5241, new byte[]{2,66,-34,-77,-90,-117,-111,50,-10,-103,-71,-25,2,2,108,-48,-46,15,-16}));
                    cmd.append(StrVault.d(25571, new byte[]{98,120,-112,61,-90,-83,122,87,127,113,-38,-92,4,88,12,88,-67}));
                }
                OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.REFRESH_KEYS);
                cmd.append(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(effectiveFps));
                ShizukuManager.execCommand(cmd.toString());
                OemUninstallCleanupGuardLib.armWatchdogAsync(appContext);
            } catch (Throwable ignored) {}
        });
    }

    public static boolean applyGameFpsLock(int targetFps) {
        if (targetFps <= 0) { resetGameFpsLock(); return true; }
        int[] supportedModes = getAvailableFpsTiers();
        if (supportedModes == null || supportedModes.length <= 1) return false;
        if (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext) || !ShizukuManager.isPermissionGranted()) return false;
        if (!DeviceCapabilityProbeLib.probe(appContext, false).isRefreshLockAvailable(supportedModes.length)) return false;
        final int safeFps = snapFpsToSystemTier(targetFps);
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(50324, new byte[]{96,-86,-3,97,87,-46,-69,63,101,-63,26,-121,91,125}), Context.MODE_PRIVATE);
            p.edit().putBoolean(StrVault.d(10239, new byte[]{58,-47,59,96,-114,1,12,-84,-6,-102,119,-30,-102,58,-86}), true)
                    .putInt(StrVault.d(13822, new byte[]{89,77,-57,104,58,-128,15,30,16,-33,22,-104,-5,124}), safeFps).commit();
        }
        dispatchUnifiedGameInterventionLocked(true, safeFps);
        return true;
    }

    public static void resetGameFpsLock() {
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(17405, new byte[]{-27,61,-46,93,42,41,6,-35,-118,-27,-7,116,-101,-43}), Context.MODE_PRIVATE);
            p.edit().putBoolean(StrVault.d(35320, new byte[]{-92,118,75,-88,-66,37,-8,-69,-55,113,-58,-108,4,0,79}), false)
                    .putInt(StrVault.d(38903, new byte[]{59,110,-88,18,-28,22,-22,91,7,58,63,-39,63,-34}), 0).commit();
        }
        dispatchUnifiedGameInterventionLocked(false, 0);
    }

    public static void applyGyroTuner(boolean enabled, int sensPct, int pollHz, int smoothPct, int deadzone) {
        if (enabled) {
            if (!NativeGuard.isSessionActive() || !NetGate.requireOnline(appContext)) return;
            String cmd =
                    StrVault.d(42486, new byte[]{57,-6,29,73,53,-39,-26,-105,-103,116,-24,-16,-85,-36,71,79,79,32,-118,-21,58,123,29,-117,119,50,29,109,-42,-2,-78,-74,11,4,-112,14,33,62,29,113,-104,10,-46,-9,23,-76,50,-111,-83,56,124,112,-71,-27,102,-58,-55,15}) +
                    StrVault.d(46069, new byte[]{124,-47,-71,76,104,-71,-61,-100,-43,-55,79,67,-78,59,-111,-124,-75,-45,71,-26,116,-88,-78,10,-80,93,-70,-92,-4,8,-36,-125,-43,-27,90,61,65,13,84,91,108,97,-128,-119,115,0,36,55,72,121,-85,-18,111,-19,-68,122,-42,104,-22,82,120,102,-30,-45,-96,-28,106,-30,19,-79,-17,-80,97,7,-78,-97,72,-87,53}) +
                    StrVault.d(49652, new byte[]{124,-40,-15,-103,35,103,111,-119,31,47,56,-29,82,-36,-9,-69,92,-32,96,10,-39,126,26,-69,-9,0,-68,35,76,83,-35,-25,13,-94,-4,-48,-32,13,102,71,-96,102,91,-97,22,21,-6,73,-123,13,61,53,-21,-110,-13,-42,-61,-6,95,39,-111,104,-46,-58}) +
                    StrVault.d(53235, new byte[]{99,-58,103,-125,-93,48,101,-81,-85,-34,-81,28,100,112,124,114,-28,-80,-51,-57,110,56,112,2,113,-49,23,4,111,67,-53,88,109,47,-34,-19,-40,48,103,-108,74,24,4,-20,-9,-101,-4,82,-109});
            execShizukuCommand(cmd);
        } else {
            execShizukuCommand(
                    StrVault.d(56818, new byte[]{112,-125,-3,-124,-54,28,-19,-115,-118,102,108,117,-28,-120,-87,47,62,-32,-9,-127,58,108,48,44,125,114,10,-119,117,-69,70,22,115,47,-21,-20,-118,61,-100,65,37,-59,-43,-42,83,83,37,-96,44,-118,-40,72,-59,-124,78,5,23,104}) +
                    StrVault.d(60401, new byte[]{-11,8,87,-62,-11,112,-28,-91,77,85,109,13,91,74,61,-2,-45,62,72,-103,-95,5,23,72,-82,-77,-15,-126,-75,41,120,-67,118,26,-107,23,76,12,-47,-81,-96,49,63,-32,-1,-64,-17,-98,10,85,48,65,-104,93,-42}) +
                    StrVault.d(5984, new byte[]{-90,-74,31,-7,-55,112,49,20,50,84,-58,-121,-115,9,-91,-54,84,-43,-70,53,29,62,16,-24,32,-34,-3,106,-18,38,78,106,104,-98,84,-11,81,-69,-65,-102,-121,61,-106,-75,-30,71,-59,108,30,-103,114,-1,24}) +
                    StrVault.d(9567, new byte[]{125,-28,-7,-13,95,-101,-91,45,103,-88,-44,-18,122,107,-117,66,86,89,-64,50,106,-22,-120,119,63,-122,45,43,88,-42,125,-34,-48,-15,64,-49,88,-119,-3,59,-17,24,-93,-98,-19,16,78,19,-48,47,-52,63,-17,-26,52,55,21}) +
                    StrVault.d(13150, new byte[]{-74,-83,127,75,-117,94,126,-76,-75,44,51,100,-105,23,35,116,85,49,52,51,92,-123,-83,104,-62,2,-80,-2,-94,11,97,119,-37,-21,75,50,-62,84,30,2,13,64,-108,104,-89,-42,-43,-73,56,-88,-38,-91,116,88,-115,43,0,78,-64}) +
                    StrVault.d(16733, new byte[]{-29,34,-83,27,83,-110,-101,-70,-66,3,38,-53,3,31,3,42,-4,-116,-89,109,-1,116,63,59,-51,85,-36,-9,40,16,14,40,-28,49,17,-27,-85,-31,-66,88,87,-102,-5,4,65,103,-84,-68,-75,58,81,-1,-81,-105,109,3,-90,41,56}) +
                    StrVault.d(20316, new byte[]{-58,-121,73,-3,-36,76,-64,-125,44,8,105,-114,-19,42,-99,-124,-112,-127,-70,3,-30,88,27,-2,-74,39,52,-50,18,6,-123,-88,46,39,-33,-109,-26,-56,56,12,122,101,-61,77,-103,96,-100,96,45,74,95,64,3,2,-125,115,-119,13,81,77,-30,7,121,120,-64,87,46,1,74,85,83,25,-79,-121,120,92,-11}) +
                    StrVault.d(23899, new byte[]{115,-105,97,-27,105,45,-59,120,-61,50,-126,-79,33,49,37,117,43,-3,124,100,-10,-127,-71,-128,-37,-79,-19,24,-56,-35,9,-106,58,-106,-6,63,-81,16,39,-92,14,-51,-32,-97,89,67,-20,59,-42,-16,30,-11,-12,-73,-57,77,-126,-71,35,-15,63,113,-110,31,-100}) +
                    StrVault.d(27482, new byte[]{-11,58,95,-126,83,-79,-6,-108,-86,-121,-35,-79,39,-2,12,50,-128,23,39,31,68,66,30,44,51,114,45,87,43,-108,39,-13,-79,43,107,43,31,94,79,36,-28,23,-12,-46,-16,-88,-34,78,-54})
            );
        }
    }

    public static void setEnhancedRecoilFix(boolean enabled, int power) {
        if (enabled) {
            currentRecoilPower = Math.max(10, Math.min(200, power));
            if (sEngineEnabled.get()) {
                final String liveBody = buildLiveRelayConfigBody();
                relayExecutor.execute(() -> TouchRelayController.pushLiveConfig(liveBody));
            }
        } else {
            currentRecoilPower = 0;
            execShizukuCommand(
                    StrVault.d(31065, new byte[]{-40,105,77,-104,-45,7,-60,108,-15,-71,2,-66,46,-89,-44,119,116,-107,25,-99,13,96,9,-101,-31,-128,-44,-71,66,-81,-120,-65,-16,-53,-66,-67,-104,-38,-61,11,-64,72,13,85,96,115,-85}) +
                    StrVault.d(34648, new byte[]{23,83,63,22,-65,25,-4,-75,-72,-105,-11,-8,-68,-93,118,-8,-93,-107,-48,-20,-71,123,-93,-75,40,-17,-103,60,103,-54,-102,38,-97,-40,61,48,-83,-44,25,102,31,35,-22,-18})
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
        return StrVault.d(38231, new byte[]{28,-83,8,50}) + availAfterMb + StrVault.m(1567057811, new byte[]{91}) + totalMb;
    }

    public static String runSmartDeviceScan(Context ctx) {
        return StrVault.d(41814, new byte[]{73,24,112,110,-33,-88,114,-110}) + (isTabletDeviceMode ? StrVault.d(45397, new byte[]{114,-76,-16,96,26,83,99,88,5}) : (isBudgetDeviceHardware ? StrVault.d(48980, new byte[]{-5,-12,-17,-2,-124,-123,-71,69,81,-106,116,-69,41,65,14,-89}) : StrVault.d(52563, new byte[]{55,-124,116,-75,-56}))) + StrVault.m(1429595673, new byte[]{-22}) + getNativeShortSide();
    }
}
