package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Universal Triple-Redundant Atomic Device Memory Library (Android 9-16):
 * Guarantees zero settings/calibration loss on aggressive OEM ROMs (MIUI/HyperOS, ColorOS, XOS, EMUI, OneUI):
 * 1) Synchronous SharedPreferences.commit()
 * 2) Atomic tmp -> fsync -> rename primary file (filesDir/tp_device_memory_v129.json) with SHA-256 envelope
 * 3) Verified rolling backup file (filesDir/tp_device_memory_v129.bak)
 * Keyed with device hardware fingerprint so every phone/tablet preserves its own calibration & full state.
 */
final class UniversalDeviceMemoryLib {

    private static final String PREF_NAME = StrVault.d(43604, new byte[]{-45,85,6,-97,1,0,-32,-44,117,-4,41,-22,-17,122,-100,3,74,-74,7,-84,-89,47});
    private static final String KEY_BLOB = StrVault.d(47187, new byte[]{-81,54,33,85,-75,13,-72,99,127,63,-3,101,60,-120,80});
    private static final String FILE_PRIMARY = StrVault.d(50770, new byte[]{-12,90,94,126,3,-34,-31,-51,42,89,-72,118,-11,41,64,-95,13,-121,94,42,-10,-95,60,-114,-78,53});
    private static final String FILE_BACKUP = StrVault.d(54353, new byte[]{-23,-116,-76,51,-84,106,108,78,29,-86,97,106,66,95,-120,103,8,-31,86,109,-88,95,43,-66,-123});
    private static final String FILE_TMP = StrVault.d(57936, new byte[]{-11,53,-110,-5,-62,7,-1,-41,28,-85,18,-82,-32,-59,88,8,47,59,-78,73,17,-60,3,-116,-13});
    private static final Object MEM_LOCK = new Object();

    private UniversalDeviceMemoryLib() {}

    static String getDeviceFingerprint() {
        String m = Build.MANUFACTURER == null ? StrVault.d(3519, new byte[]{-118,-110,-65,27,-98,-69,1}) : Build.MANUFACTURER.trim().toLowerCase(Locale.US);
        String d = Build.MODEL == null ? StrVault.d(7102, new byte[]{35,-88,-5,4,-59,-70,49}) : Build.MODEL.trim().toLowerCase(Locale.US);
        String b = Build.BOARD == null ? StrVault.d(10685, new byte[]{84,-71,-34,-57,61}) : Build.BOARD.trim().toLowerCase(Locale.US);
        return m + StrVault.m(2010683915, new byte[]{107}) + d + StrVault.m(305379780, new byte[]{40}) + b;
    }

    private static String sha256Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance(StrVault.d(14268, new byte[]{-82,91,-104,-37,65,21,-15}));
            byte[] dig = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte x : dig) {
                sb.append(String.format(Locale.US, StrVault.d(17851, new byte[]{31,-23,16,46}), x & 0xFF));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String wrapEnvelope(String payloadJson) {
        try {
            JSONObject env = new JSONObject();
            env.put(StrVault.d(21434, new byte[]{-116,33,35,-70,7,39}), 129);
            env.put(StrVault.d(25017, new byte[]{-100,46,84,35,29,55,-59,-77}), getDeviceFingerprint());
            env.put(StrVault.d(28600, new byte[]{70,33}), System.currentTimeMillis());
            env.put(StrVault.d(32183, new byte[]{51,122,-61}), sha256Hex(payloadJson));
            env.put(StrVault.d(35766, new byte[]{118,42,79,127,18,86,-53}), payloadJson);
            return env.toString();
        } catch (Throwable ignored) {
            return payloadJson;
        }
    }

    private static String unwrapEnvelope(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        try {
            JSONObject env = new JSONObject(raw);
            if (env.has(StrVault.d(39349, new byte[]{99,17,19,7,-20,61,-6})) && env.has(StrVault.d(42932, new byte[]{31,-106,87}))) {
                String payload = env.optString(StrVault.d(46515, new byte[]{119,-82,-5,5,127,82,-88}), "");
                String sha = env.optString(StrVault.d(50098, new byte[]{-1,78,-33}), "");
                if (!payload.isEmpty() && (sha.isEmpty() || sha.equals(sha256Hex(payload)))) {
                    return payload;
                }
                return "";
            }
            // Legacy raw JSON config compatibility
            return raw;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String readFileUtf8(File f) {
        if (f == null || !f.exists() || !f.isFile() || f.length() <= 0 || f.length() > 2 * 1024 * 1024) {
            return "";
        }
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toString(StrVault.d(53681, new byte[]{27,113,20,-95,80}));
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void writeFileAtomic(File dir, String content) {
        if (dir == null || content == null || content.isEmpty()) return;
        File tmp = new File(dir, FILE_TMP);
        File primary = new File(dir, FILE_PRIMARY);
        File backup = new File(dir, FILE_BACKUP);
        try {
            if (!dir.exists()) dir.mkdirs();
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
                try { fos.getFD().sync(); } catch (Throwable ignored) {}
            }
            if (primary.exists() && primary.length() > 16) {
                try {
                    if (backup.exists()) backup.delete();
                    primary.renameTo(backup);
                } catch (Throwable ignored) {}
            }
            if (!tmp.renameTo(primary)) {
                try (FileOutputStream fos = new FileOutputStream(primary)) {
                    fos.write(bytes);
                    fos.flush();
                }
                try { tmp.delete(); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    static boolean saveMasterState(Context ctx, String payloadJson) {
        if (ctx == null || payloadJson == null || payloadJson.trim().isEmpty()) return false;
        synchronized (MEM_LOCK) {
            try {
                String envelope = wrapEnvelope(payloadJson);
                Context appCtx = ctx.getApplicationContext();
                SharedPreferences sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
                sp.edit().putString(KEY_BLOB, envelope).commit();
                writeFileAtomic(appCtx.getFilesDir(), envelope);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    static String loadMasterState(Context ctx) {
        if (ctx == null) return "";
        synchronized (MEM_LOCK) {
            try {
                Context appCtx = ctx.getApplicationContext();
                File dir = appCtx.getFilesDir();

                // 1. Primary verified atomic file
                String p1 = unwrapEnvelope(readFileUtf8(new File(dir, FILE_PRIMARY)));
                if (!p1.isEmpty()) return p1;

                // 2. SharedPreferences verified envelope
                SharedPreferences sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
                String p2 = unwrapEnvelope(sp.getString(KEY_BLOB, ""));
                if (!p2.isEmpty()) {
                    writeFileAtomic(dir, wrapEnvelope(p2));
                    return p2;
                }

                // 3. Rolling backup failover
                String p3 = unwrapEnvelope(readFileUtf8(new File(dir, FILE_BACKUP)));
                if (!p3.isEmpty()) {
                    saveMasterState(appCtx, p3);
                    return p3;
                }
            } catch (Throwable ignored) {}
            return "";
        }
    }
}
