package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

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
    private static volatile String lastDirectDiag = StrVault.k(1631428133, 1180186717, new byte[]{-119,0,-53,-1});
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean listenersRegistered = new AtomicBoolean(false);
    // All shell work is serialized off the UI thread; Binder/process waits must never block rendering.
    private static final ExecutorService SHELL_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, StrVault.x(42599, new byte[]{81,22,102,20,104,56,104,-29}, new byte[]{-10,-9,118,106,-37,18,105,-84}));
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

    private static final Shizuku.OnBinderReceivedListener BINDER_RECEIVED_LISTENER = () -> SHELL_EXECUTOR.execute(() -> {
        try {
            ShizukuExecutor ex = sharedExecutor;
            if (ex != null) ex.resetConnectionState();
            dispatchCurrentPermissionState(false);
        } catch (Throwable ignored) {}
    });

    private static final Shizuku.OnBinderDeadListener BINDER_DEAD_LISTENER = () -> {
        grantedBinderRef = null;
        SHELL_EXECUTOR.execute(() -> {
            try {
                ShizukuExecutor ex = sharedExecutor;
                if (ex != null) ex.resetConnectionState();
                try { TeleportEngine.onShizukuDisconnected(); } catch (Throwable ignored) {}
                dispatchUiState(false, false, false);
            } catch (Throwable ignored) {}
        });
    };

    private static final Shizuku.OnRequestPermissionResultListener PERM_RESULT_LISTENER = (reqCode, grantResult) -> SHELL_EXECUTOR.execute(() -> {
        try {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                grantedBinderRef = safeGetBinder();
                ShizukuExecutor ex = sharedExecutor;
                if (ex != null) ex.resetConnectionState();
                dispatchCurrentPermissionState(false);
            } else {
                grantedBinderRef = null;
                dispatchUiState(isBinderAlive(), false, true);
            }
        } catch (Throwable ignored) {}
    });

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
            Context appCtx = appCtxRef != null ? appCtxRef : I0lO.getInstance();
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
        Context c = (ctx != null) ? ctx.getApplicationContext() : (appCtxRef != null ? appCtxRef : I0lO.getInstance());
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
                Context c = appCtxRef != null ? appCtxRef : I0lO.getInstance();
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
        Context ctx = (activity != null) ? activity : (appCtxRef != null ? appCtxRef : I0lO.getInstance());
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
        // v309: never trigger the Shizuku system dialog at cold start or before
        // the license key is activated. Post-activation onboarding calls
        // requestPermissionSmart() explicitly at the proper step.
        if (!NativeGuard.isSessionActive()) return;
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
    private static boolean waitProcessSafe(Process process, long timeoutMs) {
        try {
            return com.teleport.so2.p0.ShizukuWaitFix.waitFor(process, timeoutMs, TimeUnit.MILLISECONDS);
        } catch (UnsupportedOperationException | AbstractMethodError | NoSuchMethodError ignored) {
            long deadline = SystemClock.elapsedRealtime() + timeoutMs;
            while (SystemClock.elapsedRealtime() < deadline) {
                try {
                    com.teleport.so2.p0.ShizukuWaitFix.safeExitCode(process);
                    return true;
                } catch (IllegalArgumentException notYet) { // covers IllegalThreadStateException (subclass) + Shizuku Process variant
                    try { Thread.sleep(25L); } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
            return false;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public static String getLastDiagnostic() {
        boolean alive = isBinderAlive();
        boolean perm = isPermissionGranted();
        int shUid = -1;
        int shVer = -1;
        try { if (alive) shUid = Shizuku.getUid(); } catch (Throwable ignored) {}
        try { if (alive) shVer = Shizuku.getVersion(); } catch (Throwable ignored) {}
        ShizukuExecutor ex = sharedExecutor;
        String svcDiag = (ex != null) ? ex.getLastDiag() : StrVault.m(500438207, new byte[]{-5,79,-12,22,78,-95,75});
        return StrVault.k(407525176, 340181157, new byte[]{-4}) + shVer + StrVault.x(42848, new byte[]{-22,7}, new byte[]{24,66,97}) + shUid + StrVault.m(1639183284, new byte[]{118,10,-5}) + (alive ? 1 : 0) + StrVault.k(400547369, 1921984434, new byte[]{-97,-36,101}) + (perm ? 1 : 0)
                + StrVault.x(42675, new byte[]{-73,112,-48}, new byte[]{-61,-55,-91,60}) + svcDiag + StrVault.m(65810210, new byte[]{-70,-64,-76,39,-13,-110,10}) + lastDirectDiag;
    }

    public static ShizukuExecutor.CommandResult execDirectWithOutput(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            lastDirectDiag = StrVault.k(1358115444, 1373724444, new byte[]{-34,25,124,38,-45,-119,22,-106,8});
            return new ShizukuExecutor.CommandResult(false, -3, StrVault.x(17447, new byte[]{-85,-17,-85,-43,-68,74,-22,-89,-52,-47,-86,-104,-73,30,56,-88,-123,5}, new byte[]{-50,-61,-51,-116,-23,-122,-124,56,-98,96,-48,-86,-104,10,-38,-116,116,-73,-34}));
        }
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            lastDirectDiag = !isPermissionGranted() ? StrVault.m(1221872956, new byte[]{50,-100,-12,-128,92,-26,-115,39,40,-127,-75}) : StrVault.k(1706020785, 1154853214, new byte[]{113,-107,-55,110,-38,73,-116,-62,1});
            return new ShizukuExecutor.CommandResult(false, -1, lastDirectDiag);
        }
        if (!NativeGuard.isIntegrityOk()
                || (!NativeGuard.isSessionActive() && !ShizukuExecutor.isPreAuthSafeHousekeepingCmd(command))) {
            lastDirectDiag = "session_req";
            return new ShizukuExecutor.CommandResult(false, -1, "session_req");
        }
        Process process = null;
        try {
            Method newProcessMethod = findNewProcessMethod();
            if (newProcessMethod == null) {
                lastDirectDiag = StrVault.x(51677, new byte[]{-7,-61,89,71,127,-39,-91,58,-92,119}, new byte[]{67,-62,55,96,115,-114,-17,98,-96,-103});
                return new ShizukuExecutor.CommandResult(false, -1, lastDirectDiag);
            }
            String cleanCmd = command.trim();
            while (cleanCmd.endsWith(StrVault.m(1918668614, new byte[]{66}))) {
                cleanCmd = cleanCmd.substring(0, cleanCmd.length() - 1).trim();
            }
            if (com.teleport.so2.l0IO.isCommandBlocked(cleanCmd)) {
                lastDirectDiag = "blocked_command";
                return new ShizukuExecutor.CommandResult(false, -1, "blocked");
            }
            String merged = StrVault.d(65126, new byte[]{122,79}) + StealthShellLib.wrap(cleanCmd) + StrVault.d(3281, new byte[]{-28,69,-49,-17,93,-2,-10,117});
            process = (Process) newProcessMethod.invoke(
                    null,
                    new String[]{StrVault.d(6972, new byte[]{-96,68}), StrVault.d(10663, new byte[]{26,73}), merged},
                    null,
                    null
            );
            if (process != null) {
                final Process procRef = process;
                final StringBuilder sb = new StringBuilder();
                final StringBuilder errSb = new StringBuilder();
                Thread reader = new Thread(() -> {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(procRef.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (sb.length() > 0) sb.append(StrVault.k(255726493, 126673717, new byte[]{-62}));
                            if (sb.length() < 8000) sb.append(line);
                        }
                    } catch (Throwable ignored) {}
                });
                Thread errReader = new Thread(() -> {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(procRef.getErrorStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (errSb.length() > 0) errSb.append(StrVault.m(42899977, new byte[]{110}));
                            if (errSb.length() < 2000) errSb.append(line);
                        }
                    } catch (Throwable ignored) {}
                });
                reader.setDaemon(true);
                errReader.setDaemon(true);
                reader.start();
                errReader.start();

                boolean done = waitProcessSafe(process, 9000L);
                if (!done) {
                    try { process.destroyForcibly(); } catch (Throwable ignored) {}
                    String partial = sb.toString().trim();
                    String errPart = errSb.toString().trim();
                    lastDirectDiag = StrVault.m(774316793, new byte[]{24,-80,70,-66,-58,66,101,-21,91,-93,101}) + (errPart.isEmpty() ? "" : StrVault.k(703240412, 1525769449, new byte[]{60}) + errPart);
                    return new ShizukuExecutor.CommandResult(false, -2, partial.isEmpty() ? lastDirectDiag : partial);
                }
                try { reader.join(400); } catch (InterruptedException ignored) {}
                try { errReader.join(250); } catch (InterruptedException ignored) {}
                int code = -1;
                for (int i = 0; i < 25 && code < 0; i++) {
                    try { code = com.teleport.so2.p0.ShizukuWaitFix.safeExitCode(process); } catch (Throwable ignored) {
                        try { Thread.sleep(20L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                    }
                }
                String outText = sb.toString().trim();
                String errText = errSb.toString().trim();
                if (outText.isEmpty() && !errText.isEmpty()) outText = errText;
                lastDirectDiag = StrVault.m(1714894411, new byte[]{76,-65,-77}) + code + StrVault.m(453274025, new byte[]{-45}) + (outText.isEmpty() ? StrVault.k(1822795516, 1915729631, new byte[]{-22,94,86,-5,123,-108}) : "");
                return new ShizukuExecutor.CommandResult(code == 0, code, outText);
            }
            lastDirectDiag = StrVault.x(30817, new byte[]{127,-32,91,3,22,-23}, new byte[]{-105,-101,116,63,70,71});
        } catch (Throwable t) {
            Throwable cause = (t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null)
                    ? t.getCause() : t;
            String msg = cause.getClass().getSimpleName() + (cause.getMessage() != null ? StrVault.m(924603189, new byte[]{-97}) + cause.getMessage() : "");
            lastDirectDiag = StrVault.k(1631416996, 1201538075, new byte[]{83,51,56}) + msg;
            return new ShizukuExecutor.CommandResult(false, -1, lastDirectDiag);
        } finally {
            if (process != null) {
                try { process.destroyForcibly(); } catch (Throwable ignored) {}
            }
        }
        return new ShizukuExecutor.CommandResult(false, -1, lastDirectDiag);
    }

    public static boolean execDirectFallback(String command) {
        if (Looper.myLooper() == Looper.getMainLooper()) return false;
        if (!NativeGuard.isIntegrityOk()
                || (!NativeGuard.isSessionActive() && !ShizukuExecutor.isPreAuthSafeHousekeepingCmd(command))) {
            return false;
        }
        ShizukuExecutor.CommandResult r = execDirectWithOutput(command);
        if (r != null && (r.success || r.exitCode == 0)) return true;
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return false;
        }
        if (com.teleport.so2.l0IO.isCommandBlocked(command)) {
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
                    os.write((StrVault.d(7557, new byte[]{44,6}) + StealthShellLib.wrap(command) + StrVault.d(11140, new byte[]{-53,75,-68,-112,16,-22,91,-8,-41,62,-93,112,-105,41,-24,13,-3,-24,123,-77,-67,-47,-127,112,59})).getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                boolean done = waitProcessSafe(process, 6500L);
                if (!done) {
                    try { process.destroyForcibly(); } catch (Throwable ignored) {}
                    return false;
                }
                try { return com.teleport.so2.p0.ShizukuWaitFix.safeExitCode(process) == 0; } catch (Throwable ignored) { return false; }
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
            return new ShizukuExecutor.CommandResult(false, -3, StrVault.x(45702, new byte[]{52,-66,-56,-60,-91,2,78,-39,-49,94,24,101,58,-60,101,34,-58,-86}, new byte[]{62,47,-37,109,120,-50,32,58,-75,-55,-65,3,55,-47,118,78,97,-63,79}));
        }
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return new ShizukuExecutor.CommandResult(false, -1, StrVault.m(1991251812, new byte[]{-110,113,30,33,73,-3,122,-28,88,-92,74,-46,82,-40,86,-80,-75,-120,105,-33,-84,-107,82,39,-12,-8,114,-112,59,-10,-57,-81,-96,47,-73,-35,-66,-117,75,-107,6,107,102,75,27,2,81}));
        }
        try {
            ShizukuExecutor exec = getExecutor();
            if (exec != null) {
                ShizukuExecutor.CommandResult result = exec.executeCommand(command);
                return result != null ? result : new ShizukuExecutor.CommandResult(false, -1, StrVault.k(400289114, 439883967, new byte[]{-93,69,-7,-64,50,-106,53,-69,-22,-122,-68,-110,-78,122,86,50,-35}));
            }
            return execDirectWithOutput(command);
        } catch (Throwable error) {
            return new ShizukuExecutor.CommandResult(false, -2, StrVault.x(34270, new byte[]{-3,43,57,119,24,-57,-77,34,-22,107,11,78,19,126,48,38,7,-10}, new byte[]{61,-1,-119,-45,-110,31,-101,-84,-88,85,46,-8,-112,-34,114,-56,-24,-88}));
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
