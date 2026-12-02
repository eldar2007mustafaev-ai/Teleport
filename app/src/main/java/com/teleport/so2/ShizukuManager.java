package com.teleport.so2;

import android.content.Context;
import android.content.pm.PackageManager;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import rikka.shizuku.Shizuku;

public class ShizukuManager {

    private static volatile ShizukuExecutor sharedExecutor;

    public static void init(Context context) {
        if (context != null && sharedExecutor == null) {
            synchronized (ShizukuManager.class) {
                if (sharedExecutor == null) {
                    sharedExecutor = new ShizukuExecutor(context.getApplicationContext());
                }
            }
        }
    }

    public static void prewarm(Context context) {
        init(context);
        try {
            if (isPermissionGranted()) {
                ShizukuExecutor exec = getExecutor();
                if (exec != null) exec.executeCommand("true");
            }
        } catch (Throwable ignored) {}
    }

    private static ShizukuExecutor getExecutor() {
        if (sharedExecutor == null) {
            Context appCtx = TeleportApp.getInstance();
            if (appCtx != null) {
                init(appCtx);
            }
        }
        return sharedExecutor;
    }

    public static boolean isPermissionGranted() {
        try {
            if (Shizuku.isPreV11() || !Shizuku.pingBinder()) {
                return false;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable e) {
            return false;
        }
    }

    private static Method findNewProcessMethod() {
        try {
            Method m = Shizuku.class.getDeclaredMethod(
                    "newProcess",
                    String[].class,
                    String[].class,
                    String.class
            );
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            for (Method m : Shizuku.class.getDeclaredMethods()) {
                if ("newProcess".equals(m.getName()) && m.getParameterTypes().length == 3) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    /**
     * Direct Shizuku.newProcess execution capturing both exit status and stdout without pipe deadlock.
     */
    public static ShizukuExecutor.CommandResult execDirectWithOutput(String command) {
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return new ShizukuExecutor.CommandResult(false, -1, "");
        }
        Process process = null;
        try {
            Method newProcessMethod = findNewProcessMethod();
            if (newProcessMethod == null) {
                return new ShizukuExecutor.CommandResult(false, -1, "");
            }
            process = (Process) newProcessMethod.invoke(
                    null,
                    new String[]{"sh", "-c", command},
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

                boolean done = process.waitFor(4500, TimeUnit.MILLISECONDS);
                if (!done) {
                    try { process.destroyForcibly(); } catch (Throwable ignored) {}
                    return new ShizukuExecutor.CommandResult(false, -2, sb.toString().trim());
                }
                try { reader.join(300); } catch (InterruptedException ignored) {}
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
                    new String[]{"sh"},
                    null,
                    null
            );
            if (process != null) {
                try (OutputStream os = process.getOutputStream()) {
                    os.write((command + "\nexit\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                boolean done = process.waitFor(4500, TimeUnit.MILLISECONDS);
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

    public static void execCommand(String command) {
        if (command == null || command.trim().isEmpty()) {
            return;
        }
        try {
            if (!isPermissionGranted()) {
                return;
            }
            ShizukuExecutor exec = getExecutor();
            if (exec != null) {
                exec.executeCommand(command);
                return;
            }
            execDirectFallback(command);
        } catch (Throwable ignored) {}
    }

    public static String execCommandOutput(String command) {
        if (command == null || command.trim().isEmpty() || !isPermissionGranted()) {
            return "";
        }
        try {
            ShizukuExecutor exec = getExecutor();
            if (exec != null) {
                ShizukuExecutor.CommandResult res = exec.executeCommand(command);
                if (res != null && res.output != null) {
                    return res.output.trim();
                }
            }
        } catch (Throwable ignored) {}
        ShizukuExecutor.CommandResult direct = execDirectWithOutput(command);
        return (direct != null && direct.output != null) ? direct.output.trim() : "";
    }
}
