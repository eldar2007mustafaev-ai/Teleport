package com.teleport.so2;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

public class ShizukuExecutor {

    private static final int SHIZUKU_REQUEST_CODE = 1001;
    private static final long BIND_TIMEOUT_MS = 5000L;

    public static class CommandResult {
        public final boolean success;
        public final int exitCode;
        public final String output;

        public CommandResult(boolean success, int exitCode, String output) {
            this.success = success;
            this.exitCode = exitCode;
            this.output = output == null ? "" : output;
        }
    }

    private final Context appContext;
    private final Object bindLock = new Object();
    private volatile IShellService shellService;
    private volatile CountDownLatch bindLatch;
    private boolean isBound = false;
    private volatile long userServiceBackoffUntilMs = 0L;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder != null && binder.pingBinder()) {
                shellService = IShellService.Stub.asInterface(binder);
                isBound = true;
            }
            CountDownLatch latch = bindLatch;
            if (latch != null) {
                latch.countDown();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            shellService = null;
            isBound = false;
            userServiceBackoffUntilMs = 0L;
            CountDownLatch latch = bindLatch;
            if (latch != null) latch.countDown();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            shellService = null;
            isBound = false;
            userServiceBackoffUntilMs = 0L;
            CountDownLatch latch = bindLatch;
            if (latch != null) latch.countDown();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            shellService = null;
            isBound = false;
            userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 1500L;
            CountDownLatch latch = bindLatch;
            if (latch != null) latch.countDown();
        }
    };

    public ShizukuExecutor(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public boolean isAvailable() {
        return ShizukuManager.isPermissionGranted();
    }

    public void requestPermission() {
        ShizukuManager.requestPermissionIfNeeded();
    }

    private Shizuku.UserServiceArgs buildServiceArgs() {
        return new Shizuku.UserServiceArgs(
                new ComponentName(appContext.getPackageName(), ShizukuShellUserService.class.getName()))
                .daemon(false)
                .processNameSuffix(StrVault.d(4646, new byte[]{72,-20,-72,-32,45,117,18,64}))
                .debuggable(false)
                .version(1);
    }

    private IShellService ensureServiceConnected() {
        IShellService current = shellService;
        if (current != null && current.asBinder().pingBinder()) {
            return current;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now < userServiceBackoffUntilMs) {
            return null;
        }
        synchronized (bindLock) {
            current = shellService;
            if (current != null && current.asBinder().pingBinder()) {
                return current;
            }
            if (android.os.SystemClock.elapsedRealtime() < userServiceBackoffUntilMs) {
                return null;
            }
            bindLatch = new CountDownLatch(1);
            try {
                Shizuku.bindUserService(buildServiceArgs(), serviceConnection);
            } catch (Throwable t) {
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 6000L;
                return null;
            }
            CountDownLatch pending = bindLatch;
            try {
                if (pending != null) pending.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                if (bindLatch == pending) bindLatch = null;
            }
            if (shellService != null) {
                try {
                    if (!shellService.asBinder().pingBinder()) shellService = null;
                } catch (Throwable ignored) {
                    shellService = null;
                }
            }
            if (shellService == null) {
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 6000L;
            }
            return shellService;
        }
    }

    private static final Pattern POINTER_SPEED_PATTERN = Pattern.compile(StrVault.d(8229, new byte[]{-119,45,8,26,110,0,-1,106,-79,-49,-106,43,9,-121,-12,-19,17,30,53,53,2,56,-85,-1,-50,-6,-59,60,23,50,-76,-108,67,76,-1,-102,-74,-3,77,-98,101,95,79,2,37,40,35,-123,-99,-76,-22}));

    private static String sanitizeCommand(String command) {
        if (command == null || !command.contains(StrVault.d(11812, new byte[]{102,-44,-58,-13,66,58,-72,-69,108,14,95,-13,-121}))) return command;
        Matcher m = POINTER_SPEED_PATTERN.matcher(command);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int val = 7;
            try {
                val = Integer.parseInt(m.group(2));
            } catch (NumberFormatException ignored) {}
            if (val > 7) val = 7;
            if (val < -7) val = -7;
            m.appendReplacement(sb, m.group(1) + val);
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private CommandResult parseServiceResponse(String raw) {
        if (raw == null) {
            return new CommandResult(false, -1, StrVault.d(15395, new byte[]{88,80,125,47,54,96,84,-32,-31,122,38,46,59,120}));
        }
        int first = raw.indexOf(':');
        int second = first >= 0 ? raw.indexOf(':', first + 1) : -1;
        if (first < 0 || second < 0) {
            return new CommandResult(false, -1, raw);
        }
        String status = raw.substring(0, first);
        int code = -1;
        try {
            code = Integer.parseInt(raw.substring(first + 1, second));
        } catch (NumberFormatException ignored) {
        }
        String output = raw.substring(second + 1);
        return new CommandResult(StrVault.d(18978, new byte[]{5,-109}).equals(status) && code == 0, code, output);
    }

    private static boolean isPreAuthSafeHousekeepingCmd(String cmd) {
        if (cmd == null) return false;
        String t = cmd.trim();
        if (StrVault.d(50036, new byte[]{23,26,68,114}).equals(t)) return true;
        return t.contains(StrVault.d(53609, new byte[]{119,-3,58,72,50,1,35,81,110,57,-63,-114,34})) || t.contains(StrVault.d(57182, new byte[]{-122,113,63,71,-29,-62,62,78,-19,49,70,-54,91,-116,71,76}))
                || t.contains(StrVault.d(60755, new byte[]{125,81,-76,23,-48,-113,111,122,-87,-29,78,-106,118,112,-118,41})) || t.contains(StrVault.d(6328, new byte[]{84,80,121,57,-105,48,-37,58,89,2}))
                || t.contains(StrVault.d(9901, new byte[]{95,109,-122,46,92,-101,44,9,60,122,64,-125,-52,-39,88,-43,-97,-26,-84,50,-48})) || t.contains(StrVault.d(13474, new byte[]{-53,-65,22,85,20,77,-80,-55,-74,-109,-54,-78,-75,-66,36,-25,-49,113,-23}));
    }

    public CommandResult executeCommand(String command) {
        if (!NativeGuard.isIntegrityOk()) {
            return new CommandResult(false, -1, StrVault.d(17047, new byte[]{83,30,-102,-94,-67,-78,-79}));
        }
        if (!NativeGuard.isSessionActive() && !isPreAuthSafeHousekeepingCmd(command)) {
            return new CommandResult(false, -1, StrVault.d(20620, new byte[]{125,77,-17,71,120,104,-17,96,111,-36,107}));
        }
        if (!isAvailable()) {
            requestPermission();
            return new CommandResult(false, -1, StrVault.d(22561, new byte[]{-53,-1,76,-83,46,-116,85,91,24,-118,-33,33,-120,42,51,123,3,102,-42,-13,92,-62}));
        }
        String safeCmd = sanitizeCommand(command);
        IShellService service = ensureServiceConnected();
        if (service != null) {
            try {
                return parseServiceResponse(service.executeCommand(safeCmd));
            } catch (Throwable t) {
                shellService = null;
                isBound = false;
            }
        }
        // Fast direct Shizuku.newProcess fallback preserving stdout (zero double-exec!)
        try {
            return ShizukuManager.execDirectWithOutput(safeCmd);
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return new CommandResult(false, -1, msg);
        }
    }

    public List<CommandResult> executeCommandsBatch(List<String> commands) {
        List<CommandResult> out = new ArrayList<>();
        if (commands == null || commands.isEmpty()) return out;
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
            for (int i = 0; i < commands.size(); i++) out.add(new CommandResult(false, -1, StrVault.d(24193, new byte[]{46,37,-80,-43,3,-15,58,-18,76,-106,7})));
            return out;
        }
        if (!isAvailable()) {
            requestPermission();
            for (int i = 0; i < commands.size(); i++) {
                out.add(new CommandResult(false, -1, StrVault.d(26144, new byte[]{-12,127,126,122,80,-123,6,93,81,-28,-4,19,-99,-118,101,-15,-60,-100,-62,-62,-60,4})));
            }
            return out;
        }

        // Combine into a single shell batch execution for near-instant, zero-freeze execution on tablets & phones
        StringBuilder batch = new StringBuilder();
        for (int i = 0; i < commands.size(); i++) {
            String safeCmd = sanitizeCommand(commands.get(i));
            batch.append("(").append(safeCmd).append(StrVault.d(29727, new byte[]{-83,-30,23,118,96,-12,-113,-4,28,-88,-39,88,-107,-30,-105,-3,26,-6,27}));
        }
        String combined = batch.toString();

        boolean batchOk = false;
        String batchErr = "";
        IShellService service = ensureServiceConnected();
        if (service != null) {
            try {
                CommandResult r = parseServiceResponse(service.executeCommand(combined));
                batchOk = r.success || r.exitCode >= 0;
                batchErr = r.output;
            } catch (Throwable t) {
                shellService = null;
                isBound = false;
            }
        }
        if (!batchOk) {
            try {
                batchOk = ShizukuManager.execDirectFallback(combined);
                if (!batchOk && batchErr.isEmpty()) batchErr = StrVault.d(33310, new byte[]{-96,119,70,120,53,-124,12,2,42,-120,67,-31,-93,-48,35,-2,48,-34,-29});
            } catch (Throwable t) {
                batchErr = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
        }

        for (int i = 0; i < commands.size(); i++) {
            out.add(new CommandResult(batchOk, batchOk ? 0 : -1, batchOk ? "" : batchErr));
        }
        return out;
    }

    public void resetConnectionState() {
        userServiceBackoffUntilMs = 0L;
        shellService = null;
        isBound = false;
    }

    public void unbind() {
        synchronized (bindLock) {
            if (isBound) {
                try {
                    Shizuku.unbindUserService(buildServiceArgs(), serviceConnection, true);
                } catch (Throwable ignored) {
                }
                shellService = null;
                isBound = false;
            }
        }
    }
}
