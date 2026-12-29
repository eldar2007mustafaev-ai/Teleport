package com.teleport.so2.p0;

import android.content.Context;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OemUninstallCleanupGuardLib {

    private static final ExecutorService CLEAN_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tp-clean-once");
        t.setDaemon(true);
        return t;
    });

    private static final String SCRUB_CMD =
            "for pf in /data/local/tmp/.hw_disp_cal.w.p /data/local/tmp/.hw_disp_cal.p /data/local/tmp/.tp_uwatch.pid /data/local/tmp/.tp_r*.pid /data/local/tmp/so2_relay.pid; do "
            + "[ -f \"$pf\" ] && kill -9 $(cat \"$pf\" 2>/dev/null) 2>/dev/null; done; "
            + "rm -f /data/local/tmp/.hw_disp_cal* /data/local/tmp/.tp_uwatch* /data/local/tmp/.tp_r* /data/local/tmp/so2_relay* 2>/dev/null; "
            + "settings delete global enable_gpu_debug_layers 2>/dev/null; "
            + "settings delete global gpu_debug_app 2>/dev/null; "
            + "settings delete global gpu_debug_layer_app 2>/dev/null; "
            + "settings delete global gpu_debug_layers 2>/dev/null; "
            + "settings delete global angle_gl_driver_selection_pkgs 2>/dev/null; "
            + "settings delete global angle_gl_driver_selection_values 2>/dev/null; "
            + "settings delete global angle_debug_package 2>/dev/null;";

    private OemUninstallCleanupGuardLib() {}

    static void armWatchdogAsync(Context ctx) {
        // Disabled: zero background shell daemons allowed.
    }

    static void disarmIfAllCleanAsync(Context ctx, boolean engineOn) {
        if (ctx == null || !ShizukuManager.isPermissionGranted()) return;
        CLEAN_EXEC.execute(() -> {
            try { ShizukuManager.execCommand(SCRUB_CMD); } catch (Throwable ignored) {}
        });
    }

    public static void healOrphanedGraphicsOnStartupAsync(Context ctx) {
        if (ctx == null || !ShizukuManager.isPermissionGranted()) return;
        CLEAN_EXEC.execute(() -> {
            try { ShizukuManager.execCommand(SCRUB_CMD); } catch (Throwable ignored) {}
        });
    }
}
