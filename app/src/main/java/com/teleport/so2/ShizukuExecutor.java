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
    private static final long BIND_TIMEOUT_MS = 2200L;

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
        }
    };

    public ShizukuExecutor(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public boolean isAvailable() {
        try {
            if (Shizuku.isPreV11() || !Shizuku.pingBinder()) {
                return false;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public void requestPermission() {
        try {
            if (Shizuku.isPreV11() || !Shizuku.pingBinder()) {
                return;
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
            }
        } catch (Throwable ignored) {
        }
    }

    private Shizuku.UserServiceArgs buildServiceArgs() {
        return new Shizuku.UserServiceArgs(
                new ComponentName(appContext.getPackageName(), ShizukuShellUserService.class.getName()))
                .daemon(false)
                .processNameSuffix("shell_service")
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
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 30000L;
                return null;
            }
            try {
                bindLatch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (shellService == null) {
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 30000L;
            }
            return shellService;
        }
    }

    private static final Pattern POINTER_SPEED_PATTERN = Pattern.compile("(settings\\s+put\\s+system\\s+pointer_speed\\s+)(-?\\d+)");

    private static String sanitizeCommand(String command) {
        if (command == null || !command.contains("pointer_speed")) return command;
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
            return new CommandResult(false, -1, "Empty response");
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
        return new CommandResult("OK".equals(status) && code == 0, code, output);
    }

    public CommandResult executeCommand(String command) {
        if (!isAvailable()) {
            requestPermission();
            return new CommandResult(false, -1, "Shizuku access missing");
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
        if (!isAvailable()) {
            requestPermission();
            for (int i = 0; i < commands.size(); i++) {
                out.add(new CommandResult(false, -1, "Shizuku access missing"));
            }
            return out;
        }

        // Combine into a single shell batch execution for near-instant, zero-freeze execution on tablets & phones
        StringBuilder batch = new StringBuilder();
        for (int i = 0; i < commands.size(); i++) {
            String safeCmd = sanitizeCommand(commands.get(i));
            batch.append("(").append(safeCmd).append(") >/dev/null 2>&1; ");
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
                if (!batchOk && batchErr.isEmpty()) batchErr = "Shizuku exec failed";
            } catch (Throwable t) {
                batchErr = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
        }

        for (int i = 0; i < commands.size(); i++) {
            out.add(new CommandResult(batchOk, batchOk ? 0 : -1, batchOk ? "" : batchErr));
        }
        return out;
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
