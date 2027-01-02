package com.teleport.so2;

import com.teleport.so2.p0.StealthShellLib;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.os.RemoteException;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public class l0IO extends l0OI.Stub {

    private static final int MAX_CMD_LEN = 16384;
    private static final Pattern BLOCKED_CMD_PAT = Pattern.compile(
            StrVault.m(1432174893, new byte[]{-67,102,-78,123,-17,63,110,-73,74,-13,-78,-66,39,112,41,-27,-93,-71,-94,79,106,-49,67,-96,43,113,-94,13,-115,-84,56,58,-62,46,-57,-26,16,-108,47,86,51,83,80,67,-96,72,94,7,-116,-58,-47,76,50,-128,-110,-127,-122,27,86,98,121,-80,-10,31,-43,-22,-117,60,62,9,25,34,-31,5,101,-18,10,-8,-70,-120,82,-100,-101,94,-112,84,121,107,31,41,21,-61,-123,127,110,30,-16,116,16,-87,-34,113,-118,107,20,-96,-79,51,-8,20,117,-112,-82,-8,-76,0,17,83,-54,52,-77,-105,70,119,-99,9,-4,101,-100,37,-104,-40,-35,-9,48,32,-49,30,-76,87,-4,-3,-91,-109,85,91,-39,-20,13,50,-115,59,-48,60,40,114,81,-121,-57,89,-115,98,48,-23,-56,9,125,47,-74,41,114,97,-30,-116,-36,-97,71,65,-40,-128,-103,72,-92,89,57,-32,53,22,-71,-68,-106,94,-34,115,-26,118,31,48,-75,88,74,-110,85,-103,-62,93,-8,-61,-16,25,43,7,-82,99,113,27,48,-56,-34,38,-10,-88,-123})
    );

    /** Extra defense-in-depth guard shared by the shell service and direct exec fallback. */
    private static final Pattern HARD_BLOCK_PAT = Pattern.compile(
            "(?i)(?:"
            + "\\brm\\s+(?:-[a-z]*r[a-z]*|--recursive)\\b"
            + "|\\brm\\s+[^;&|\\n]*\\s/(?:\\s|$|\\*)"
            + "|\\brm\\s+[^;&|\\n]*\\s/(?:system|vendor|product|data/system|data/data|data/adb|data/misc|etc)(?:/|\\s|$)"
            + "|\\b(?:mkfs(?:\\.\\w+)?|fdisk|parted|wipefs)\\b"
            + "|\\bdd\\b[^;&|\\n]*\\b(?:if|of)="
            + "|\\b(?:reboot|poweroff|shutdown)\\b"
            + "|\\bpm\\s+(?:install|uninstall|clear|disable|disable-user|hide|enable|suspend|revoke|set-[a-z-]+|uninstall-system-updates)\\b"
            + "|\\bpm\\s+grant\\s+(?!com\\.teleport\\.so2\\s+android\\.permission\\.POST_NOTIFICATIONS\\b)"
            + "|/dev/block/"
            + "|\\bchmod\\s+(?:0?[67][67][67]|4[0-7][0-7][0-7]|2[0-7][0-7][0-7])\\b"
            + "|\\bchown\\b"
            + "|\\b(?:setenforce|selinux)\\b"
            + "|\\b(?:insmod|rmmod|modprobe)\\b"
            + "|\\b(?:curl|wget|netcat|ncat|socat)\\s"
            + "|\\bnc\\s+-"
            + "|\\b(?:toybox|busybox)\\b"
            + "|\\b(?:su|sudo)\\s"
            + "|\\b(?:sh|bash|mksh|dash)\\s+-c\\b"
            + "|\\b(?:eval|exec)\\s"
            + "|\\b(?:mount\\s+-o|umount)\\b"
            + "|\\b(?:settings|cmd)\\b[^;&|\\n]*(?:adb_enabled[^;&|\\n]*(?:\\s1\\b|\\btrue\\b)|enabled_accessibility(?:_services)?|accessibility_enabled)"
            + "|\\b(?:cp|mv|install|ln|tee|truncate)\\b[^;&|\\n]*\\s/(?:system|vendor|product|data/system|data/data|data/adb|data/misc|etc)(?:/|\\s|$)"
            + "|>\\s*/(?:system|vendor|product|data/system|data/data|data/adb|data/misc|etc)(?:/|\\s|$)"
            + ")"
    );

    /**
     * Exact allowlist for the bundled ANGLE driver self-installer (user-initiated feature).
     * This is the only legitimate command that needs "pm install"; keeping it narrow
     * prevents arbitrary APK installation through the shell channel.
     */
    private static final Pattern ANGLE_INSTALL_ALLOW_PAT = Pattern.compile(
            "^APK='[^'\\r\\n]+'; OUT=\\$\\(pm install -r -g -d \"\\$APK\" 2>&1\\); "
            + "if ! echo \"\\$OUT\" \\| grep -qi 'Success'; then "
            + "OUT=\\$\\(cat \"\\$APK\" \\| pm install -r -g -d -S \\d+ 2>&1\\); fi; "
            + "if \\[ -n \"\\$\\(pm path org\\.chromium\\.angle 2>/dev/null\\)\" \\]; "
            + "then echo [A-Z_]+; else echo \"[A-Z_]+:\\$OUT\"; fi\\s*;?\\s*$"
    );

    public static boolean isCommandBlocked(String command) {
        if (command == null) return true;
        String normalized = command.trim();
        if (normalized.startsWith(StealthShellLib.ID_SPOOF)) {
            normalized = normalized.substring(StealthShellLib.ID_SPOOF.length()).trim();
        }
        if (ANGLE_INSTALL_ALLOW_PAT.matcher(normalized).matches()) return false;
        String lower = normalized.toLowerCase(Locale.US);
        return BLOCKED_CMD_PAT.matcher(lower).find() || HARD_BLOCK_PAT.matcher(normalized).find();
    }

    public l0IO() {
    }

        public l0IO(Context context) {
    }

    @Override
    public void destroy() throws RemoteException {
        System.exit(0);
    }

    @Override
    public String I1l0(String command) throws RemoteException {
        if (command == null || command.trim().isEmpty()) {
            return StrVault.k(1420862260, 1156109944, new byte[]{-82,-98,109,-29,-81,127,-36,39,-103,90,117,55,84,-71,8,-124,44,67,-42,114});
        }
        if (command.length() > MAX_CMD_LEN) {
            return StrVault.x(19881, new byte[]{22,-26,14,-36,-15,-117,86,-41,-124,-47,-49}, new byte[]{126,117,8,90,35,4,-17,-40,80,20,48,88});
        }
        if (isCommandBlocked(command)) {
            return StrVault.m(32251394, new byte[]{-19,105,-104,52,-10,-105,-109,15,-115,-2,-36,90,79,64,-102,118,86,83,125,-25,79,-8});
        }
        java.lang.Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(StrVault.k(1535255077, 1540009353, new byte[]{25,-68}), StrVault.m(207227434, new byte[]{-84,22}), StealthShellLib.wrap(command));
            pb.redirectErrorStream(true);
            process = pb.start();
            final java.lang.Process procRef = process;
            final StringBuilder out = new StringBuilder();
            Thread readerThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(procRef.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (out.length() > 0) out.append(StrVault.m(1218474475, new byte[]{64}));
                        if (out.length() < 4000) out.append(line);
                    }
                } catch (Throwable ignored) {}
            });
            readerThread.setDaemon(true);
            readerThread.start();

            boolean finished = com.teleport.so2.p0.ShizukuWaitFix.waitFor(process, 15000, TimeUnit.MILLISECONDS);
            if (!finished) {
                try { process.destroyForcibly(); } catch (Throwable ignored) {}
                String partial = out.toString().trim();
                return partial.isEmpty() ? StrVault.k(513230235, 390572765, new byte[]{-37,-71,-59,61,-76,-121,108,-33,-113,73,-92,0,103,-94,83,42,-73,45}) : (StrVault.x(27815, new byte[]{-127,-45,89,15,9,113,80}, new byte[]{-49,80,122,-3,-83,101,101,-69}) + partial);
            }
            try { readerThread.join(350); } catch (InterruptedException ignored) {}
            int code = -1;
            try { code = com.teleport.so2.p0.ShizukuWaitFix.safeExitCode(process); } catch (Throwable ignored) {}
            return (code == 0 ? StrVault.m(1448146230, new byte[]{-115,-77,-106}) : StrVault.k(651061115, 191701418, new byte[]{-21,-88,103,-33})) + code + StrVault.m(734981066, new byte[]{-53}) + out.toString();
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return StrVault.m(934445523, new byte[]{-65,-122,-70,112,0,-78,-35}) + msg;
        } finally {
            if (process != null) {
                try {
                    process.destroyForcibly();
                } catch (Throwable ignored) {}
            }
        }
    }
}
