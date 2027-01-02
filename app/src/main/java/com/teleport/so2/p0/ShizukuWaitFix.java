package com.teleport.so2.p0;

import java.util.concurrent.TimeUnit;

/**
 * Фикс бага Shizuku v13 (Android 13-16):
 * Process.waitFor(long, TimeUnit) и Process.isAlive() вызывают exitValue(),
 * а Shizuku Binder кидает IllegalArgumentException("process hasn't exited")
 * вместо IllegalThreadStateException. Здесь ждём строго через блокирующий proc.waitFor().
 */
public final class ShizukuWaitFix {
    private ShizukuWaitFix() {}

    public static boolean waitFor(final Process proc, long timeout, TimeUnit unit) throws InterruptedException {
        if (proc == null) return true;
        long ms = Math.max(50L, unit != null ? unit.toMillis(timeout) : timeout);
        final boolean[] done = new boolean[]{false};
        Thread waiter = new Thread(() -> {
            try {
                proc.waitFor();
                done[0] = true;
            } catch (Throwable ignored) {}
        }, "tp-shz-wait");
        waiter.setDaemon(true);
        waiter.start();
        waiter.join(ms);
        if (!done[0]) {
            waiter.interrupt();
            return false;
        }
        return true;
    }

    public static int safeExitCode(final Process proc) {
        if (proc == null) return -1;
        final int[] code = new int[]{0};
        final boolean[] done = new boolean[]{false};
        Thread waiter = new Thread(() -> {
            try {
                code[0] = proc.waitFor();
                done[0] = true;
            } catch (Throwable ignored) {}
        }, "tp-shz-exit");
        waiter.setDaemon(true);
        waiter.start();
        try {
            waiter.join(2500L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        if (!done[0]) {
            waiter.interrupt();
            try { proc.destroy(); } catch (Throwable ignored) {}
        }
        return code[0];
    }

    public static boolean safeIsAlive(Process proc) {
        if (proc == null) return false;
        try {
            proc.exitValue();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean safeIsAlive(Thread t) {
        return t != null && t.isAlive();
    }
}
