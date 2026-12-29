package com.teleport.so2.p0;

import com.teleport.so2.p4.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DisplayStretchGuard {

    private static final String PREF_NAME = StrVault.d(6879, new byte[]{-67,-124,-102,-35,-47,-94,-85,-123,120,113,-36,6,88,37,56,-47,76,69,77,-120,-25});
    private static final String KEY_STRETCH_ON = StrVault.d(10462, new byte[]{-2,-30,-71,85,90,113,-30,87,-48,60,10,104,39,16});
    private static final Pattern PHYS_PAT = Pattern.compile("Physical\\s+size:\\s*(\\d+)x(\\d+)");
    private static final Pattern OVR_PAT  = Pattern.compile("Override\\s+size:\\s*(\\d+)x(\\d+)");
    private static final AtomicBoolean SCREEN_GUARD_REG = new AtomicBoolean(false);
    private static final String LOCK_GUARD_PID = "/data/local/tmp/.hw_disp_lkg.p";
    private static final String LOCK_GUARD_SH  = "/data/local/tmp/.hw_disp_lkg.sh";

    private DisplayStretchGuard() {}

    public static void initScreenOffResetGuard(Context ctx) {
        if (ctx == null || !SCREEN_GUARD_REG.compareAndSet(false, true)) return;
        final Context app = ctx.getApplicationContext();
        try {
            BroadcastReceiver rx = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (intent == null) return;
                    String act = intent.getAction();
                    if (Intent.ACTION_SCREEN_OFF.equals(act) || Intent.ACTION_SHUTDOWN.equals(act)) {
                        if (isStretchMarkedActive(app)) {
                            new Thread(() -> {
                                try { executeHardResetNow(app); } catch (Throwable ignored) {}
                            }, "disp-lock-rst").start();
                        }
                    }
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SHUTDOWN);
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                app.registerReceiver(rx, f);
            }
        } catch (Throwable ignored) {
            SCREEN_GUARD_REG.set(false);
        }
    }

    static void armLockscreenShellGuard() {
        if (!ShizukuManager.isPermissionGranted()) return;
        try {
            String script =
                "#!/system/bin/sh\n"
                + "echo $$ > " + LOCK_GUARD_PID + "\n"
                + "while true; do\n"
                + "  sleep 1.5\n"
                + "  W=$(wm size 2>/dev/null || cmd window size 2>/dev/null)\n"
                + "  case \"$W\" in *Override\\ size:*) ;; *) break ;; esac\n"
                + "  if dumpsys power 2>/dev/null | grep -qiE 'mWakefulness=(Asleep|Dozing)|Display Power: state=OFF' \\\n"
                + "     || dumpsys window 2>/dev/null | grep -qiE 'mDreamingLockscreen=true|isStatusBarKeyguard=true|mShowingLockscreen=true|isKeyguardLocked=true'; then\n"
                + "    settings delete global display_size_forced >/dev/null 2>&1\n"
                + "    wm size reset >/dev/null 2>&1\n"
                + "    cmd window size reset >/dev/null 2>&1\n"
                + "    wm size reset -d 0 >/dev/null 2>&1\n"
                + "    break\n"
                + "  fi\n"
                + "done\n"
                + "rm -f " + LOCK_GUARD_PID + " " + LOCK_GUARD_SH + " 2>/dev/null\n";
            String b64 = android.util.Base64.encodeToString(script.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
            String cmd = "umask 077; [ -f " + LOCK_GUARD_PID + " ] && kill $(cat " + LOCK_GUARD_PID + " 2>/dev/null) 2>/dev/null; "
                    + "printf '%s' '" + b64 + "' | base64 -d > " + LOCK_GUARD_SH + " 2>/dev/null && "
                    + "chmod 700 " + LOCK_GUARD_SH + " 2>/dev/null && "
                    + "nohup sh " + LOCK_GUARD_SH + " >/dev/null 2>&1 &";
            ShizukuManager.execCommand(cmd);
        } catch (Throwable ignored) {}
    }

    static void disarmLockscreenShellGuard() {
        if (!ShizukuManager.isPermissionGranted()) return;
        try {
            ShizukuManager.execCommand(
                "[ -f " + LOCK_GUARD_PID + " ] && kill $(cat " + LOCK_GUARD_PID + " 2>/dev/null) 2>/dev/null; "
                + "rm -f " + LOCK_GUARD_PID + " " + LOCK_GUARD_SH + " 2>/dev/null"
            );
        } catch (Throwable ignored) {}
    }

    static void markStretchActive(Context ctx, boolean active) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_STRETCH_ON, active).apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isStretchMarkedActive(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_STRETCH_ON, false);
        } catch (Throwable ignored) { return false; }
    }

    private static String runReliableShell(String cmd, boolean preferDirect) {
        String best = "";
        if (!preferDirect) {
            try {
                ShizukuExecutor.CommandResult r = ShizukuManager.execCommandResult(cmd);
                if (r != null && r.output != null) {
                    String t = r.output.trim();
                    if (PHYS_PAT.matcher(t).find()) return t;
                    if (!t.isEmpty()) best = t;
                }
            } catch (Throwable ignored) {}
        }
        try {
            ShizukuExecutor.CommandResult d = ShizukuManager.execDirectWithOutput(cmd);
            if (d != null && d.output != null) {
                String t = d.output.trim();
                if (PHYS_PAT.matcher(t).find()) return t;
                if (!t.isEmpty()) best = t;
            }
        } catch (Throwable ignored) {}
        try {
            String out = ShizukuManager.execCommandOutput(cmd);
            if (out != null) {
                String t = out.trim();
                if (PHYS_PAT.matcher(t).find()) return t;
                if (!t.isEmpty() && best.isEmpty()) best = t;
            }
        } catch (Throwable ignored) {}
        return best;
    }

    private static boolean isConfirmedNativeReset(Context ctx, String wmOut) {
        if (wmOut == null || wmOut.isEmpty()) return false;
        Matcher pm = PHYS_PAT.matcher(wmOut);
        if (!pm.find()) return false;
        Matcher om = OVR_PAT.matcher(wmOut);
        if (!om.find()) return true;
        try {
            int pw = Integer.parseInt(pm.group(1)), ph = Integer.parseInt(pm.group(2));
            int ow = Integer.parseInt(om.group(1)), oh = Integer.parseInt(om.group(2));
            if (pw <= 0 || ph <= 0 || ow <= 0 || oh <= 0) return false;
            if ((Math.abs(ow - pw) <= 16 && Math.abs(oh - ph) <= 16)
                    || (Math.abs(ow - ph) <= 16 && Math.abs(oh - pw) <= 16)) return true;
            int os = Math.min(ow, oh), ol = Math.max(ow, oh);
            if (ctx != null) {
                android.content.SharedPreferences sp = ctx.getApplicationContext()
                        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
                int bw = sp.getInt("oem_base_w", 0);
                int bh = sp.getInt("oem_base_h", 0);
                if (bw >= 480 && bh >= 480 && ((Math.abs(ow - bw) <= 16 && Math.abs(oh - bh) <= 16)
                        || (Math.abs(ow - bh) <= 16 && Math.abs(oh - bw) <= 16))) return true;
                int ns = ProfileManager.getNativeShort(ctx, 0);
                int nl = ProfileManager.getNativeLong(ctx, 0);
                if (ns > 0 && nl > 0 && Math.abs(os - ns) <= 16 && Math.abs(ol - nl) <= 16) return true;
            }
            float pRatio = (float) Math.max(pw, ph) / (float) Math.min(pw, ph);
            float oRatio = (float) ol / (float) os;
            return Math.abs(oRatio - pRatio) <= 0.025f;
        } catch (Throwable ignored) { return false; }
    }

    static int[] queryActiveBaseSize(Context ctx) {
        try {
            String out = runReliableShell("wm size 2>&1 || cmd window size 2>&1", false);
            if (out != null && !out.isEmpty()) {
                Matcher pm = PHYS_PAT.matcher(out);
                if (pm.find()) {
                    int pw = Integer.parseInt(pm.group(1));
                    int ph = Integer.parseInt(pm.group(2));
                    if (pw >= 480 && ph >= 480) {
                        Matcher om = OVR_PAT.matcher(out);
                        if (om.find()) {
                            int ow = Integer.parseInt(om.group(1));
                            int oh = Integer.parseInt(om.group(2));
                            if (ow >= 480 && oh >= 480) {
                                float pRatio = (float) Math.max(pw, ph) / (float) Math.min(pw, ph);
                                float oRatio = (float) Math.max(ow, oh) / (float) Math.min(ow, oh);
                                if (Math.abs(oRatio - pRatio) <= 0.025f && !isStretchMarkedActive(ctx)) {
                                    if (ctx != null) {
                                        ctx.getApplicationContext()
                                                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                                                .edit().putInt("oem_base_w", ow).putInt("oem_base_h", oh).apply();
                                    }
                                    return new int[]{ow, oh};
                                }
                            }
                        } else if (ctx != null && !isStretchMarkedActive(ctx)) {
                            ctx.getApplicationContext()
                                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                                    .edit().remove("oem_base_w").remove("oem_base_h").apply();
                        }
                        if (ctx != null && isStretchMarkedActive(ctx)) {
                            android.content.SharedPreferences sp = ctx.getApplicationContext()
                                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
                            int bw = sp.getInt("oem_base_w", 0);
                            int bh = sp.getInt("oem_base_h", 0);
                            if (bw >= 480 && bh >= 480) return new int[]{bw, bh};
                        }
                        return new int[]{pw, ph};
                    }
                }
            }
        } catch (Throwable ignored) {}
        return OemDisplayStretchLib.queryTruePhysicalSize();
    }

    static boolean syncAndCheckActiveOnDevice(Context ctx) {
        String out = runReliableShell("wm size 2>&1 || cmd window size 2>&1", false);
        if (out != null && PHYS_PAT.matcher(out).find()) {
            boolean real = !isConfirmedNativeReset(ctx, out);
            markStretchActive(ctx, real);
            return real;
        }
        return isStretchMarkedActive(ctx);
    }

    public static boolean hasActiveOverrideOnDevice() {
        try {
            String out = runReliableShell("wm size 2>&1 || cmd window size 2>&1", false);
            return out != null && PHYS_PAT.matcher(out).find() && !isConfirmedNativeReset(null, out);
        } catch (Throwable ignored) { return false; }
    }

    static boolean executeHardResetNow(Context ctx) {
        for (int i = 0; i < 3 && !ShizukuManager.isPermissionGranted(); i++) {
            try { ShizukuManager.tryRequestBinder(ctx); Thread.sleep(150L); } catch (Throwable ignored) {}
        }
        if (!ShizukuManager.isPermissionGranted()) return false;
        disarmLockscreenShellGuard();
        try {
            int oemW = 0, oemH = 0;
            if (ctx != null) {
                android.content.SharedPreferences sp = ctx.getApplicationContext()
                        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
                oemW = sp.getInt("oem_base_w", 0);
                oemH = sp.getInt("oem_base_h", 0);
            }
            if (oemW >= 480 && oemH >= 480) {
                if (OemDisplayStretchLib.applyUniversalWmSize(oemW, oemH)) {
                    markStretchActive(ctx, false);
                    return true;
                }
            }
            int dispId = OemDisplayStretchLib.queryActiveDisplayId();
            String dTail = (dispId > 0)
                    ? ("wm size reset -d " + dispId + " >/dev/null 2>&1; cmd window size reset -d " + dispId + " >/dev/null 2>&1; ") : "";
            String pass1 = "settings delete global display_size_forced >/dev/null 2>&1; "
                    + "wm size reset >/dev/null 2>&1; cmd window size reset >/dev/null 2>&1; "
                    + "wm size reset -d 0 >/dev/null 2>&1; cmd window size reset -d 0 >/dev/null 2>&1; "
                    + dTail + "wm size 2>&1 || cmd window size 2>&1";
            String out1 = runReliableShell(pass1, false);
            if (isConfirmedNativeReset(ctx, out1)) { markStretchActive(ctx, false); return true; }

            String physArg = "";
            Matcher m = PHYS_PAT.matcher(out1 == null ? "" : out1);
            if (m.find()) physArg = m.group(1) + "x" + m.group(2);
            else {
                int[] ps = OemDisplayStretchLib.queryTruePhysicalSize();
                if (ps != null && ps.length == 2) physArg = ps[0] + "x" + ps[1];
            }
            String physCmd = physArg.isEmpty() ? "" : ("wm size " + physArg + " >/dev/null 2>&1; cmd window size " + physArg + " >/dev/null 2>&1; sleep 0.08; ");
            String pass2 = "settings delete global display_size_forced >/dev/null 2>&1; " + physCmd
                    + "wm size reset >/dev/null 2>&1; cmd window size reset >/dev/null 2>&1; "
                    + "wm size reset -d 0 >/dev/null 2>&1; " + dTail + "wm size 2>&1 || cmd window size 2>&1";
            String out2 = runReliableShell(pass2, true);
            if (isConfirmedNativeReset(ctx, out2)) { markStretchActive(ctx, false); return true; }

            String pass3 = "settings put global display_size_forced null >/dev/null 2>&1; "
                    + "settings delete global display_size_forced >/dev/null 2>&1; "
                    + "wm size reset >/dev/null 2>&1; cmd window size reset >/dev/null 2>&1; "
                    + "wm size 2>&1 || cmd window size 2>&1";
            String out3 = runReliableShell(pass3, true);
            boolean ok3 = isConfirmedNativeReset(ctx, out3);
            if (ok3) markStretchActive(ctx, false);
            return ok3;
        } catch (Throwable ignored) { return false; }
    }
}
