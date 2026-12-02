package com.teleport.so2;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.webkit.WebView;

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
                if ("OK".equals(reason)) {
                    SecurityShield.startBackgroundGuard(TeleportApp.this);
                    PackageDeltaWatch.start(TeleportApp.this);
                    ServerPulseGuard.start(TeleportApp.this);
                    TeleportEngine.init(TeleportApp.this);
                    ShizukuManager.prewarm(TeleportApp.this);
                }
            } catch (Throwable ignored) {}
        }, "so2-prewarm");
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
    }

    private void ensureCacheDirectories() {
        try {
            File uiCache = new File(getCacheDir(), "so2_ui_cache");
            if (!uiCache.exists()) {
                uiCache.mkdirs();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                String processName = getProcessName();
                if (processName != null && !getPackageName().equals(processName)) {
                    WebView.setDataDirectorySuffix(processName.replaceAll("[^a-zA-Z0-9_]", "_"));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void installSafeCrashLogger() {
        final Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File logFile = new File(getFilesDir(), "last_crash.log");
                StringBuilder sb = new StringBuilder();
                sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                        .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
                sb.append("Thread: ").append(thread != null ? thread.getName() : "unknown").append("\n");
                sb.append("Error: ").append(throwable != null ? throwable.toString() : "null").append("\n");
                if (throwable != null) {
                    for (StackTraceElement el : throwable.getStackTrace()) {
                        sb.append("  at ").append(el.toString()).append("\n");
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

    public static File getUiCacheDir(Context context) {
        File dir = new File(context.getCacheDir(), "so2_ui_cache");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }
}
