package com.teleport.so2;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class TeleportApp extends Application {

    private static volatile TeleportApp instance;

    public static TeleportApp getInstance() {
        return instance;
    }

    private static volatile String prewarmGuardReason = null;
    private static volatile String prewarmUiHtml = null;

    public static String getPrewarmGuardReason() { return prewarmGuardReason; }
    public static String getPrewarmUiHtml() { return prewarmUiHtml; }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        installSafeCrashLogger();
        NetGate.init(this);
        ensureCacheDirectories();
        startTurboPrewarm();
    }

    private void startTurboPrewarm() {
        Thread t = new Thread(() -> {
            try {
                String reason = NativeGuard.enforceOrGetReason(TeleportApp.this);
                prewarmGuardReason = reason;
                if (StrVault.d(35772, new byte[]{-122,-108}).equals(reason)) {
                    SecurityShield.startBackgroundGuard(TeleportApp.this);
                    PackageDeltaWatch.start(TeleportApp.this);
                    ServerPulseGuard.start(TeleportApp.this);
                    DeviceHardwareCatalogLib.init(TeleportApp.this);
                    TeleportEngine.init(TeleportApp.this);
                    ShizukuManager.prewarm(TeleportApp.this);
                }
            } catch (Throwable ignored) {}
        }, StrVault.d(39355, new byte[]{82,34,-21,-49,12,122,65}));
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private void ensureCacheDirectories() {
        try {
            File uiCache = new File(getCacheDir(), StrVault.d(42938, new byte[]{122,-53,-56,-93,3,-128,-75,119,80,-8,-63,7}));
            if (!uiCache.exists()) {
                uiCache.mkdirs();
            }

        } catch (Throwable ignored) {
        }
    }

    private void installSafeCrashLogger() {
        final Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File logFile = new File(getFilesDir(), StrVault.d(46521, new byte[]{16,38,-87,6,-27,-47,-83,-54,-19,64,-62,-8,-112,35}));
                StringBuilder sb = new StringBuilder();
                sb.append(StrVault.d(50104, new byte[]{-86,71,-124,93,77,103,98,-90})).append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                        .append(StrVault.d(53687, new byte[]{36,-10,-23,20,-24,13})).append(Build.VERSION.SDK_INT).append(StrVault.d(57270, new byte[]{-57,101}));
                sb.append(StrVault.d(60853, new byte[]{-85,-8,-4,-82,114,-80,-20,45})).append(thread != null ? thread.getName() : StrVault.d(6436, new byte[]{-120,126,23,-114,-14,-1,125})).append("\n");
                sb.append(StrVault.d(10019, new byte[]{-21,-78,10,-93,62,-39,-59})).append(throwable != null ? throwable.toString() : StrVault.d(13602, new byte[]{-13,-84,20,-118})).append("\n");
                if (throwable != null) {
                    for (StackTraceElement el : throwable.getStackTrace()) {
                        sb.append(StrVault.d(17185, new byte[]{-31,-94,-123,-44,40})).append(el.toString()).append("\n");
                    }
                }
                try (FileOutputStream fos = new FileOutputStream(logFile, false)) {
                    fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
            if (defaultHandler != null) {
                defaultHandler.uncaughtException(thread, throwable);
            }
        });
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            try {
                LiquidGlassCatalog.clearOutlineCache();
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        try {
            LiquidGlassCatalog.clearOutlineCache();
        } catch (Throwable ignored) {}
    }

    public static File getUiCacheDir(Context context) {
        File dir = new File(context.getCacheDir(), StrVault.d(20768, new byte[]{117,-49,66,-92,-71,-58,91,115,-86,67,-8,-40}));
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }
}
