package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Layer 28: 10-Second Encrypted Server Availability Guard & Invisible Kill-Switch.
 * - Probes license server every 10 seconds through NetSecurityGuard (anti-MITM/proxy/sniffer)
 * - On server loss: trips C++ so2_pulse_core invisible kill-switch, halts all functions &
 *   forces fullscreen key screen with StrVault.d(54859, new byte[]{-14,122,120,108,-5,-104,88,12,15,105,-60,45,-38,-72,41,-78,18,-59,47,25,-36,50,52,-72,-109,-33,80,-39,56,56,-70,-85,82,48,126,-53,29,-83,82,105,9,-33,22,84,46,-111,-46,-72,24,73,-65,92,34,-115,-70,22,85,103,-12,-19,11,-22,94,107,-98,-5,50,-88,-108,47,44,89,-47,-101,46,-104,-67,-72,-25,-56,-41,100})
 * - On server recovery: re-arms C++ lease and automatically restores unlocked session
 */
public final class ServerPulseGuard {

    public interface PulseListener {
        void onServerPulseStateChanged(boolean reachable, String reason);
    }

    private static final String MSG_SERVER_DOWN = StrVault.d(50193, new byte[]{2,43,-80,89,2,7,-98,16,-29,-45,-89,-86,103,-10,-44,-126,52,65,-115,66,-14,-74,31,-69,-42,113,61,88,102,-110,-54,-61,85,32,42,117,-71,46,69,104,-97,110,58,-82,-77,-78,117,121,-79,72,10,-62,-43,82,-40,53,41,84,-26,87,-33,-99,-41,86,-112,40,-12,61,47,-44,100,-81,-72,67,1,127,11,-120,99,19,-85,54});

    private static final AtomicBoolean started = new AtomicBoolean(false);
    private static final AtomicBoolean serverReachable = new AtomicBoolean(true);
    private static final AtomicBoolean appForeground = new AtomicBoolean(true);
    private static final AtomicBoolean checkInFlight = new AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicInteger consecutiveFailures = new java.util.concurrent.atomic.AtomicInteger(0);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, StrVault.d(52123, new byte[]{15,127,-38,-73,95,43,12,93}));
        t.setDaemon(true);
        return t;
    });

    private static volatile Context appCtx;
    private static volatile long lastForegroundResumeMs = 0L;
    private static volatile WeakReference<PulseListener> listenerRef = new WeakReference<>(null);

    private ServerPulseGuard() {}

    public static void start(Context ctx) {
        if (ctx == null) return;
        appCtx = ctx.getApplicationContext();
        if (!started.compareAndSet(false, true)) return;
        scheduler.scheduleWithFixedDelay(ServerPulseGuard::runPulseCheck, 2L, 10L, TimeUnit.SECONDS);
    }

    public static void attachListener(PulseListener listener) {
        listenerRef = new WeakReference<>(listener);
        if (listener != null && !serverReachable.get()) {
            mainHandler.post(() -> {
                try { listener.onServerPulseStateChanged(false, MSG_SERVER_DOWN); } catch (Throwable ignored) {}
            });
        }
    }

    static boolean isAppInForeground() {
        return appForeground.get();
    }

    public static void setForeground(boolean fg) {
        appForeground.set(fg);
        NativeGuard.reportServerPulse(true, fg);
        if (fg) {
            lastForegroundResumeMs = System.currentTimeMillis();
            consecutiveFailures.set(0);
            scheduler.schedule(ServerPulseGuard::runPulseCheck, 4000L, TimeUnit.MILLISECONDS);
        }
    }

    static void triggerImmediateCheck() {
        if (appCtx == null) return;
        scheduler.execute(ServerPulseGuard::runPulseCheck);
    }

    static void markReachableFromAuth() {
        consecutiveFailures.set(0);
        serverReachable.set(true);
        NativeGuard.reportServerPulse(true, appForeground.get());
    }

    public static boolean isServerReachable() {
        return serverReachable.get() && NativeGuard.isServerPulseAlive();
    }

    private static void killAllFunctionsHard(Context ctx) {
        try { TeleportEngine.stopTeleport(); } catch (Throwable ignored) {}
        try { O0lI.requestStop(ctx); } catch (Throwable ignored) {}
        try { TeleportNotifControl.dismissAll(ctx); } catch (Throwable ignored) {}
        try {
            if (ctx != null) {
                ctx.stopService(new Intent(ctx, IlO0.class));
            }
        } catch (Throwable ignored) {}
    }

    private static void runPulseCheck() {
        if (!checkInFlight.compareAndSet(false, true)) return;
        try {
            Context ctx = (appCtx != null) ? appCtx : I0lO.getInstance();
            if (ctx == null) return;
            boolean fg = appForeground.get();
            // CRITICAL GAMEPLAY FIX: NEVER probe or kill the engine while Teleport PRO is in the background!
            // Android Game Mode / Doze blocks background sockets for Teleport PRO while playing Standoff 2.
            if (!fg || (System.currentTimeMillis() - lastForegroundResumeMs) < 4000L) {
                return;
            }

            boolean ok;
            if (!NetGate.isOnline(ctx)) {
                ok = false;
            } else {
                ok = ApiManager.pingServerReachable(ctx);
                if (!ok && NetGate.isOnline(ctx)) {
                    try { Thread.sleep(600L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                    ok = ApiManager.pingServerReachable(ctx);
                }
            }

            if (ok) {
                consecutiveFailures.set(0);
                NativeGuard.reportServerPulse(true, fg);
            } else {
                int fails = consecutiveFailures.incrementAndGet();
                if (fails < 5) {
                    // Single transient network blip while online -> keep session alive and re-check next cycle
                    return;
                }
                NativeGuard.reportServerPulse(false, fg);
            }
            boolean nativeOk = ok && NativeGuard.isServerPulseAlive();
            boolean prev = serverReachable.getAndSet(nativeOk);

            if (!nativeOk) {
                killAllFunctionsHard(ctx);
                final PulseListener l = listenerRef.get();
                if (l != null) {
                    mainHandler.post(() -> {
                        try { l.onServerPulseStateChanged(false, MSG_SERVER_DOWN); } catch (Throwable ignored) {}
                    });
                }
            } else if (!prev) {
                final PulseListener l = listenerRef.get();
                if (l != null) {
                    mainHandler.post(() -> {
                        try { l.onServerPulseStateChanged(true, ""); } catch (Throwable ignored) {}
                    });
                }
            }
        } catch (Throwable ignored) {
        } finally {
            checkInFlight.set(false);
        }
    }
}
