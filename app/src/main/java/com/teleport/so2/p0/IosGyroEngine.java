package com.teleport.so2.p0;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

public final class IosGyroEngine {
    private static final int PORT = 41927;
    private static final int MAGIC = 0x4759524F; // "GYRO"

    private static volatile boolean sEnabled = false;
    private static volatile float sSens = 1.0f;
    private static volatile float sAlpha = 1.0f;
    private static volatile float sDeadzoneRadS = 0.003f;
    private static volatile boolean sResetBiasReq = false;

    private static final Object LOCK = new Object();
    private static HandlerThread sThread;
    private static Handler sHandler;
    private static SensorManager sSm;
    private static DatagramSocket sSock;
    private static InetAddress sLoopback;

    private static long sLastNs = 0L;
    private static float sBiasX = 0f, sBiasY = 0f;
    private static float sFiltX = 0f, sFiltY = 0f;
    private static final byte[] sBuf = new byte[32];
    private static final ByteBuffer sBb = ByteBuffer.wrap(sBuf).order(ByteOrder.LITTLE_ENDIAN);

    private static final SensorEventListener LISTENER = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent ev) {
            if (!sEnabled || ev.values == null || ev.values.length < 3) return;
            long ts = ev.timestamp;
            if (sLastNs == 0L || ts <= sLastNs) {
                sLastNs = ts;
                return;
            }
            float dt = (ts - sLastNs) * 1e-9f;
            sLastNs = ts;
            if (dt <= 0.0002f || dt > 0.05f) return;

            float wx = ev.values[0];
            float wy = ev.values[1];
            if (ev.sensor.getType() == Sensor.TYPE_GYROSCOPE_UNCALIBRATED && ev.values.length >= 6) {
                wx -= ev.values[3];
                wy -= ev.values[4];
            }

            if (sResetBiasReq) {
                sBiasX = wx;
                sBiasY = wy;
                sFiltX = 0f;
                sFiltY = 0f;
                sResetBiasReq = false;
                return;
            }

            float cx = wx - sBiasX;
            float cy = wy - sBiasY;

            // Gentle stillness auto-bias tracker (eliminates Android gyro drift completely)
            float mag = (float) Math.sqrt(cx * cx + cy * cy);
            if (mag < 0.022f) {
                sBiasX += cx * 0.02f;
                sBiasY += cy * 0.02f;
                cx = wx - sBiasX;
                cy = wy - sBiasY;
                mag = (float) Math.sqrt(cx * cx + cy * cy);
            }

            // Soft-knee deadzone (zero jump when breaking stillness)
            float dz = sDeadzoneRadS;
            if (dz > 0f) {
                if (mag <= dz) {
                    sFiltX *= 0.5f;
                    sFiltY *= 0.5f;
                    return;
                }
                float keep = (mag - dz) / mag;
                cx *= keep;
                cy *= keep;
            }

            // iOS-style zero-lag response (smooth=0 -> alpha=1.0 raw 1:1)
            float a = sAlpha;
            sFiltX += (cx - sFiltX) * a;
            sFiltY += (cy - sFiltY) * a;

            // Scale rad/s * dt -> normalized short_span fraction (universal across all 4 rotations)
            float scale = 0.65f * sSens * dt;
            float dx = -sFiltY * scale;
            float dy = -sFiltX * scale;
            if (Math.abs(dx) < 1e-6f && Math.abs(dy) < 1e-6f) return;

            sendPacket(dx, dy, 1);
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private static void sendPacket(float dx, float dy, int flags) {
        try {
            if (sSock == null || sSock.isClosed()) {
                sSock = new DatagramSocket();
                sLoopback = InetAddress.getByName("127.0.0.1");
            }
            sBb.clear();
            sBb.putInt(MAGIC);
            sBb.putFloat(dx);
            sBb.putFloat(dy);
            sBb.putInt(flags);
            int len = 16;
            long authKey = getAuthKey();
            if (authKey != 0L) {
                // v373: демоны принимает только пакеты с per-launch ключом;
                // иначе любая локальная апка могла инжектить синтетические тачи
                sBb.putLong(authKey);
                len = 24;
            }
            sSock.send(new DatagramPacket(sBuf, len, sLoopback, PORT));
        } catch (Throwable ignored) {}
    }

    // === v373 Gyro UDP auth ===
    private static final java.security.SecureRandom AUTH_RNG = new java.security.SecureRandom();
    private static volatile long sAuthKey = 0L;
    private static volatile String sAuthKeyHex = null;

    /** Per-launch 64-bit ключ; генерируется лениво и живёт до перезапуска процесса. */
    public static long getAuthKey() {
        long k = sAuthKey;
        if (k == 0L) {
            synchronized (AUTH_RNG) {
                k = sAuthKey;
                if (k == 0L) {
                    byte[] b = new byte[8];
                    AUTH_RNG.nextBytes(b);
                    StringBuilder sb = new StringBuilder(16);
                    for (byte x : b) sb.append(String.format(Locale.US, "%02x", x));
                    sAuthKeyHex = sb.toString();
                    k = Long.parseUnsignedLong(sb.toString(), 16);
                    sAuthKey = k;
                }
            }
        }
        return k;
    }

    /** Строка kv для relay-конфига: '\ngyro_key=<hex>'. Демон требует ключ в каждом пакете. */
    public static String getAuthKeyConfigLine() {
        getAuthKey(); // убедиться, что ключ сгенерирован и hex закэширован
        return "\ngyro_key=" + sAuthKeyHex + "\n";
    }

    public static void resetBias() {
        sResetBiasReq = true;
    }

    public static void configure(Context ctx, boolean enabled, int sensPct, int smoothPct, int deadzone) {
        if (ctx == null) return;
        if (enabled && !TouchRelayController.isRelayDaemonAlive()) enabled = false;
        sSens = Math.max(50, Math.min(400, sensPct)) / 100.0f;
        float sm = Math.max(0, Math.min(100, smoothPct)) / 100.0f;
        sAlpha = Math.max(0.18f, 1.0f - sm * 0.80f);
        sDeadzoneRadS = Math.max(0, Math.min(30, deadzone)) * 0.0018f;

        synchronized (LOCK) {
            if (enabled) {
                boolean wasEnabled = sEnabled;
                sEnabled = true;
                if (!wasEnabled || sThread == null || !sThread.isAlive()) {
                    sSm = (SensorManager) ctx.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
                    if (sSm == null) {
                        sEnabled = false;
                        return;
                    }
                    Sensor sensor = sSm.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED);
                    if (sensor == null) sensor = sSm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
                    if (sensor == null) {
                        sEnabled = false;
                        return;
                    }
                    sLastNs = 0L;
                    sFiltX = 0f;
                    sFiltY = 0f;
                    sThread = new HandlerThread("ios-gyro-raw", Process.THREAD_PRIORITY_URGENT_AUDIO);
                    sThread.start();
                    sHandler = new Handler(sThread.getLooper());
                    sSm.registerListener(LISTENER, sensor, SensorManager.SENSOR_DELAY_FASTEST, 0, sHandler);
                }
            } else {
                sEnabled = false;
                if (sSm != null) {
                    try { sSm.unregisterListener(LISTENER); } catch (Throwable ignored) {}
                }
                Handler h = sHandler;
                HandlerThread t = sThread;
                sHandler = null;
                sThread = null;
                if (h != null) {
                    h.post(() -> {
                        sendPacket(0f, 0f, 0);
                        try { if (sSock != null) sSock.close(); } catch (Throwable ignored) {}
                        sSock = null;
                        if (t != null) t.quitSafely();
                    });
                }
            }
        }
    }
}
