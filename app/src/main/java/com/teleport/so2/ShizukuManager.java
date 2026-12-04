package com.teleport.so2;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuProvider;

public class ShizukuManager {

    public static final int REQ_ALREADY_GRANTED = 0;
    public static final int REQ_DIALOG_LAUNCHED = 1;
    public static final int REQ_BINDER_DEAD = 2;
    public static final int SHIZUKU_PERM_REQ_CODE = 1001;

    public interface StateListener {
        void onShizukuStateChanged(boolean binderAlive, boolean permissionGranted, boolean explicitDeny);
    }

    private static volatile ShizukuExecutor sharedExecutor;
    private static volatile Context appCtxRef;
    private static volatile IBinder grantedBinderRef;
    private static volatile StateListener uiStateListener;
    private static volatile long lastPermRequestMs = 0L;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean listenersRegistered = new AtomicBoolean(false);
    // All shell work is serialized off the UI thread; Binder/process waits must never block rendering.
    private static final ExecutorService SHELL_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Teleport-Shizuku");
        t.setDaemon(true);
        return t;
    });

    private static IBinder safeGetBinder() {
        try {
            return Shizuku.getBinder();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void dispatchCurrentPermissionState(final boolean explicitDeny) {
        // Permission callbacks can arrive while the Shizuku Binder is restarting.
        // Never publish a connected/granted state from the callback result alone.
        boolean binderAlive = isBinderAlive();
        boolean granted = binderAlive && isPermissionGranted();
        dispatchUiState(binderAlive, granted, explicitDeny && !granted);
    }

    private static void dispatchUiState(final boolean binderAlive, final boolean granted, final boolean explicitDeny) {
        final StateListener l = uiStateListener;
        if (l == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { l.onShizukuStateChanged(binderAlive, granted, explicitDeny); } catch (Throwable ignored) {}
        } else {
            MAIN_HANDLER.post(() -> {
                StateListener cur = uiStateListener;
                if (cur != null) {
                    try { cur.onShizukuStateChanged(binderAlive, granted, explicitDeny); } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static final Shizuku.OnBinderReceivedListener BINDER_RECEIVED_LISTENER = () -> {
        ShizukuExecutor ex = sharedExecutor;
        if (ex != null) ex.resetConnectionState();
        dispatchCurrentPermissionState(false);
    };

    private static final Shizuku.OnBinderDeadListener BINDER_DEAD_LISTENER = () -> {
        grantedBinderRef = null;
        ShizukuExecutor ex = sharedExecutor;
        if (ex != null) ex.resetConnectionState();
        dispatchUiState(false, false, false);
    };

    private static final Shizuku.OnRequestPermissionResultListener PERM_RESULT_LISTENER = (reqCode, grantResult) -> {
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            grantedBinderRef = safeGetBinder();
            ShizukuExecutor ex = sharedExecutor;
            if (ex != null) ex.resetConnectionState();
            dispatchCurrentPermissionState(false);
        } else {
            grantedBinderRef = null;
            dispatchUiState(isBinderAlive(), false, true);
        }
    };

    public static void setUiStateListener(StateListener listener) {
        uiStateListener = listener;
    }

    public static void onAndroidPermissionResult(int requestCode, int[] grantResults) {
        if (requestCode != SHIZUKU_PERM_REQ_CODE) return;
        boolean ok = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (ok) {
            grantedBinderRef = safeGetBinder();
            ShizukuExecutor ex = sharedExecutor;
            if (ex != null) ex.resetConnectionState();
            dispatchCurrentPermissionState(false);
        } else {
            grantedBinderRef = null;
            dispatchUiState(isBinderAlive(), false, true);
        }
    }

    public static void init(Context context) {
        if (context != null) {
            appCtxRef = context.getApplicationContext();
        }
        if (appCtxRef != null && sharedExecutor == null) {
            synchronized (ShizukuManager.class) {
                if (sharedExecutor == null) {
                    sharedExecutor = new ShizukuExecutor(appCtxRef);
                }
            }
        }
        if (listenersRegistered.compareAndSet(false, true)) {
            try { Shizuku.addBinderReceivedListenerSticky(BINDER_RECEIVED_LISTENER); } catch (Throwable ignored) {}
            try { Shizuku.addBinderDeadListener(BINDER_DEAD_LISTENER); } catch (Throwable ignored) {}
            try { Shizuku.addRequestPermissionResultListener(PERM_RESULT_LISTENER); } catch (Throwable ignored) {}
        }
    }

    public static ShizukuExecutor getSharedExecutor(Context context) {
        init(context);
        return getExecutor();
    }

    public static void prewarm(Context context) {
        init(context);
        final Context app = context != null ? context.getApplicationContext() : appCtxRef;
        SHELL_EXECUTOR.execute(() -> {
            try {
                if (!isBinderAlive()) tryRequestBinder(app);
                if (isPermissionGranted()) {
                    ShizukuExecutor exec = getExecutor();
                    if (exec != null) exec.executeCommand(StrVault.d(36893, new byte[]{-54,2,120,33}));
                }
            } catch (Throwable ignored) {}
        });
    }

    private static ShizukuExecutor getExecutor() {
        if (sharedExecutor == null) {
            Context appCtx = appCtxRef != null ? appCtxRef : TeleportApp.getInstance();
            if (appCtx != null) {
                init(appCtx);
            }
        }
        return sharedExecutor;
    }

    public static boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Actively asks ShizukuProvider to re-deliver the Shizuku binder when the user
     * started Shizuku or granted permission after Teleport PRO was already open.
     */
    public static void tryRequestBinder(Context ctx) {
        Context c = (ctx != null) ? ctx.getApplicationContext() : (appCtxRef != null ? appCtxRef : TeleportApp.getInstance());
        if (c == null) return;
        try {
            if (Shizuku.pingBinder()) return;
        } catch (Throwable ignored) {}
        try {
            ShizukuProvider.requestBinderForNonProviderProcess(c);
        } catch (Throwable ignored) {}
    }

    public static boolean isPermissionGranted() {
        try {
            if (!Shizuku.pingBinder()) {
                grantedBinderRef = null;
                return false;
            }
            if (Shizuku.isPreV11()) {
                Context c = appCtxRef != null ? appCtxRef : TeleportApp.getInstance();
                if (c != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    return c.checkSelfPermission(ShizukuProvider.PERMISSION) == PackageManager.PERMISSION_GRANTED;
                }
                return false;
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                grantedBinderRef = safeGetBinder();
                return true;
            }
            // Guard against brief stale-permission race right after OnRequestPermissionResultListener(GRANTED)
            IBinder live = safeGetBinder();
            if (live != null && live == grantedBinderRef && live.pingBinder()) {
                return true;
            }
            return false;
        } catch (Throwable e) {
            return false;
        }
    }

    public static int requestPermissionSmart(Activity activity) {
        Context ctx = (activity != null) ? activity : (appCtxRef != null ? appCtxRef : TeleportApp.getInstance());
        init(ctx);
        if (isPermissionGranted()) {
            dispatchUiState(true, true, false);
            return REQ_ALREADY_GRANTED;
        }
        if (!isBinderAlive()) {
            tryRequestBinder(ctx);
            if (!isBinderAlive()) {
                return REQ_BINDER_DEAD;
            }
            if (isPermissionGranted()) {
                dispatchUiState(true, true, false);
                return REQ_ALREADY_GRANTED;
            }
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastPermRequestMs < 1200L) {
            return REQ_DIALOG_LAUNCHED;
        }
        lastPermRequestMs = now;

        Runnable reqTask = () -> {
            try {
                if (!Shizuku.pingBinder()) return;
                if (Shizuku.isPreV11()) {
                    if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        activity.requestPermissions(new String[]{ShizukuProvider.PERMISSION}, SHIZUKU_PERM_REQ_CODE);
                    }
                    return;
                }
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(SHIZUKU_PERM_REQ_CODE);
                } else {
                    grantedBinderRef = safeGetBinder();
                    dispatchUiState(true, true, false);
                }
            } catch (Throwable ignored) {}
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            reqTask.run();
        } else {
            MAIN_HANDLER.post(reqTask);
        }
        return REQ_DIALOG_LAUNCHED;
    }

    public static void requestPermissionIfNeeded() {
        requestPermissionSmart(null);
    }

    private static Method findNewProcessMethod() {
        try {
            Method m = Shizuku.class.getDeclaredMethod(
                    StrVault.d(40476, new byte[]{-42,79,84,70,-30,11,-48,-110,46,-102}),
                    String[].class,
                    String[].class,
                    String.class
            );
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            for (Method m : Shizuku.class.getDeclaredMethods()) {
                if (StrVault.d(44059, new byte[]{24,-102,95,58,-105,-52,90,59,-106,-16}).equals(m.getName()) && m.getParameterTypes().length == 3) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    /**
     * Direct Shizuku.newProcess execution merging stderr into stdout (zero pipe deadlock!)
     */
    public static ShizukuExecutor.CommandResult execDirectWithOutput(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return new ShizukuExecutor.CommandResult(false, -3, "Shizuku command rejected on UI thread");
        }
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return new ShizukuExecutor.CommandResult(false, -1, "");
        }
        Process process = null;
        try {
            Method newProcessMethod = findNewProcessMethod();
            if (newProcessMethod == null) {
                return new ShizukuExecutor.CommandResult(false, -1, "");
            }
            String merged = StrVault.d(47642, new byte[]{111,38}) + command + StrVault.d(51225, new byte[]{2,-56,-72,37,-49,-44,29,45});
            process = (Process) newProcessMethod.invoke(
                    null,
                    new String[]{StrVault.d(54808, new byte[]{53,65}), StrVault.d(58391, new byte[]{-96,87}), merged},
                    null,
                    null
            );
            if (process != null) {
                final Process procRef = process;
                final StringBuilder sb = new StringBuilder();
                Thread reader = new Thread(() -> {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(procRef.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (sb.length() > 0) sb.append("\n");
                            if (sb.length() < 8000) sb.append(line);
                        }
                    } catch (Throwable ignored) {}
                });
                reader.setDaemon(true);
                reader.start();

                boolean done = process.waitFor(6500, TimeUnit.MILLISECONDS);
                if (!done) {
                    try { process.destroyForcibly(); } catch (Throwable ignored) {}
                    return new ShizukuExecutor.CommandResult(false, -2, sb.toString().trim());
                }
                try { reader.join(350); } catch (InterruptedException ignored) {}
                int code = process.exitValue();
                return new ShizukuExecutor.CommandResult(code == 0, code, sb.toString().trim());
            }
        } catch (Throwable ignored) {
        } finally {
            if (process != null) {
                try { process.destroyForcibly(); } catch (Throwable ignored) {}
            }
        }
        return new ShizukuExecutor.CommandResult(false, -1, "");
    }

    public static boolean execDirectFallback(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) return false;
        ShizukuExecutor.CommandResult r = execDirectWithOutput(command);
        if (r != null && (r.success || r.exitCode == 0)) return true;
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return false;
        }
        Process process = null;
        try {
            Method newProcessMethod = findNewProcessMethod();
            if (newProcessMethod == null) return false;
            process = (Process) newProcessMethod.invoke(
                    null,
                    new String[]{StrVault.d(3974, new byte[]{97,4})},
                    null,
                    null
            );
            if (process != null) {
                try (OutputStream os = process.getOutputStream()) {
                    os.write((StrVault.d(7557, new byte[]{44,6}) + command + StrVault.d(11140, new byte[]{-53,75,-68,-112,16,-22,91,-8,-41,62,-93,112,-105,41,-24,13,-3,-24,123,-77,-67,-47,-127,112,59})).getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                boolean done = process.waitFor(6500, TimeUnit.MILLISECONDS);
                if (!done) {
                    try { process.destroyForcibly(); } catch (Throwable ignored) {}
                    return false;
                }
                return process.exitValue() == 0;
            }
        } catch (Throwable ignored) {
        } finally {
            if (process != null) {
                try { process.destroyForcibly(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    /** Executes once and returns the actual Shizuku shell result. Never retries an uncertain Binder call. */
    public static ShizukuExecutor.CommandResult execCommandResult(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return new ShizukuExecutor.CommandResult(false, -3, "Shizuku command rejected on UI thread");
        }
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return new ShizukuExecutor.CommandResult(false, -1, "Shizuku permission unavailable or command empty");
        }
        try {
            ShizukuExecutor exec = getExecutor();
            if (exec != null) {
                ShizukuExecutor.CommandResult result = exec.executeCommand(command);
                return result != null ? result : new ShizukuExecutor.CommandResult(false, -1, "No command result");
            }
            return execDirectWithOutput(command);
        } catch (Throwable error) {
            return new ShizukuExecutor.CommandResult(false, -2, "Execution state unknown; not retried");
        }
    }

    public static void execCommand(String command) {
        if (command == null || command.trim().isEmpty()) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            final String queuedCommand = command;
            SHELL_EXECUTOR.execute(() -> execCommand(queuedCommand));
            return;
        }
        try {
            if (!isPermissionGranted()) {
                return;
            }
            ShizukuExecutor exec = getExecutor();
            if (exec != null) {
                // ShizukuExecutor owns the single fallback path. Retrying here after
                // an uncertain Binder failure could execute a non-idempotent command twice.
                exec.executeCommand(command);
                return;
            }
            execDirectFallback(command);
        } catch (Throwable ignored) {}
    }

    public static String execCommandOutput(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) return "";
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return "";
        }
        ShizukuExecutor exec = getExecutor();
        if (exec != null) {
            try {
                ShizukuExecutor.CommandResult res = exec.executeCommand(command);
                return (res != null && res.output != null) ? res.output.trim() : "";
            } catch (Throwable ignored) {
                // Do not retry after an uncertain executor failure: the first command
                // may already have reached the shell service.
                return "";
            }
        }
        ShizukuExecutor.CommandResult direct = execDirectWithOutput(command);
        return (direct != null && direct.output != null) ? direct.output.trim() : "";
    }
}
