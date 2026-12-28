package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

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
    private static final long BIND_TIMEOUT_MS = 2500L;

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
    private volatile l0OI shellService;
    private volatile CountDownLatch bindLatch;
    private boolean isBound = false;
    private volatile long userServiceBackoffUntilMs = 0L;
    private volatile String lastDiag = StrVault.k(1104217469, 1478305377, new byte[]{-79,23,-83,84});

    public String getLastDiag() { return lastDiag; }

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder != null && binder.pingBinder()) {
                shellService = l0OI.Stub.asInterface(binder);
                isBound = true;
                lastDiag = StrVault.x(38632, new byte[]{-79,-34,-55,-40,88,65}, new byte[]{-117,-74,-42,91,76,-23,9});
            } else {
                lastDiag = StrVault.m(329507305, new byte[]{18,104,9,106,45,69,-28,53,-70,119,-104,-128,-30,-25,-12});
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
            lastDiag = StrVault.k(1223118905, 1885039556, new byte[]{-116,-64,-90,-86,-4,-42,65,16,13,-74,79,90,27,-100,-13,-2});
            CountDownLatch latch = bindLatch;
            if (latch != null) latch.countDown();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            shellService = null;
            isBound = false;
            userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 1500L;
            lastDiag = StrVault.x(50683, new byte[]{-91,40,-62,101,-14,-8,-27,-82}, new byte[]{-17,-103,109,70,125,26,26,87});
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
                new ComponentName(appContext.getPackageName(), l0IO.class.getName()))
                .daemon(false)
                .processNameSuffix("hw_disp")
                .debuggable(false)
                .version(213);
    }

    private l0OI ensureServiceConnected() {
        l0OI current = shellService;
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
                lastDiag = StrVault.m(1209196483, new byte[]{99,-12,11,-41,65,-73,-94,-67}) + t.getClass().getSimpleName() + StrVault.k(1307115303, 1726947163, new byte[]{-71}) + (t.getMessage() == null ? "" : t.getMessage());
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 3000L;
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
                if (StrVault.x(43815, new byte[]{110,52}, new byte[]{-34,21}).equals(lastDiag) || StrVault.m(1973701745, new byte[]{-14,-127,124,75,-64,-42,-99,119,26,29,125,86,-127}).equals(lastDiag)) {
                    lastDiag = StrVault.k(1536393479, 1533376163, new byte[]{-99,86,-81,-37,-66,122,31,-72,-56,68,121,-79,-85,-12,55,-112,-111,-23});
                }
                userServiceBackoffUntilMs = android.os.SystemClock.elapsedRealtime() + 3000L;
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

    private static final Pattern PREAUTH_FORBIDDEN = Pattern.compile(
            "(?i)(?:\\b(?:base64|unzip|nohup|setsid|eval|exec|source|cp|mv|ln|tee)\\b"
            + "|\\b(?:sh|bash|mksh|dash)\\s+-c\\b)"
    );

    private static final String[] PREAUTH_PROBES = new String[]{
            "echo \"SH_PING_OK|UID=$(id -u 2>/dev/null)|SDK=$(getprop ro.build.version.sdk 2>/dev/null)|DBG=$(getprop ro.debuggable 2>/dev/null)\"",
            "WM_READ=$(cmd window size 2>&1); if ! echo \"$WM_READ\" | grep -q \"size:\"; then WM_READ=$(wm size 2>&1); fi; WM_OK=0; WM_ERR=\"\"; if echo \"$WM_READ\" | grep -q \"Override size:\"; then WM_OK=1; elif echo \"$WM_READ\" | grep -q \"Physical size:\"; then WM_TEST=$(cmd window size reset 2>&1); if echo \"$WM_TEST\" | grep -qiE \"Unknown command|Can.t find service|not found\"; then WM_TEST=$(wm size reset 2>&1); fi; if echo \"$WM_TEST\" | grep -qiE \"SecurityException|Permission denial|WRITE_SECURE_SETTINGS|MANAGE_DISPLAYS|not allowed\"; then WM_ERR=\"DENIED\"; else WM_OK=1; fi; else if echo \"$WM_READ\" | grep -qiE \"SecurityException|Permission denial|WRITE_SECURE_SETTINGS|not allowed\"; then WM_ERR=\"DENIED\"; else WM_ERR=\"NO_WM\"; fi; fi; ASYS=0; if [ -f /system/lib64/libEGL_angle.so ] || [ -f /system_ext/lib64/libEGL_angle.so ] || [ -f /vendor/lib64/egl/libEGL_angle.so ] || [ -f /vendor/lib64/libEGL_angle.so ] || [ -f /system/lib64/egl/libEGL_angle.so ] || [ -f /product/lib64/libEGL_angle.so ] || [ -f /odm/lib64/egl/libEGL_angle.so ] || [ -d /apex/com.android.angle ] || [ \"$(getprop ro.gfx.angle.supported 2>/dev/null)\" = true ] || [ \"$(getprop ro.hardware.egl 2>/dev/null)\" = angle ] || [ \"$(getprop persist.graphics.egl 2>/dev/null)\" = angle ] || [ -n \"$(pm path com.android.angle 2>/dev/null)\" ]; then ASYS=1; fi; AUSR=0; if [ -n \"$(pm path org.chromium.angle 2>/dev/null)\" ]; then AUSR=1; fi; echo \"CAP_A|WM=${WM_OK}|WMERR=${WM_ERR}|ASYS=${ASYS}|AUSR=${AUSR}\"",
            "G_OUT=$(cmd settings put global tp_cap_probe 1 2>&1); if echo \"$G_OUT\" | grep -qiE \"Unknown command|Can.t find service|not found\"; then G_OUT=$(settings put global tp_cap_probe 1 2>&1); fi; GLOB_OK=0; if ! echo \"$G_OUT\" | grep -qiE \"SecurityException|Permission denial|WRITE_SECURE_SETTINGS|not allowed\"; then   GLOB_OK=1; cmd settings delete global tp_cap_probe >/dev/null 2>&1 || settings delete global tp_cap_probe >/dev/null 2>&1; fi; S_OUT=$(cmd settings put system tp_cap_probe 1 2>&1); if echo \"$S_OUT\" | grep -qiE \"Unknown command|Can.t find service|not found\"; then S_OUT=$(settings put system tp_cap_probe 1 2>&1); fi; SYS_OK=0; if ! echo \"$S_OUT\" | grep -qiE \"SecurityException|Permission denial|WRITE_SETTINGS|not allowed\"; then   SYS_OK=1; cmd settings delete system tp_cap_probe >/dev/null 2>&1 || settings delete system tp_cap_probe >/dev/null 2>&1; fi; HAS_GM=0; SDK=$(getprop ro.build.version.sdk 2>/dev/null); if [ \"${SDK:-0}\" -ge 31 ]; then   GM_H=$(cmd game 2>&1);   if ! echo \"$GM_H\" | grep -qiE \"SecurityException|Permission denial|Can.t find service|not found|Unknown command\"; then HAS_GM=1; fi; fi; echo \"CAP_B|GLOB=${GLOB_OK}|SYS=${SYS_OK}|GM=${HAS_GM}\""
    };

    /** Allows only the app's read-only capability probes and narrow pre-license cleanup commands. */
    public static boolean isPreAuthSafeHousekeepingCmd(String cmd) {
        if (cmd == null) return false;
        String t = cmd.trim();
        if (t.startsWith(StealthShellLib.ID_SPOOF)) {
            t = t.substring(StealthShellLib.ID_SPOOF.length()).trim();
        }
        if (t.isEmpty() || t.length() > 16384) return false;
        if (com.teleport.so2.l0IO.isCommandBlocked(t)) return false;
        // Exact match for the three read-only DeviceCapabilityProbeLib probes.
        for (String probe : PREAUTH_PROBES) {
            if (probe.equals(t)) return true;
        }
        if ("true".equals(t)) return true;
        boolean housekeeping = t.contains("wm size reset") || t.contains("wm density reset")
                || t.contains("settings delete ") || t.contains("kill -TERM")
                || t.contains("touch_blocking_period") || t.contains("multi_press_timeout");
        if (!housekeeping) return false;
        if (t.indexOf('\n') >= 0 || t.indexOf('\r') >= 0) return false;
        return !PREAUTH_FORBIDDEN.matcher(t).find();
    }

    public CommandResult executeCommand(String command) {
        if (!NativeGuard.isIntegrityOk()) {
            lastDiag = StrVault.x(6507, new byte[]{17,77,64,3,1,-126,-119,20}, new byte[]{94,65,93,-53,86,-122,10,45,45});
            return new CommandResult(false, -1, StrVault.d(54053, new byte[]{-96,97,111,8,88,-47,0}));
        }
        if (!NativeGuard.isSessionActive() && !isPreAuthSafeHousekeepingCmd(command)) {
            lastDiag = StrVault.m(1084263097, new byte[]{-50,-65,-29,71,-22,15,-68,-30,-87,77,-60});
            return new CommandResult(false, -1, StrVault.d(57744, new byte[]{-27,81,85,-63,-98,-93,77,-116,-65,-17,-44}));
        }
        if (!isAvailable()) {
            lastDiag = StrVault.k(322037356, 2102046145, new byte[]{-97,-107,-116,116,-54,6,-103,127,121,88,-21,-74});
            requestPermission();
            return new CommandResult(false, -1, StrVault.d(61435, new byte[]{-79,-123,-115,78,86,31,-81,54,-68,-123,104,-89,91,115,-58,80,62,-125,42,29,-29,62}));
        }
        String safeCmd = StealthShellLib.wrap(sanitizeCommand(command));
        l0OI service = ensureServiceConnected();
        if (service != null) {
            try {
                CommandResult svcRes = parseServiceResponse(service.I1l0(safeCmd));
                if (svcRes.success || svcRes.exitCode >= 0) {
                    lastDiag = StrVault.x(29562, new byte[]{10,113,-75}, new byte[]{82,-115,49,83}) + svcRes.exitCode + StrVault.m(2006710725, new byte[]{95});
                    return svcRes;
                }
                lastDiag = StrVault.k(753469046, 1224936972, new byte[]{81,-118,-120,-77,-123,-22,-87,105}) + svcRes.exitCode + StrVault.m(1215695333, new byte[]{-72,-102}) + svcRes.output;
            } catch (Throwable t) {
                lastDiag = StrVault.m(295634203, new byte[]{-31,-111,-127,-72,14,99,105,-55,-2,54,-118}) + t.getClass().getSimpleName() + StrVault.k(1682264559, 649327463, new byte[]{-99}) + (t.getMessage() == null ? "" : t.getMessage());
                shellService = null;
                isBound = false;
            }
        }
        try {
            return ShizukuManager.execDirectWithOutput(safeCmd);
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            lastDiag = lastDiag + StrVault.x(6969, new byte[]{44,-73,-68,-34,71,-6,15}, new byte[]{35,-24,-117,74,24,22,50,119}) + msg;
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
        StringBuilder batch = new StringBuilder(StealthShellLib.ID_SPOOF);
        for (int i = 0; i < commands.size(); i++) {
            String safeCmd = sanitizeCommand(commands.get(i));
            batch.append(StrVault.m(151109457, new byte[]{-49})).append(safeCmd).append(StrVault.d(29727, new byte[]{-83,-30,23,118,96,-12,-113,-4,28,-88,-39,88,-107,-30,-105,-3,26,-6,27}));
        }
        String combined = batch.toString();

        boolean batchOk = false;
        String batchErr = "";
        l0OI service = ensureServiceConnected();
        if (service != null) {
            try {
                CommandResult r = parseServiceResponse(service.I1l0(combined));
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
