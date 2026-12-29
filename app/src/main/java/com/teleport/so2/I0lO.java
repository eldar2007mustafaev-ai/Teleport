package com.teleport.so2;

import com.teleport.so2.p4.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p0.*;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class I0lO extends Application {

    private static volatile I0lO instance;

    public static I0lO getInstance() {
        return instance;
    }

    private static volatile String prewarmGuardReason = null;

    public static String getPrewarmGuardReason() { return prewarmGuardReason; }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        SafeDiagLogger.init(this);
        AutoGraphicsProfile.init(this);
        installSafeCrashLogger();
        NetGate.init(this);
        ensureCacheDirectories();
        startTurboPrewarm();
    }

    private void startTurboPrewarm() {
        Thread t = new Thread(() -> {
            try {
                String reason = NativeGuard.enforceOrGetReason(I0lO.this);
                prewarmGuardReason = reason;
                if (StrVault.d(35772, new byte[]{-122,-108}).equals(reason)) {
                    SecurityShield.startBackgroundGuard(I0lO.this);
                    // v377: PackageDeltaWatch disabled (false E59 on user tools)
                    ServerPulseGuard.start(I0lO.this);
                    DeviceHardwareCatalogLib.init(I0lO.this);
                    TeleportEngine.init(I0lO.this);
                    ShizukuManager.prewarm(I0lO.this);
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
                sb.append(StrVault.d(50104, new byte[]{-86,71,-124,93,77,103,98,-90})).append(Build.MANUFACTURER).append(StrVault.k(1896674168, 1883034591, new byte[]{78})).append(Build.MODEL)
                        .append(StrVault.d(53687, new byte[]{36,-10,-23,20,-24,13})).append(Build.VERSION.SDK_INT).append(StrVault.d(57270, new byte[]{-57,101}));
                sb.append(StrVault.d(60853, new byte[]{-85,-8,-4,-82,114,-80,-20,45})).append(thread != null ? thread.getName() : StrVault.d(6436, new byte[]{-120,126,23,-114,-14,-1,125})).append(StrVault.m(1792428418, new byte[]{-128}));
                sb.append(StrVault.d(10019, new byte[]{-21,-78,10,-93,62,-39,-59})).append(throwable != null ? throwable.toString() : StrVault.d(13602, new byte[]{-13,-84,20,-118})).append(StrVault.m(49278471, new byte[]{3}));
                if (throwable != null) {
                    for (StackTraceElement el : throwable.getStackTrace()) {
                        sb.append(StrVault.d(17185, new byte[]{-31,-94,-123,-44,40})).append(el.toString()).append(StrVault.k(967508934, 98362560, new byte[]{94}));
                    }
                }
                try (FileOutputStream fos = new FileOutputStream(logFile, false)) {
                    fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
                String crashBlock = SafeDiagLogger.recordCrash(
                        I0lO.this,
                        thread != null ? thread.getName() : StrVault.d(43312, new byte[]{-120,102,98,-99}),
                        throwable
                );
                StringBuilder safeReport = new StringBuilder();
                safeReport.append(crashBlock);
                Intent errIntent = new Intent(I0lO.this, I0Ol.class);
                errIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                errIntent.putExtra(I0Ol.I1l0, safeReport.toString());
                startActivity(errIntent);
                Process.killProcess(Process.myPid());
                System.exit(10);
                return;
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
        // TRIM_MEMORY_UI_HIDDEN (20) fires on normal app switch — NOT low memory!
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level == TRIM_MEMORY_COMPLETE) {
            try {
                AutoGraphicsProfile.onMemoryPressure();
            } catch (Throwable ignored) {}
        }
        if (level == TRIM_MEMORY_RUNNING_LOW
                || level == TRIM_MEMORY_RUNNING_CRITICAL
                || level == TRIM_MEMORY_COMPLETE) {
            try {
                LiquidGlassCatalog.clearOutlineCache();
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        try {
            AutoGraphicsProfile.onMemoryPressure();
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
