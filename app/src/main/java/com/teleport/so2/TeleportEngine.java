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
        try { return GlMetricsBridge.m21(); } catch (Throwable t) { return ""; }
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
                for (Display.Mode m : d.getSupportedModes()) {
                    int modeHz = Math.round(m.getRefreshRate());
                    if (modeHz >= 40 && modeHz <= 240) supportedHz.add(modeHz);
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
        Configuration initCfg = appContext.getResources().getConfiguration();
        boolean looksLikeTablet = (initCfg != null && initCfg.smallestScreenWidthDp >= 600) || isNaturalLandscapeDevice;
        float minNativeRatio = looksLikeTablet ? 1.25f : 1.72f;
        if (curShort >= 720 && (curLong / (float) curShort) >= minNativeRatio) {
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

        Configuration cfg = appContext.getResources().getConfiguration();
        isTabletDeviceMode = prefs.getBoolean(StrVault.d(31068, new byte[]{-20,1,-47,101,52,72,-31,-33,-14,-14,-103,-120,-41}),
                (cfg != null ? cfg.smallestScreenWidthDp : 0) >= 580 || isNaturalLandscapeDevice);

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

    public static String applyAspectRatioStretchSync(String ratio) {
        if (!ShizukuManager.isPermissionGranted()) return "";
        final String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? lastSelectedRatio : ratio.trim().toUpperCase(Locale.US);
        lastSelectedRatio = cleanRatio;
        if (appContext != null) {
            appContext.getSharedPreferences(StrVault.d(48983, new byte[]{82,-126,104,123,74,98,-12,42,-66,-36,-90,114,13,115}), Context.MODE_PRIVATE)
                    .edit().putString(StrVault.d(52566, new byte[]{-95,16,-84,55,-66,0,-120,-41,123,-109,-23,-37,6,53,28,69,45}), cleanRatio).commit();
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

            boolean panelNaturalLandscape = physW > physH;
            int natS = Math.min(physW, physH);
            int natL = Math.max(physW, physH);
            int tS = natS;
            int tL = natL;

            if (cleanRatio.startsWith(StrVault.d(56149, new byte[]{11,-61,40,70,-97,94,-4}))) {
                int pct = 84;
                try { pct = Math.max(50, Math.min(96, Integer.parseInt(cleanRatio.replace(StrVault.d(59732, new byte[]{-76,83,-37,70,-103,88,87}), "").trim()))); } catch (Throwable ignored) {}
                tS = Math.round(natS * (pct / 100.0f));
            } else if (StrVault.d(5315, new byte[]{114,-35,-27}).equals(cleanRatio)) {
                tL = natS;
            } else if (StrVault.d(8898, new byte[]{29,-8,-120}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.25f);
            } else if (StrVault.d(12481, new byte[]{1,-8,-40,-3,9,46,90,-37}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.18f);
            } else if (StrVault.d(16064, new byte[]{-127,55,-128}).equals(cleanRatio)) {
                tL = Math.round(natS * ((natL / (float) natS) < 1.65f ? 1.18f : 1.3333334f));
            } else if (StrVault.d(19647, new byte[]{99,21,-28}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.50f);
            } else if (StrVault.d(23230, new byte[]{-58,-84,32,117,-70}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.60f);
            } else if (StrVault.d(26813, new byte[]{126,-41,-60,43}).equals(cleanRatio)) {
                tL = Math.round(natS * 1.7777778f);
            } else if (StrVault.d(30396, new byte[]{-70,89,-32,68}).equals(cleanRatio)) {
                tS = Math.round(natL / 2.3333333f);
            } else {
                tL = Math.round(natS * 1.3333334f);
            }

            if (tS < 480) tS = 480;
            if (tL < 640) tL = 640;
            if ((tS & 1) == 1) tS += 1;
            if ((tL & 1) == 1) tL += 1;

            if (panelNaturalLandscape && tL > natL) {
                float down = (float) natL / (float) Math.max(1, tL);
                tL = natL;
                tS = Math.max(480, Math.round(tS * down));
            }
            if ((tS & 1) == 1) tS += 1;
            if ((tL & 1) == 1) tL += 1;
            int outW = panelNaturalLandscape ? tL : tS;
            int outH = panelNaturalLandscape ? tS : tL;

            boolean applied = execWmSizeUniversal(outW, outH);
            DisplayStretchGuard.markStretchActive(appContext, applied);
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
            return applied ? (outW + "x" + outH) : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean applyAspectRatioStretch(String ratio) {
        if (!ShizukuManager.isPermissionGranted()) return false;
        final String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? lastSelectedRatio : ratio.trim().toUpperCase(Locale.US);
        lastSelectedRatio = cleanRatio;
        stretchExecutor.execute(() -> applyAspectRatioStretchSync(cleanRatio));
        return true;
    }

    public static boolean resetResolutionToNativeSync() {
        // Always allowed even offline so the user is NEVER stuck with a stretched display!
        boolean ok = DisplayStretchGuard.executeHardResetNow(appContext);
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
        if (lockMax) {
            execShizukuCommand(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(hz));
        } else {
            execShizukuCommand(OemRefreshUnlockLib.buildRefreshResetShellCmd());
        }
    }

    public static void applyUltimateSystemTweaks() {
        if (!NetGate.requireOnline(appContext)) return;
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
        if (!StrVault.d(29724, new byte[]{7,76,44,-84,-14,79,63,60,-36,14,-89,20,9}).equals(low) && !StrVault.d(33307, new byte[]{-56,104,-102,-27,21,-50,-69,-99,21,-4,-11,-119}).equals(low) && !StrVault.d(36890, new byte[]{-64,93,-54,-79,-64,-40,51,87,-49,113,-22,-106,72,124,-106}).equals(low)
                && !StrVault.d(40473, new byte[]{110,105,108,-76,-60,-63,-74,77,85,92}).equals(low) && !StrVault.d(44056, new byte[]{-46,-28,-74,92,-66,-128,-123,-116,-127}).equals(low)) {
            low = StrVault.d(47639, new byte[]{-89,-69,90,120,-102,-16,-54,-65,84,-123,78,-39});
        }
        currentActivePreset = low;
        isTabletDeviceMode = false;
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
        sEngineEnabled.set(false);
        ScheduledFuture<?> prev = pendingCommitTask;
        if (prev != null) {
            prev.cancel(true);
            pendingCommitTask = null;
        }
        try { if (GlMetricsBridge.isLoaded()) GlMetricsBridge.m28(); } catch (Throwable ignored) {}
        TouchRelayController.markExplicitStopRequested();
        relayExecutor.execute(TouchRelayController::stopRelay);
        stretchExecutor.execute(() -> {
            try {
                if (!ShizukuManager.isPermissionGranted()) return;
                String rollbackCmd = ExactRollbackEngineLib.buildCompleteStopRollbackCmd(appContext);
                ShizukuManager.execCommand(rollbackCmd);
            } catch (Throwable ignored) {}
        });
    }

    public static String configureHyperDirectLab(int curveMode, float impulseScale, int chunks, boolean highRateSensors, boolean instantSnap) {
        if (!NativeGuard.isSessionActive()) return StrVault.d(51222, new byte[]{71,-99,-71,-38,90,0,23,-42,107,38,75,0});
        currentCurveMode = Math.max(0, Math.min(3, curveMode));
        currentImpulseScale = Math.max(1.0f, Math.min(20.0f, impulseScale));
        currentDirectChunks = Math.max(1, Math.min(250, chunks));
        currentInstantSnap = instantSnap;
        currentActivePreset = StrVault.d(54805, new byte[]{106,34,-78,-63,66,101,113,40,126,-69,84,-75});
        sEngineEnabled.set(true);

        String dspJson = StrVault.d(58388, new byte[]{-122,-124,-103,5,39,45,-46,58,125,-21,-41,-5,-18,-74,42,-46,18,39,93,124,104,46,27,-88,28,-19,25,37,-83,-66,-122,75,-12,-7,-75,-33,39,-125,7,15,-86,123,106,-82,-117,-44,3,-88,-59,-80,-126,-10,21,66,125,49,-26,67,-114,-127,6,-111,65,32,-110,-41,32,29,-68,-28,-125,84,-94,104,-65,51,-77,-14,39,78,-44,-46,-8,58,27,63,104,56,24,77,103,112,107,53,72,-6,82,-4,-29,19,53,-76,-79,-8,32,9,13,-59,-73,-106,-126,-39,36,84,-28,-124,-81,120,-83,106,-66,39,-42,45,30,51,85,111,-71,53,34,-78,-49,-20,25,108});
        try {
            if (GlMetricsBridge.isLoaded()) {
                String res = GlMetricsBridge.m30(currentCurveMode, currentImpulseScale, currentDirectChunks, currentInstantSnap);
                if (res != null && res.startsWith("{")) dspJson = res;
            }
        } catch (Throwable ignored) {}
        try {
            String relayRes = TouchRelayController.startRelay(appContext, StrVault.d(3971, new byte[]{55,-43,-58,-115,-81}));
            if (relayRes != null && relayRes.startsWith("{")) {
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
                if (started != null && started.startsWith("{")) return started;
            }
        } catch (Throwable ignored) {}
        try {
            if (GlMetricsBridge.isLoaded()) {
                String res = GlMetricsBridge.m31();
                if (res != null && res.startsWith("{")) return res;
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
        fsPhaseLeadPct = (phaseLeadPct < 0) ? -1 : Math.max(0, Math.min(150, phaseLeadPct));
        fsMicroBoostPct = (microBoostPct < 0) ? -1 : Math.max(0, Math.min(45, microBoostPct));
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
        final int hz = getMaxSupportedFpsTier();
        stretchExecutor.execute(() -> {
            try {
                if (enabled) {
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemDeviceOptimizerLib.MASTER_OPT_KEYS);
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.GPU_KEYS);
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.CPU_KEYS);
                    OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.RAM_KEYS);
                    ShizukuManager.execCommand(OemDeviceOptimizerLib.buildFullDeviceOptimizeCmd(true, hz));
                } else {
                    String exact = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemDeviceOptimizerLib.MASTER_OPT_KEYS)
                            + " " + OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.GPU_KEYS)
                            + " " + OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.CPU_KEYS)
                            + " " + OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.RAM_KEYS);
                    String baseOff = OemDeviceOptimizerLib.buildFullDeviceOptimizeCmd(false, hz);
                    ShizukuManager.execCommand(baseOff + " " + exact);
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
        fsGainPct = Math.max(50, Math.min(190, gainPct));
        fsGainXPct = Math.max(80, Math.min(130, gainXPct));
        fsGainYPct = Math.max(80, Math.min(130, gainYPct));
        fsPredictDeci = Math.max(0, Math.min(50, predictDeci));
        fsChunkPx = Math.max(0, Math.min(20, chunkPx));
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
        fsGainPct = Math.max(50, Math.min(190, gainPct));
        fsGainXPct = Math.max(80, Math.min(130, gainXPct));
        fsGainYPct = Math.max(80, Math.min(130, gainYPct));
        fsPredictDeci = Math.max(0, Math.min(50, predictDeci));
        fsChunkPx = Math.max(0, Math.min(20, chunkPx));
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

        final String body = buildLiveRelayConfigBody();
        relayExecutor.execute(() -> {
            if (sEngineEnabled.get() || TouchRelayController.isRelayDaemonAlive()) {
                sEngineEnabled.set(true);
                TouchRelayController.pushLiveConfig(body);
            }
        });
    }

    private static String buildLiveRelayConfigBody() {
        final String p = (currentActivePreset == null) ? StrVault.d(39129, new byte[]{81,-18,106,53,-21,38,49,-115,-55,-32,-49,11}) : currentActivePreset;

        // 1 · БРИТВА PRO v124 (1.00x • Чанки 40 • Упреждение 3 кадра • Ноль дёрганий • Старт-фикс!)
        OemDynamicDeviceLib.DynamicDspHints dyn = OemDynamicDeviceLib.getDynamicDspHints(getMaxSupportedFpsTier());
        int presetIdNum = 1;
        float gain = 1.00f;
        float gainX = 1.00f;
        float gainY = 1.00f;
        float predictFrames = 3.0f;
        float chunkPx = 10.0f;
        float inertiaComp = 0.0f;
        int linearMode = 1;
        int anchorLock = 1;

        float dz = 0.00f;
        float noiseZonePx = 0.00f;
        float predictGain = 0.84f;
        int settleMs = 20;
        float settleDamp = 0.84f;
        float snapDeg = 6.0f;
        float straightenGain = 0.46f;
        float kdecGain = 0.14f;
        float tremorThPx = 0.85f;
        int tremorHoldMs = 24;
        float tremorDamp = 0.68f;
        float microBoostGain = 0.34f;

        float axisLock = 0.36f;
        float axisCone = 0.34f;
        int phaseLeadJerk = 1;
        float phaseGain = 1.18f;
        int reboundMs = 20;
        float reboundPx = 2.6f;
        int recoilGripFlag = 1;
        int chunkDiv = 68;
        int maxHoldMs = 1;
        int tapLockMs = 0;
        float tapLockPx = 3.0f;
        int gameAwareFlag = 0;
        int adaptiveDzFlag = 0;
        int axisRampFlag = 1;
        float kalmanStrength = 0.0f;
        float antiDriftPx = 0.0f;
        int medianFilterFlag = 0;
        float quantPx = 0.0f;
        int crispChunkMode = 1;
        int virtualIdleLiftMs = 0;
        int aimZoneMode = 1;

        if (StrVault.d(42712, new byte[]{72,66,43,-78,-9,-47,28,80,-106,-59,70,-105,-39}).equals(p)) {
            // 0 · АДАПТАЦИЯ (АВТО-ПОДБОР): индивидуальные настройки из виртуального пространства + компенсация 1:1
            presetIdNum = 5;
            gain = 0.85f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 2.0f; chunkPx = 8.0f; inertiaComp = 0.22f; linearMode = 1; anchorLock = 1;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.46f; settleMs = 16; settleDamp = 0.84f;
            snapDeg = 5.0f; straightenGain = 0.26f; kdecGain = 0.24f;
            tremorThPx = 0.80f; tremorHoldMs = 20; tremorDamp = 0.58f; microBoostGain = 0.26f;
            axisLock = 0.28f; axisCone = 0.34f;
            phaseLeadJerk = 1; phaseGain = 1.32f;
            reboundMs = 16; reboundPx = 2.0f; recoilGripFlag = 1;
            chunkDiv = 70; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 3.0f;
            kalmanStrength = 0.0f; antiDriftPx = 0.0f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 1; virtualIdleLiftMs = 0; aimZoneMode = 1;
        } else if (StrVault.d(46295, new byte[]{-73,90,102,49,23,-97,21,-95,109,-54,34,37,52,16,-34}).equals(p)) {
            // 2 · ДЛЯ БЮДЖЕТОК: ноль задержки на 60-90 Гц / слабых тачах (упреждение 3 кадра, ноль лишней фильтрации!)
            presetIdNum = 2;
            gain = 1.00f; gainX = 1.00f; gainY = 1.00f;
            predictFrames = 2.0f; chunkPx = 6.0f; linearMode = 1; anchorLock = 1;
            dz = 0.00f; noiseZonePx = 0.00f;
            predictGain = 0.46f; settleMs = 14; settleDamp = 0.66f;
            snapDeg = 6.0f; straightenGain = 0.25f; kdecGain = 0.08f;
            tremorThPx = 0.65f; tremorHoldMs = 18; tremorDamp = 0.52f; microBoostGain = 0.30f;
            axisLock = 0.24f; axisCone = 0.34f;
            phaseLeadJerk = 1; phaseGain = 1.58f;
            reboundMs = 14; reboundPx = 2.2f; recoilGripFlag = 1;
            chunkDiv = 74; maxHoldMs = 1; tapLockMs = 0; tapLockPx = 3.0f;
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
            kalmanStrength = 0.00f; antiDriftPx = 0.00f; medianFilterFlag = 0;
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
            kalmanStrength = 0.0f; antiDriftPx = 0.0f; medianFilterFlag = 0;
            quantPx = 0.0f; crispChunkMode = 1; virtualIdleLiftMs = 0; aimZoneMode = 1;
        }

        // Apply active profile's FixSens-style live editor tuning (applied explicitly via "Применить" button!)
        if (hasFixsensLiveTuning) {
            gain = fsGainPct / 100.0f;
            gainX = fsGainXPct / 100.0f;
            gainY = fsGainYPct / 100.0f;
            predictFrames = fsPredictDeci / 10.0f;
            predictGain = Math.min(1.15f, predictFrames * 0.23f);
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
                settleDamp = fsSettleDampPct / 100.0f;
            }
            anchorLock = fsAnchorLock ? 1 : 0;
            linearMode = fsLinearMode ? 1 : 0;
            recoilGripFlag = fsRecoilGrip ? 1 : 0;
            if (!fsTremorMicro) {
                tremorThPx = 0.0f;
                tremorDamp = 0.0f;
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

        // Main sensitivity sliders were stored by updateParameters() but never
        // fed into the relay profile. Apply them as transparent touch-gain
        // multipliers (100.00 = neutral), preserving the device auto-detection.
        final float userSharpScale = (float) Math.max(0.10, Math.min(1.90, currentSharp / 5000.0));
        final float userXScale = (float) Math.max(0.10, Math.min(1.90, currentSx / 5000.0));
        final float userYScale = (float) Math.max(0.10, Math.min(1.90, currentSy / 5000.0));
        final float userAccelScale = (float) Math.max(0.50, Math.min(1.50, currentAccel / 5000.0));
        gain = Math.max(0.10f, Math.min(1.90f, gain * userSharpScale));
        gainX = Math.max(0.10f, Math.min(1.90f, gainX * userXScale));
        gainY = Math.max(0.10f, Math.min(1.90f, gainY * userYScale));
        phaseGain = Math.max(0.10f, Math.min(1.94f, phaseGain * userAccelScale));

        // Dynamic auto-adaptation for detected phone/chipset/ROM (Mi 10T Pro, MIUI 14, Realme Note 50, Infinix Edge, etc.)
        if (dz > 0.01f) dz = Math.max(0.02f, dz * dyn.deadzoneScale);
        phaseGain = Math.min(1.94f, phaseGain * dyn.phaseGainBoost);
        predictGain = Math.min(1.15f, predictGain * dyn.predictScale);
        maxHoldMs = Math.min(maxHoldMs, dyn.maxHoldMs);
        chunkDiv = Math.min(84, chunkDiv + dyn.chunkDivBoost);
        quantPx = 0.0f;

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
                StrVault.d(14943, new byte[]{-72,-105,79,53,67,21,-47,88,-87,40,-103,-59,19,97,-38,-63,-78}),
                presetIdNum, gain, gainX, gainY, linearMode, anchorLock, chunkPx, predictFrames, inertiaComp,
                dz, noiseZonePx, predictGain, settleMs, settleDamp,
                snapDeg, straightenGain, kdecGain, tremorThPx, tremorHoldMs, tremorDamp, microBoostGain,
                axisLock, axisCone, phaseLeadJerk, phaseGain,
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

    private static void commitParametersToNative() {
        if (!NativeGuard.isSessionActive() || !sEngineEnabled.get()) return;
        int hz = getMaxSupportedFpsTier();
        if (appContext != null) {
            SharedPreferences cfgP = appContext.getSharedPreferences(StrVault.d(18526, new byte[]{29,96,28,-117,51,27,-97,123,68,44,26,-121,-6,-98}), Context.MODE_PRIVATE);
            if (cfgP.getBoolean(StrVault.d(22109, new byte[]{-23,52,69,125,65,10,110,127,-90,-67,-49,-66,-52,-102,98}), false)) {
                int savedFps = cfgP.getInt(StrVault.d(25692, new byte[]{73,-107,97,106,92,71,-19,-2,119,123,-9,-48,18,100}), hz);
                if (savedFps >= 60) hz = snapFpsToSystemTier(savedFps);
            }
        }

        // All 6 profiles run through the 0ms direct DSP pipeline (with profile-specific strength: lightest on 1:1, strongest on Razor/Magnet)
        final String relayMode = StrVault.d(29275, new byte[]{-127,-2,-64,-17,-112});
        final String liveCfg = buildLiveRelayConfigBody();
        relayExecutor.execute(() -> TouchRelayController.startRelayWithConfig(appContext, relayMode, liveCfg));

        StringBuilder cmd = new StringBuilder();
        // Multi-OEM Refresh Rate Unlock (Realme/OPPO min=1 -> targetHz, all others 100% hard lock)
        cmd.append(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(hz)).append(" ");
        // Multi-OEM 240Hz Touch Sampling + Dynamic Per-Device/ROM Fixes (Mi 10T Pro, MIUI 14, Realme Note 50, Infinix Edge, etc.)
        DeviceHardwareCatalogLib.PhoneSpec dbPhone = DeviceHardwareCatalogLib.detect(hz);
        cmd.append(OemTouchRateLib.buildForce240HzShellCmd(Math.max(OemTouchRateLib.TARGET_POLL_HZ, dbPhone.touchHz))).append(" ");
        cmd.append(OemDynamicDeviceLib.buildDynamicDeviceFixShellCmd(hz)).append(" ");
        // v135: Engage 120-Minute Endurance, Light Auto-Opt & Hygiene Scrub (factory snapshots captured atomically on stretchExecutor!)
        cmd.append(OemLightAutoOptLib.buildLightAutoOptCmd(true)).append(" ");
        cmd.append(SessionEndurance120Lib.buildSustained120MinCmd(hz)).append(" ");
        cmd.append(InjectProtectionLib.buildHygieneScrubCmd()).append(" ");

        cmd.append(StrVault.d(32858, new byte[]{28,87,-2,99,-73,55,-42,122,111,89,-5,41,-119,-92,-6,3,117,58,-33,22,-53,-70,-81,-50,23,76,-19,-14,-106,71,-1,30,-56,34,69,-71,83,84,111,-103,37,40,65,66,-103,108,66,23}));
        cmd.append(StrVault.d(36441, new byte[]{41,124,-94,107,24,48,-77,-31,120,78,1,-39,-66,-1,-38,77,104,0,71,36,47,-72,-113,-120,-64,28,30,-95,59,-52,82,10,-77,122,-109,-40,80,6,18,-57,-27,-46,74,103,84,60,4,84,37,-123,109,32}));
        cmd.append(StrVault.d(40024, new byte[]{14,40,-98,11,-26,68,-75,32,57,-106,26,-3,-114,-67,98,2,7,-118,-122,61,84,-113,63,-81,-93,90,64,127,54,-69,56,120,99,8,40,23,123,20,50,-15,-75,-67,-64,-18,-47,-60,39,-66,29}));
        cmd.append(StrVault.d(43607, new byte[]{-35,101,29,-39,70,23,113,-39,41,18,-11,-107,101,-35,-15,-48,9,28,-122,42,99,-83,-31,-4,-17,10,30,-7,114,59,-1,3,32,-24,38,-31,-108,7,89,-23,-118,-21,10,26,97,117,-25,0}));



        final String finalCmd = cmd.toString();
        long nowShellMs = System.currentTimeMillis();
        if (nowShellMs - lastSystemShellCommitMs >= 15000L) {
            lastSystemShellCommitMs = nowShellMs;
            stretchExecutor.execute(() -> {
                try {
                    ExactRollbackEngineLib.captureAllPreStartSnapshots(appContext);
                    ShizukuManager.execCommand(finalCmd);
                } catch (Throwable ignored) {}
            });
        }
    }

    public static void setRawInputNoSmoothing(boolean enabled) {
        if (enabled) {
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
            applyUltimateSystemTweaks();
        } else {
            execShizukuCommand(StrVault.d(53684, new byte[]{77,-11,-16,17,22,32,-19,-22,-19,92,116,16,3,53,-25,73,102,-49,-50,20,76,-114,7,-68,-15,-27,9,99,-47,68,-61,-26,18,53,-60,45,-123,-65,-120,-2,-74,-68,-55}));
        }
    }

    public static void setNetPingStabilizer(boolean enabled) {
        if (enabled) {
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
                    ShizukuManager.execCommand(baseOff + " " + exact);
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
            execShizukuCommand(StrVault.d(24348, new byte[]{-86,84,90,79,68,-3,-55,37,86,9,-49}) + safeDpi + ";");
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
                        StrVault.d(35097, new byte[]{-104,-118,-9,112,36,122,58,68,-101,31,-70,-21}) + tDpi + StrVault.d(38680, new byte[]{-81,18,8,-127,-79,4,97,-122,89,-17,-28,-69,8,85,-66,75,80,99,-18,-92,28,1,89,125,-48,-94,63,-84,-14,-108,70,-92,-20,38,-91}) + tDpi + StrVault.d(42263, new byte[]{8,111,11,-75,-39,-117,-21,-112,113,-74,0,18,58,-120,-44}) +
                        buildUniversalRefreshLockCmd(hz)
                );
            } catch (Throwable ignored) {}
        });
    }

    private static String resolvePotatoFactorStr(int scalePct) {
        return OemPotatoGraphicsLib.resolveSmoothFactorStr(scalePct);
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
                    ShizukuManager.execCommand(baseOff + " " + exact);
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
                    ShizukuManager.execCommand(baseOff + " " + exact);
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
                    ShizukuManager.execCommand(baseOff + " " + exact);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    private static String buildUnifiedGameOverlayValue(
            boolean potatoOn, int potatoPct, boolean useAngle, boolean useGameMode,
            boolean fpsLockOn, int fpsLockVal, int maxTierHz) {
        String factorStr = potatoOn ? resolvePotatoFactorStr(potatoPct) : StrVault.d(9344, new byte[]{62,96,102,-95,-79,110,-126});
        int effectiveFps = fpsLockOn ? snapFpsToSystemTier(fpsLockVal) : maxTierHz;
        String useAnglePart = (potatoOn && useAngle) ? StrVault.d(12927, new byte[]{19,-74,-93,13,-85,-126,-56,33,-32,-29,16,-18,39,30}) : "";
        String loadingBoostPart = (useGameMode || fpsLockOn) ? StrVault.d(16510, new byte[]{80,94,51,-85,-45,-67,-42,3,-18,112,-20,-27,-30,-70,92,4,77,119,-102,19,103,-51,70}) : "";
        return StrVault.d(20093, new byte[]{35,6,104,-63,36,-46,-19,108,-28,-18,-15,39,-7,110,20,112,-65,27,-12,64,-55,-38,-3}) + factorStr + useAnglePart + StrVault.d(23676, new byte[]{17,7,99,-83,10}) + effectiveFps + loadingBoostPart
                + StrVault.d(27259, new byte[]{88,-87,71,38,-6,79,-51,11,116,-61,76,-67,-33,41,-5,62,-45,36,-20,9,-103,84,-6,27}) + factorStr + useAnglePart + StrVault.d(30842, new byte[]{113,-61,-36,58,67}) + effectiveFps;
    }

    private static void dispatchUnifiedGameInterventionLocked(
            final boolean potatoOn, final int potatoPct, final boolean useAngle, final boolean useGameMode,
            final boolean fpsLockOn, final int fpsLockVal) {
        final int maxTierHz = getMaxSupportedFpsTier();
        final String factorStr = potatoOn ? resolvePotatoFactorStr(potatoPct) : StrVault.d(34425, new byte[]{-68,11,-113,-128,-124,53,-116});
        final int effectiveFps = fpsLockOn ? snapFpsToSystemTier(fpsLockVal) : maxTierHz;
        final String modeOverlay = buildUnifiedGameOverlayValue(
                potatoOn, potatoPct, useAngle, useGameMode, fpsLockOn, effectiveFps, maxTierHz);

        stretchExecutor.execute(() -> {
            try {
                if (!ShizukuManager.isPermissionGranted()) return;
                StringBuilder cmd = new StringBuilder();
                cmd.append(StrVault.d(38008, new byte[]{18,15,-113,94,-49,-120,37,125,3,123,-40,-77,-87,-42,-85,-73,31,110,58,-56,61,-69,-84,126,-68,59,102,-27,71,-41,-28}));
                cmd.append(StrVault.d(41591, new byte[]{-94,-26,-98,-89,43,68,-89,12,23,55,-81,47,-48,-47,-63,26,-115,82,-36,-68,-114,99,-103,80,55,-77,-60,-63,-126,94,37,100,-37,102,34,118,84,17,-52,-16,-24,-105,98,-98,-31,32,-5,67,9,-63,51,-105,65,-93,83,-19,-6,-74,79,12,69,-107,119,-100,-97,-83,-62,-44,-90,114,-33,119,117,56,79,90,-53,-56,-1,109,-24,38,-1,-4,97,15,-41,-96,21,-58,-124,-67,55,-119,-63,-115,22,-38,-31,26,-93,27,-44,-123,-32,7,-51,-68,55,-65,75,-73,-2,-123,119,-22,41,-72,26,-77,41,-20,-99,77,3,-37,-17,-78,-105,111,35,58,-50,97,84,-44,6,-72,68,-106,-67,7}));
                cmd.append(StrVault.d(45174, new byte[]{69,-99,31,22,57,-121,125,47,-29,-18,-71,57,-65,114,-76,-118,79,94,95,-58,103,111,109,-72,37,99,114,-37,-113,93,96,30,-128,-127,38,24,-52,-56,75,36,107,79,-5,-115,-109,-43,-67,-91,-31,-65,-126,-67,-32,-128,104,-104,102,48,-27,15,-84,-50,10,74,-13,81,57,-67,107,106,118,41,63,84,-26,-90,23,18,-94,-101,14,3,-71,38,99,-50,-121,-121,-20,115,24,46,-99,26,21,30,46,115,121,1,79,6,-13,75,10,-114}));
                cmd.append(StrVault.d(48757, new byte[]{103,93,62,59,116,91}));

                if (!potatoOn && !fpsLockOn) {
                    String exactRef = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.REFRESH_KEYS);
                    cmd.append(!exactRef.isEmpty() ? exactRef : OemRefreshUnlockLib.buildRefreshResetShellCmd()).append(" ");
                    cmd.append(StrVault.d(52340, new byte[]{23,-66,-84,124,-116,8,80,-125,115,55,127,31,-103,96,23,115,-48,-50,-70,-33,-94,86,15,-121,13,-9,-50,123,-39,109,30,-25,15,-106,112,-3,-4,-38,-128,126,85,91,63,68,21,-17,-111,68,34,-55,-109,53,110,-54,108,-5,-103,42,113,-50,-114,-12,101,12,-69,41,-10}));
                    cmd.append(StrVault.d(55923, new byte[]{20,83,15,28,17,-69,122,-125,70,25,7,-61,62,40,105,-68,-51,-22,24,-48,116,45,-123,72,-98,127,-14,111,-59,-11,80,-39,-1,-83,-114,-115,5,-37,42,114,-60,-21,-1,-5,-51,92,-126,-83,-40,19,-119,-61,-49,-1,-16,-25,71,118,127,26,-118,87,0,14,-46,-20,46,85,103}));
                    cmd.append(StrVault.d(59506, new byte[]{-108,-34,-91,46,97,-95,18,-49,38,115,-76,111,-29,37,9,86,-90,62,-44,18,61,-9,96,-50,-25,-25,-81,74,89,1,-114,40,92,-110,-32,64,24,-105,46,-70,8,119,43,-119,-38,-55,-2,-52,4,51,-125,-42,63,-102,31,-112,106,108,-72,10,60,-31}));
                    cmd.append(StrVault.d(5089, new byte[]{114,113,-38,91,113,111,-18,111,-14,-61,36,40,81,75,-71,50,-80,-97,101,60,-59,-22,1,43,74,-37,89,24,-8,-37,-67,-4,-63,-39,-63,-71,63,94,-99,-106,-81,35,54,-101,99,-65,-82,-79,-94,-96,-78,-117,96,121,-125,127}));
                    cmd.append(OemPotatoGraphicsLib.buildSmoothPotatoPropsCmd(false, false, 100));
                    cmd.append(StrVault.d(8672, new byte[]{-69,19,-39,-90,-61,-92,-67,-122,-41,-40,-119,104,-36,51,112,117,-22,-63,44,3,66,-54,-113,105,90,23,-113,76}));
                    cmd.append(StrVault.d(12255, new byte[]{-51,117,-29,-56,-86,-50,-15,120,-40,17,59,-99,-23,-122,-6,-59,108,114,-40,-35,-45,-82,20,20,-89,-69,-65,-106,86,72,49,-50,-110,-85,105,82,47,43,96,-9,-30,-84,24,69,124,-33,-121,120,80,120,36,94}));
                    cmd.append(StrVault.d(15838, new byte[]{-95,-84,86,-99,20,64,44,-96,-22,-8,60,13,-17,28,-47,21,90,-99,-40,-102,48,20,35,39,-110,-59,119,-13,55,22,120,108,-124}));
                    cmd.append(StrVault.d(19421, new byte[]{123,-32,-78,-60,-90,-97,105,11,117,-116,123,-80,-28,-70,-96,83,118,-55,-40,96,76,-13,107,-77,8,37,85,-126,40,107,5,16,-16,115,119,82,88,105,-113,-92,33}));
                    cmd.append(StrVault.d(23004, new byte[]{20,89,-122,106,-56,-77,79,-118,-68,103,-88,65,125,59,38,46,-64,56,-11,101,66,31,-96,41,97,-85,-90,-7,-117,63,-11,90,-107,-69,-116,-71,38,51,96,-114,-111,16,79,109,116}));
                    cmd.append(StrVault.d(26587, new byte[]{20,-38,-93,-25,-79,-91,-61,48,-123,108,105,64,-95,-105,-106,66}));
                    ShizukuManager.execCommand(cmd.toString());
                    return;
                }

                cmd.append(StrVault.d(30170, new byte[]{71,-120,-75,-11,117,-71,78,-24,4,-90,-56,-37,114,-99,-56,23,-117,10,-128,-127,98,-62,-83,-88,-102,61,-89,86,43,-115,98,18,34,-22,9,-117,-93,27,-110,9,43,31,-7,2,-31,-115,-124,-54,45,-43,39,-31,-105,-29,-7,83,-113,-82,121,96,34,-14,-117,46,63,-3}));
                cmd.append(StrVault.d(33753, new byte[]{125,31,9,-39,40,99,-52,-115,4,-99,57,79,-94,46,-78,-102,-75,-3,-18,-101,124,-67,-103,102,66,-8,124,50,-79,44,-84,31,7,-51,-45,123,76,111,71,-46,-93,110,-83,99,-110,-46,8,-45,-111,7,48,4,-63,-80,-23,87,-96,84,-99,47,-30,-10,-80,-60,22,17,-2,-64,105,98,-104,-46,0,78,-127,-67}));

                if (potatoOn && useAngle) {
                    cmd.append(StrVault.d(37336, new byte[]{-74,-122,-125,114,59,-34,-120,-73,-40,-56,-94,61,-20,66,114,-103,110,17,109,-24,27,8,-25,-89,84,87,47,79,-83,86,-114,-17,57,54,110,-91,64,-19,-94,74,-51,-45,96,-20,-73,-60,-4,-91,-38,-53,-31,38,119,-4,19,-97,-125,25,0,-113,-75,10,47,-15,-40,-125,126,94,-101,70,64,105,-37,-118,27,-97,106,77,-9,-70,80,-65,-47,69,-29,-118,-40,-85,-83,122,-37,54,-108,79,89,-17,33,112,54,72,84,-85,-113,-73,38,-105,85,-48}));
                    cmd.append(StrVault.d(40919, new byte[]{17,87,-59,-49,-30,92,-110,87,-11,-49,61,-109,41,-97,-108,-23,-106,22,-23,24,-17,-67,-31,20,-81,-52,-2,70,91,-125,-105,-62,-90,-120,-64,-25,76,12,-73,-103,15,17,41,-85,-12,54,-77,111,-82,-54,3,-121,-57,16,14,26,-88,13,73,-40,-70}));
                    cmd.append(StrVault.d(44502, new byte[]{71,81,11,-49,72,8,-3,-85,28,-103,-30,-17,-98,-14,105,-59,116,81,-122,23,-113,105,115,33,-55,15,-104,-114,30,-30,33,93,-2,33,-118,-43,-111,17,-52,-92,-24,-66,100,-113,118,94,-76,71,42,-87,91,-116,-17,27,40,30}));
                    cmd.append(StrVault.d(48085, new byte[]{-86,126,33,-33,-42,-101,36,96,-64,-70,111,-64,76,-89,-67,82,8,-18,-22,-15,123,78,-29,-76,-67,123,-80,107,-3,-34,64,-3,24,106,-27,-111,-36,-47,86,17,76,11,39,-103,-22,55,37,62,-22,102,18,-39,-68,-11,118,92,93,73,-47,-62,78,16,-8,-85,-119,-28,116,-101,-125,31,86,-11}));
                    cmd.append(StrVault.d(51668, new byte[]{-43,-125,35,48,8,45,123,97,97,-118,8,114,8,85,-33,110,47,44,-48,125,54,-19,19,64,68,4,-22,86,-87,-41,49,-117,71,-63,90,121,21,23,-16,30,-71,87,-52,45,43,-76,41,114,-69,120,-58,62,-23,122,111,-31,-95,-50,112,-126,-103,-23,19,-119,53,-40,-65,-66,68,88,33,36,120,-125}));
                } else {
                    cmd.append(StrVault.d(55251, new byte[]{-54,-85,-11,-99,101,-82,-117,72,-92,26,-102,-53,-77,-29,-34,19,-56,-54,-33,-92,85,87,-36,54,-32,-85,119,79,-123,-62,-57,114,9,53,121,17,-63,-50,-37,76,58,108,2,-18,-43,69,39,-116,-58,97,-42,-68,-63,69,-76,64,88,116,-108,36,-47,-71,27,-94,105,102,35}));
                    cmd.append(StrVault.d(58834, new byte[]{105,-90,115,66,-3,102,41,-119,-72,39,-31,-41,-37,15,52,-120,-112,30,-3,-35,1,56,105,-36,61,32,-86,42,28,103,54,62,-22,-31,30,116,-36,36,-11,75,31,86,58,-25,28,-35,80,-59,-51,114,-43,-55,-42,-107,21,101,36,62,-68,50,-114,81,-32,24,34,-28,-8,110,122}));
                }

                cmd.append(StrVault.d(4417, new byte[]{22,-37,-112,62,91,59,-77,-79,8,18,-123,59,-60,93,-17,-124,-93,-64,43,-9,-109,-126,39,-49,109,-3,93,-86}));
                cmd.append(StrVault.d(8000, new byte[]{112,-111,-73,-94,-41,-16,88,96,-10,75,-49,36,-97,-128,-55,51,-86,-128,12,-42,96,-9,-82,-81,30,66,17,-124,-65,86,122,99,-23,-44,-6,20,-7})).append(modeOverlay).append(StrVault.d(11583, new byte[]{-122,-92,118,4,15,5,2,120,84,117,-67,45,9,23,-113}));
                cmd.append(StrVault.d(15166, new byte[]{126,4,-96,-67,-41,-82,65,-57,-10,91,-124,-47,117,-46,-19,-67,-64,55,-32,-125,-26,57,93,83,-66,51,-120,4,43,-46,64,-26,54,-117,-70,127,106,-72,108,-22,-119,111,83,76}));
                cmd.append(StrVault.d(18749, new byte[]{59,0,-32,-119,4,117,28,4,-126,-111,95,-7,80,-115,-2,67,20,-57,-10,-67,10,77,-95,77,36,-67,25,-63,23,96,-122,39,32,-71})).append(factorStr).append(StrVault.d(22332, new byte[]{-89,-79,-79,107,93,67,-34})).append(effectiveFps).append(StrVault.d(25915, new byte[]{-72,-69,116,-5,-125,-49,-28,67,-99,5,26,99,-31,17,11,-24,48,-56,49}));
                cmd.append(StrVault.d(29498, new byte[]{-96,101,56,59,-96,-117,24,-95,-94,8,-39,-95,-18,78,-53,-6,125,73,44,-65,33,-1,36,12,127,-51,-57,-107,62,85,-25,122,74,-59})).append(factorStr).append(StrVault.d(33081, new byte[]{-69,39,53,76,-24,-87,68})).append(effectiveFps).append(StrVault.d(36664, new byte[]{116,-51,-4,-108,-18,-98,-84,127,-69,-51,60,27,-8,9,0,79,-28,26,120}));
                cmd.append(StrVault.d(40247, new byte[]{-92,111,103,-84,73,117,-89,34,118,-44,125,-93,121,-11,82,-44,92,90,-124})).append(factorStr).append(StrVault.d(43830, new byte[]{108,38,16,118,105,0,99,-77,-36,-27,-91,40,-62,-14,38,-78,31,-2,-106}));
                cmd.append(StrVault.d(47413, new byte[]{-102,-58,-16,-88,1,109,90,15,103,-33,-96,-108,3,-53,61,-89,-2,-34,-72,95,52,47,74,95,72,115,100,-100,61,98,-9,-127,-112,-124,70,-86,20,97,-75,18,104,-9,-49,-65}));
                cmd.append(StrVault.d(50996, new byte[]{40,19,-16,64,2,-107,2,0,17,-101,12,46,36,70,99,120,112,26,-66,-55,93,-119,-22,-127,-79,97,42,-128,-93,-67,110,97,36,-9,-85,116,-128,-12,66,26,-46,-67,55,57,127,-118,2}));
                cmd.append(StrVault.d(54579, new byte[]{-91,-96,-103,8,-80,-82,72,56,-90,3,-30,60,60,39,47,-99,76}));

                boolean smoothEdges = true;
                if (appContext != null) {
                    smoothEdges = appContext.getSharedPreferences(StrVault.d(58162, new byte[]{110,112,-121,62,102,-126,97,-88,-82,8,74,72,-19,21}), Context.MODE_PRIVATE)
                            .getBoolean(StrVault.d(3745, new byte[]{86,107,117,-128,79,-6,82,28,3,43,64,46,-83,-3,-92,-60,-112,-69}), true);
                }
                cmd.append(OemPotatoGraphicsLib.buildSmoothPotatoPropsCmd(potatoOn, smoothEdges, potatoPct));
                OemSettingsSnapshotLib.captureMissingFactoryValues(appContext, OemSettingsSnapshotLib.REFRESH_KEYS);
                // Apply OEM-specific refresh unlock (Realme/OPPO: min=1 -> effectiveFps; all others: 100% hard lock to effectiveFps!)
                cmd.append(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(effectiveFps));

                ShizukuManager.execCommand(cmd.toString());
            } catch (Throwable ignored) {}
        });
    }

    public static boolean applyAnglePotatoGraphics(int scalePct, boolean useAngle, boolean useGameMode) {
        return applyAnglePotatoGraphics(scalePct, useAngle, useGameMode, true);
    }

    public static boolean applyAnglePotatoGraphics(int scalePct, boolean useAngle, boolean useGameMode, boolean smoothEdges) {
        if (!NativeGuard.isSessionActive()) return false;
        if (!NetGate.requireOnline(appContext)) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;

        final int cleanPct = OemPotatoGraphicsLib.normalizeCleanPotatoPct(scalePct);
        boolean fpsOn = false;
        int fpsVal = getMaxSupportedFpsTier();
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(7328, new byte[]{-72,-113,64,69,-50,91,-115,-25,82,10,45,-6,15,70}), Context.MODE_PRIVATE);
            fpsOn = p.getBoolean(StrVault.d(10911, new byte[]{77,32,30,113,124,-33,-51,-118,-126,-110,78,81,-95,20,87}), false)
                    && getAvailableFpsTiers().length > 1;
            fpsVal = snapFpsToSystemTier(p.getInt(StrVault.d(14494, new byte[]{-75,-55,112,-9,-47,2,-50,11,123,103,95,61,73,-31}), fpsVal));
            p.edit()
                    .putBoolean(StrVault.d(18077, new byte[]{-73,84,-74,13,-46,80,-120,-124,-60,87,124,14,43,-54,-128,16,-8,74,-55}), true)
                    .putInt(StrVault.d(21660, new byte[]{40,49,-68,-51,116,14,27,82,-19,23,95,-30,34,11,-74,6}), cleanPct)
                    .putBoolean(StrVault.d(25243, new byte[]{-85,75,-126,111,-108,-38,-67,-107,-7,28,-99,19,-83,66,71}), useAngle)
                    .putBoolean(StrVault.d(28826, new byte[]{40,66,-12,47,-15,104,105,-17,-116,-86,-73,-66,59,-31,-100,-61,35}), useGameMode)
                    .putBoolean(StrVault.d(32409, new byte[]{-48,45,22,63,-127,62,-73,51,20,98,95,9,118,-85,-83,-74,-104,-68}), smoothEdges)
                    .commit();
        }
        dispatchUnifiedGameInterventionLocked(true, cleanPct, useAngle, useGameMode, fpsOn, fpsVal);
        return true;
    }

    public static void resetAnglePotatoGraphics() {
        boolean fpsOn = false;
        int fpsVal = getMaxSupportedFpsTier();
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(35992, new byte[]{25,-11,-11,-109,116,-76,88,120,36,-45,-101,-49,-74,-96}), Context.MODE_PRIVATE);
            fpsOn = p.getBoolean(StrVault.d(39575, new byte[]{-41,-86,-66,-66,-86,-28,102,-7,44,77,99,-79,-110,47,-39}), false)
                    && getAvailableFpsTiers().length > 1;
            fpsVal = snapFpsToSystemTier(p.getInt(StrVault.d(43158, new byte[]{36,63,-96,33,-101,-18,49,120,-106,22,26,125,-104,108}), fpsVal));
            p.edit().putBoolean(StrVault.d(46741, new byte[]{22,-114,-58,-124,-68,33,51,-25,-122,54,-98,110,-108,72,55,-106,53,37,8}), false).commit();
        }
        dispatchUnifiedGameInterventionLocked(false, 100, false, false, fpsOn, fpsVal);
    }

    /**
     * Requests a display refresh mode supported by the current device/OEM.
     * - Realme/OPPO/OnePlus: min_refresh_rate=1, peak_refresh_rate=targetHz
     * - All other phones: 100% lock min=targetHz, peak=targetHz + OEM keys + Game Overlay
     */
    public static boolean applyGameFpsLock(int targetFps) {
        if (targetFps <= 0) {
            resetGameFpsLock();
            return true;
        }
        // Never apply a synthetic 60 Hz "lock" on devices where Android
        // reports no higher fixed refresh mode.
        int[] supportedModes = getAvailableFpsTiers();
        if (supportedModes == null || supportedModes.length <= 1) return false;
        if (!NativeGuard.isSessionActive()) return false;
        if (!NetGate.requireOnline(appContext)) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;

        final int safeFps = snapFpsToSystemTier(targetFps);
        boolean potatoOn = false;
        int potatoPct = 50;
        boolean useAngle = true;
        boolean useGameMode = true;
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(50324, new byte[]{96,-86,-3,97,87,-46,-69,63,101,-63,26,-121,91,125}), Context.MODE_PRIVATE);
            potatoOn = p.getBoolean(StrVault.d(53907, new byte[]{26,97,63,118,63,-106,-100,35,-13,34,-13,-97,-62,69,-100,-128,-65,85,-107}), false);
            potatoPct = p.getInt(StrVault.d(57490, new byte[]{2,-44,99,117,43,-93,11,-94,22,-97,-88,9,-109,62,-74,-6}), 50);
            useAngle = p.getBoolean(StrVault.d(61073, new byte[]{119,23,11,-47,59,-17,67,45,8,-5,44,74,119,119,37}), true);
            useGameMode = p.getBoolean(StrVault.d(6656, new byte[]{111,33,86,30,-125,-77,-40,32,126,-55,8,-109,-70,-119,-114,83,-122}), true);
            p.edit()
                    .putBoolean(StrVault.d(10239, new byte[]{58,-47,59,96,-114,1,12,-84,-6,-102,119,-30,-102,58,-86}), true)
                    .putInt(StrVault.d(13822, new byte[]{89,77,-57,104,58,-128,15,30,16,-33,22,-104,-5,124}), safeFps)
                    .commit();
        }
        dispatchUnifiedGameInterventionLocked(potatoOn, potatoPct, useAngle, useGameMode, true, safeFps);
        return true;
    }

    public static void resetGameFpsLock() {
        boolean potatoOn = false;
        int potatoPct = 50;
        boolean useAngle = true;
        boolean useGameMode = true;
        if (appContext != null) {
            SharedPreferences p = appContext.getSharedPreferences(StrVault.d(17405, new byte[]{-27,61,-46,93,42,41,6,-35,-118,-27,-7,116,-101,-43}), Context.MODE_PRIVATE);
            potatoOn = p.getBoolean(StrVault.d(20988, new byte[]{25,21,39,-76,-90,40,-94,77,-91,-1,-27,-33,1,104,-10,7,-125,46,74}), false);
            potatoPct = p.getInt(StrVault.d(24571, new byte[]{111,63,-25,52,118,43,-114,33,-83,11,55,-23,-73,-24,-59,69}), 50);
            useAngle = p.getBoolean(StrVault.d(28154, new byte[]{-87,-122,-69,118,-44,126,17,9,-99,-87,-55,18,91,41,-68}), true);
            useGameMode = p.getBoolean(StrVault.d(31737, new byte[]{-20,17,-29,0,-78,124,63,-36,66,-28,-96,-95,52,-47,17,71,71}), true);
            p.edit()
                    .putBoolean(StrVault.d(35320, new byte[]{-92,118,75,-88,-66,37,-8,-69,-55,113,-58,-108,4,0,79}), false)
                    .putInt(StrVault.d(38903, new byte[]{59,110,-88,18,-28,22,-22,91,7,58,63,-39,63,-34}), 0)
                    .commit();
        }
        if (!potatoOn) {
            stretchExecutor.execute(() -> {
                try {
                    if (!ShizukuManager.isPermissionGranted()) return;
                    String exactRef = OemSettingsSnapshotLib.buildExactRestoreShellCmd(appContext, OemSettingsSnapshotLib.REFRESH_KEYS);
                    ShizukuManager.execCommand(!exactRef.isEmpty() ? exactRef : OemRefreshUnlockLib.buildRefreshResetShellCmd());
                } catch (Throwable ignored) {}
            });
        }
        dispatchUnifiedGameInterventionLocked(potatoOn, potatoPct, useAngle, useGameMode, false, 0);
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
        return StrVault.d(38231, new byte[]{28,-83,8,50}) + availAfterMb + "|" + totalMb;
    }

    public static String runSmartDeviceScan(Context ctx) {
        return StrVault.d(41814, new byte[]{73,24,112,110,-33,-88,114,-110}) + (isTabletDeviceMode ? StrVault.d(45397, new byte[]{114,-76,-16,96,26,83,99,88,5}) : (isBudgetDeviceHardware ? StrVault.d(48980, new byte[]{-5,-12,-17,-2,-124,-123,-71,69,81,-106,116,-69,41,65,14,-89}) : StrVault.d(52563, new byte[]{55,-124,116,-75,-56}))) + "|" + getNativeShortSide();
    }
}
