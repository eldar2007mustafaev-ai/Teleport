package com.teleport.so2.p0;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class PingLockVpnService extends VpnService {
    public static final String ACTION_START = "com.teleport.so2.PINGLOCK_START";
    public static final String ACTION_STOP = "com.teleport.so2.PINGLOCK_STOP";
    private static final String PREF = "so2_tp_cfg_v10";

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final AtomicLong BLOCKED_PKTS = new AtomicLong(0L);
    private static final AtomicLong BLOCKED_BYTES = new AtomicLong(0L);
    private static volatile int GAMES_COUNT = 0;
    public static volatile Runnable stateListener = null;

    private volatile ParcelFileDescriptor tunFd;
    private volatile Thread drainThread;

    public static boolean isRunning() { return RUNNING.get(); }
    public static long getBlockedPackets() { return BLOCKED_PKTS.get(); }
    public static long getBlockedKb() { return BLOCKED_BYTES.get() / 1024L; }
    public static int getBypassedGamesCount() { return GAMES_COUNT; }

    public static boolean isAllowDiscord(Context c) {
        return c != null && c.getSharedPreferences(PREF, MODE_PRIVATE).getBoolean("pl_allow_discord", true);
    }
    public static boolean isAllowTelegram(Context c) {
        return c != null && c.getSharedPreferences(PREF, MODE_PRIVATE).getBoolean("pl_allow_tg", false);
    }
    public static void setAllowDiscord(Context c, boolean on) {
        if (c != null) c.getSharedPreferences(PREF, MODE_PRIVATE).edit().putBoolean("pl_allow_discord", on).apply();
    }
    public static void setAllowTelegram(Context c, boolean on) {
        if (c != null) c.getSharedPreferences(PREF, MODE_PRIVATE).edit().putBoolean("pl_allow_tg", on).apply();
    }

    public static void stop(Context c) {
        if (c == null) return;
        try {
            Intent i = new Intent(c.getApplicationContext(), PingLockVpnService.class);
            i.setAction(ACTION_STOP);
            c.getApplicationContext().startService(i);
        } catch (Throwable ignored) {}
    }

    public static void refreshIfRunning(Context c) {
        if (c != null && RUNNING.get()) PingLockConsentActivity.startOrRequest(c);
    }

    private static void notifyUi() {
        Runnable r = stateListener;
        if (r != null) try { r.run(); } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopTunnel();
            stopSelf();
            return START_NOT_STICKY;
        }
        startTunnel();
        return START_STICKY;
    }

    private synchronized void startTunnel() {
        stopTunnel();
        try {
            Builder b = new Builder();
            b.setSession("PingLock");
            b.setMtu(1500);
            b.addAddress("10.215.173.1", 32);
            b.addRoute("0.0.0.0", 0);
            try { b.addAddress("fd00:1:fd00:1::1", 128); b.addRoute("::", 0); } catch (Throwable ignored) {}
            b.addDnsServer("1.1.1.1");
            b.addDnsServer("8.8.8.8");
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);

            Set<String> games = FixSensCoreLib.collectInstalledGamePackages(this);
            GAMES_COUNT = games.size();
            Set<String> bypass = new LinkedHashSet<>(games);
            bypass.add(getPackageName());
            if (isAllowDiscord(this)) {
                bypass.add("com.discord");
                bypass.add("com.teamspeak.ts3client");
            }
            if (isAllowTelegram(this)) {
                bypass.add("org.telegram.messenger");
                bypass.add("org.telegram.messenger.web");
                bypass.add("org.thunderdog.challegram");
                bypass.add("com.exteragram.messenger");
                bypass.add("uz.unnarsx.cherrygram");
                bypass.add("tw.nekomimi.nekogram");
            }
            for (String pkg : bypass) {
                try { b.addDisallowedApplication(pkg); } catch (Throwable ignored) {}
            }

            ParcelFileDescriptor pfd = b.establish();
            if (pfd == null) {
                RUNNING.set(false);
                notifyUi();
                return;
            }
            tunFd = pfd;
            BLOCKED_PKTS.set(0L);
            BLOCKED_BYTES.set(0L);
            RUNNING.set(true);
            notifyUi();

            Thread t = new Thread(() -> {
                byte[] buf = new byte[32768];
                try (FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
                    while (RUNNING.get() && !Thread.currentThread().isInterrupted()) {
                        int n = in.read(buf);
                        if (n > 0) {
                            BLOCKED_PKTS.incrementAndGet();
                            BLOCKED_BYTES.addAndGet(n);
                        } else if (n < 0) {
                            break;
                        }
                    }
                } catch (Throwable ignored) {}
            }, "pinglock-sink");
            t.setDaemon(true);
            drainThread = t;
            t.start();
        } catch (Throwable ignored) {
            RUNNING.set(false);
            notifyUi();
        }
    }

    private synchronized void stopTunnel() {
        RUNNING.set(false);
        Thread t = drainThread;
        drainThread = null;
        if (t != null) t.interrupt();
        ParcelFileDescriptor pfd = tunFd;
        tunFd = null;
        if (pfd != null) try { pfd.close(); } catch (Throwable ignored) {}
        notifyUi();
    }

    @Override public void onRevoke() { stopTunnel(); super.onRevoke(); }
    @Override public void onDestroy() { stopTunnel(); super.onDestroy(); }

    public static String measurePingAndJitter() {
        long[] res = new long[3];
        int ok = 0;
        String[] hosts = {"1.1.1.1", "8.8.8.8", "1.1.1.1"};
        for (int i = 0; i < hosts.length; i++) {
            long t0 = System.nanoTime();
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(hosts[i], 443), 1200);
                res[ok++] = Math.max(1L, (System.nanoTime() - t0) / 1_000_000L);
            } catch (Throwable ignored) {}
        }
        if (ok == 0) return "Нет сети";
        long sum = 0, min = Long.MAX_VALUE, max = 0;
        for (int i = 0; i < ok; i++) {
            sum += res[i];
            if (res[i] < min) min = res[i];
            if (res[i] > max) max = res[i];
        }
        long avg = sum / ok;
        long jit = max - min;
        return avg + " мс · джиттер " + jit + " мс";
    }
}
