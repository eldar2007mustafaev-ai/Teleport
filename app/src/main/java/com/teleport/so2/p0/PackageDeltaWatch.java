package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PackageDeltaWatch {

    private static final AtomicBoolean started = new AtomicBoolean(false);
    private static volatile List<String> cachedCatalog = null;

    private PackageDeltaWatch() {}

    private static List<String> loadCatalog(Context ctx) {
        List<String> existing = cachedCatalog;
        if (existing != null) return existing;
        List<String> list = new ArrayList<>();
        try (InputStream is = ctx.getAssets().open(StrVault.d(14961, new byte[]{-54,-81,-97,99,-56,41,53,-57,113,-118,-42,118,-72}))) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            byte[] data = bos.toByteArray();
            if (data.length >= 6 && data[0] == 'T' && data[1] == 'P' && data[2] == 'S' && data[3] == 'H') {
                int count = (data[4] & 0xFF) | ((data[5] & 0xFF) << 8);
                int pos = 6;
                final int[] seed = new int[]{
                    0x5A, 0xC3, 0x19, 0xE7, 0x42, 0x8B, 0x6F, 0xD1,
                    0x24, 0xA8, 0x3E, 0xF5, 0x71, 0x0C, 0x96, 0xBD
                };
                for (int idx = 0; idx < count && pos + 2 <= data.length; idx++) {
                    int len = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8);
                    pos += 2;
                    if (len <= 0 || pos + len > data.length) break;
                    byte[] dec = new byte[len];
                    for (int i = 0; i < len; i++) {
                        int k = seed[(i + idx * 3) & 15] ^ ((i * 29 + idx * 17 + 0x4D) & 0xFF);
                        dec[i] = (byte) ((data[pos + i] & 0xFF) ^ k);
                    }
                    pos += len;
                    list.add(new String(dec, StandardCharsets.UTF_8).toLowerCase(Locale.US));
                }
            }
        } catch (Throwable ignored) {}
        cachedCatalog = list;
        return list;
    }

    private static boolean isHostilePackage(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String low = pkg.toLowerCase(Locale.US);
        for (String needle : loadCatalog(ctx)) {
            if (low.equals(needle) || low.contains(needle)) return true;
        }
        return false;
    }

    private static void scanInstalledAsync(final Context appCtx) {
        Thread t = new Thread(() -> {
            try {
                PackageManager pm = appCtx.getPackageManager();
                if (pm == null) return;
                for (String pkg : loadCatalog(appCtx)) {
                    try {
                        pm.getPackageInfo(pkg, 0);
                        NativeGuard.reportHoneypotTripped(true);
                        return;
                    } catch (PackageManager.NameNotFoundException ignored) {
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }, StrVault.d(28606, new byte[]{-100,37,52,65,92,108,95,-120,97,-39,-85,-74}));
        t.setDaemon(true);
        t.start();
    }

    public static void start(Context ctx) {
        if (ctx == null || !started.compareAndSet(false, true)) return;
        final Context appCtx = ctx.getApplicationContext();
        scanInstalledAsync(appCtx);
        try {
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || intent.getData() == null) return;
                    String pkg = intent.getData().getSchemeSpecificPart();
                    if (isHostilePackage(appCtx, pkg)) {
                        NativeGuard.reportHoneypotTripped(true);
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_PACKAGE_ADDED);
            filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            filter.addDataScheme(StrVault.d(32189, new byte[]{6,23,12,86,48,-62,-75}));
            if (Build.VERSION.SDK_INT >= 33) {
                // v373: protected-broadcast от системы — спуфинг и так невозможен,
                // RECEIVER_NOT_EXPORTED строгче и снимает вопросы Play-ревью
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                appCtx.registerReceiver(receiver, filter);
            }
        } catch (Throwable ignored) {}
    }
}
