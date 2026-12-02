package com.teleport.so2;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

final class FortressSentinel {

    private FortressSentinel() {}

    static boolean verifyJavaRuntimeLock6(Context context) {
        int flags = 0;
        boolean appOk = false;

        try {
            // Flag bit 0 (1): Application must be genuine TeleportApp (not KillerApplication/StubApp)
            Context appCtx = context.getApplicationContext();
            if (appCtx instanceof TeleportApp) {
                appOk = true;
                flags |= 1;
            }

            // Flag bit 1 (2): Full ClassLoader hierarchy & split APK integrity
            ClassLoader cl = GlMetricsBridge.class.getClassLoader();
            if (cl != null) {
                boolean badCl = false;
                ClassLoader cur = cl;
                int hops = 0;
                while (cur != null && hops < 12) {
                    String clName = cur.getClass().getName().toLowerCase(Locale.US);
                    String clStr = cur.toString().toLowerCase(Locale.US);
                    if (clName.contains(StrVault.d(16640, new byte[]{116,-110,-33,-76,-36,50,-90,-55})) || clStr.contains(StrVault.d(16659, new byte[]{3,-58,-70,-32,-21,-17})) ||
                            clStr.contains(StrVault.d(16678, new byte[]{-45,-63,116,-8,-38,-114,-127})) || clStr.contains(StrVault.d(16716, new byte[]{77,-8,29,23,36,-96,-102,58,37,65,-124,58,-109,-103,74})) ||
                            clStr.contains(StrVault.d(16735, new byte[]{12,36,67,49,-17,-111})) || clStr.contains(StrVault.d(16792, new byte[]{-27,-123,36,124,16,113,-17,-21,82,-39})) ||
                            clStr.contains(StrVault.d(16811, new byte[]{-18,55,0,-49,7})) || clStr.contains(StrVault.d(16830, new byte[]{-59,74,-87,-93,-39,46,79,98}))) {
                        badCl = true;
                        break;
                    }
                    cur = cur.getParent();
                    hops++;
                }
                if (!badCl && context.getApplicationInfo() != null && context.getApplicationInfo().splitSourceDirs != null) {
                    for (String splitPath : context.getApplicationInfo().splitSourceDirs) {
                        if (splitPath != null) {
                            String sp = splitPath.toLowerCase(Locale.US);
                            if (sp.contains(StrVault.d(16868, new byte[]{-9,-29,-10,-111,96,11})) || sp.contains(StrVault.d(16887, new byte[]{35,43,-122,-40})) || sp.contains(StrVault.d(16906, new byte[]{42,-30,117,75,87})) || sp.contains(StrVault.d(16925, new byte[]{-27,81,-41}))) {
                                badCl = true;
                                break;
                            }
                        }
                    }
                }
                if (!badCl) {
                    flags |= 2;
                }
            }

            // Flag bit 2 (4): No dynamic Proxy on PackageManager or global ActivityThread.sPackageManager
            boolean pmsClean = true;
            PackageManager pm = context.getPackageManager();
            if (pm == null || Proxy.isProxyClass(pm.getClass())) {
                pmsClean = false;
            }
            if (pmsClean) {
                try {
                    Class<?> atCls = Class.forName(StrVault.d(17172, new byte[]{-91,1,-121,31,11,-127,55,-79,46,-101,32,-10,55,-127,71,-97,-39,59,124,-101,-79,36,122,-68,-118,-36}));
                    Field spmField = atCls.getDeclaredField(StrVault.d(17191, new byte[]{-92,55,-27,-4,104,-96,-126,-86,-127,50,23,48,-80,20,45}));
                    spmField.setAccessible(true);
                    Object spm = spmField.get(null);
                    if (spm != null) {
                        if (Proxy.isProxyClass(spm.getClass())) {
                            pmsClean = false;
                        } else {
                            String spmName = spm.getClass().getName().toLowerCase(Locale.US);
                            if (spmName.contains(StrVault.d(16735, new byte[]{12,36,67,49,-17,-111})) || spmName.contains(StrVault.d(16773, new byte[]{-107,71,45,79,-82})) ||
                                    spmName.contains(StrVault.d(16716, new byte[]{77,-8,29,23,36,-96,-102,58,37,65,-124,58,-109,-103,74})) || spmName.contains(StrVault.d(16792, new byte[]{-27,-123,36,124,16,113,-17,-21,82,-39})) ||
                                    spmName.contains(StrVault.d(16659, new byte[]{3,-58,-70,-32,-21,-17})) || spmName.contains(StrVault.d(16678, new byte[]{-45,-63,116,-8,-38,-114,-127})) ||
                                    spmName.contains(StrVault.d(16830, new byte[]{-59,74,-87,-93,-39,46,79,98}))) {
                                pmsClean = false;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    // Hidden API restriction on newer Android versions is normal
                }
            }
            if (pmsClean) {
                flags |= 4;
            }

            // Flag bit 3 (8): Call stack must contain no hooking framework frames
            boolean stackClean = true;
            StackTraceElement[] trace = Thread.currentThread().getStackTrace();
            if (trace != null) {
                for (StackTraceElement el : trace) {
                    String cn = el.getClassName().toLowerCase(Locale.US);
                    if (cn.contains(StrVault.d(16659, new byte[]{3,-58,-70,-32,-21,-17})) || cn.contains(StrVault.d(16678, new byte[]{-45,-63,116,-8,-38,-114,-127})) || cn.contains(StrVault.d(16697, new byte[]{-126,122,-12,30,-65,105,-43,103})) ||
                            cn.contains(StrVault.d(16830, new byte[]{-59,74,-87,-93,-39,46,79,98})) || cn.contains(StrVault.d(16849, new byte[]{81,51,-3,-67,-22,3,-4,71,4})) || cn.contains(StrVault.d(16811, new byte[]{-18,55,0,-49,7})) ||
                            cn.contains(StrVault.d(16735, new byte[]{12,36,67,49,-17,-111})) || cn.contains(StrVault.d(16754, new byte[]{-5,-63,-102,-23,72,-100,-51,-27})) || cn.contains(StrVault.d(16792, new byte[]{-27,-123,36,124,16,113,-17,-21,82,-39}))) {
                        stackClean = false;
                        break;
                    }
                }
            }
            if (stackClean) {
                flags |= 8;
            }

            // Flag bit 4 (16): Package name + Anti-Cloner / Anti-VirtualApp data directory verification
            String pkg = context.getPackageName();
            boolean pkgOk = (pkg != null && pkg.length() == 16 && pkg.startsWith("com.tele") && pkg.endsWith(".so2"));
            boolean clonerDetected = false;
            try {
                File fDir = context.getFilesDir();
                if (fDir != null) {
                    String path = fDir.getAbsolutePath().toLowerCase(Locale.US);
                    if (path.contains(StrVault.d(16944, new byte[]{-104,55,92,-16,96,53,-92})) || path.contains(StrVault.d(16963, new byte[]{31,97,82,-62,-93,9,-70,106})) || path.contains(StrVault.d(16982, new byte[]{-113,86,96,31,-16,-10,50,-74,15}))
                            || path.contains(StrVault.d(17001, new byte[]{110,-4,107,-18,55})) || path.contains(StrVault.d(17020, new byte[]{33,-41,97,107,-9,86})) || path.contains(StrVault.d(17039, new byte[]{-44,93,-1,124}))
                            || path.contains(StrVault.d(17058, new byte[]{2,-40,-63,72,36,66,17,5})) || path.contains(StrVault.d(17077, new byte[]{-86,106,-52,63,59})) || path.contains(StrVault.d(17096, new byte[]{92,-8,120,113}))
                            || path.contains(StrVault.d(17115, new byte[]{60,-12,-9,78,-37,56,-92,70,113,-33,-71})) || path.contains(StrVault.d(17134, new byte[]{-55,47,104,31,-38,112,-25,-78})) || path.contains(StrVault.d(17153, new byte[]{-6,127,35}))) {
                        clonerDetected = true;
                    }
                    // Genuine Android data path ends with /com.teleport.so2/files and has no nested foreign package
                    if (!clonerDetected && !path.endsWith("/" + pkg + "/files")) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected) {
                        int firstPkg = path.indexOf("/" + pkg + "/");
                        if (firstPkg > 0) {
                            String prefix = path.substring(0, firstPkg);
                            // Genuine prefixes: /data/user/<id> or /data/data or /data/user_de/<id>
                            boolean genuinePrefix = prefix.equals("/data/data")
                                    || prefix.startsWith("/data/user/")
                                    || prefix.startsWith("/data/user_de/");
                            if (!genuinePrefix) {
                                clonerDetected = true;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
            if (pkgOk && !clonerDetected) {
                flags |= 16;
            }

            // Flag bit 5 (32): PatchGuard — verify JNI bridge method count, unified ClassLoader & zero hook frameworks
            boolean patchGuardClean = true;
            try {
                if (GlMetricsBridge.class.getDeclaredMethods().length < 35) {
                    patchGuardClean = false;
                }
                ClassLoader appCl = TeleportApp.class.getClassLoader();
                if (appCl == null
                        || NativeGuard.class.getClassLoader() != appCl
                        || TeleportEngine.class.getClassLoader() != appCl
                        || AndroidBridge.class.getClassLoader() != appCl) {
                    patchGuardClean = false;
                }
                if (patchGuardClean) {
                    String[] hookClasses = new String[]{
                        StrVault.d(39440, new byte[]{12,86,14,-91,57,17,35,93,-58,76,54,5,-109,73,-7,106,27,-45,1,-96,-21,60,-19,45,-22,-76,107,-108,81,-3,-20,-79,-98,81,-118}),
                        StrVault.d(39477, new byte[]{-64,91,89,61,-37,72,127,-16,70,70,108,-1,-97,81,-69,105,-59,117,-45,-100}),
                        StrVault.d(39514, new byte[]{118,-105,73,-41,63,-20,86,-103,-7,25,-77,14,-119,13,-128,-55,78,10,-77,31,-69,-49,91,52,-71,122,75}),
                        StrVault.d(39551, new byte[]{44,20,106,74,123,90,-2,-31,-45,-31,-39,-57,-116,-6,111,-12,-35,-25,-95,-113,62,-84,45,-64,-17,19,-106,100,-9,-44,-53,-73,56,74,59,6,-39})
                    };
                    for (String hc : hookClasses) {
                        try {
                            Class.forName(hc, false, appCl);
                            patchGuardClean = false;
                            break;
                        } catch (ClassNotFoundException ignored) {
                            // Expected on clean devices
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
            if (patchGuardClean) {
                flags |= 32;
            }
        } catch (Throwable t) {
            return false;
        }

        return GlMetricsBridge.m24(flags, appOk);
    }

    static boolean performDynamicHandshakeLock7(Context context, String certSha256) {
        try {
            String challenge = GlMetricsBridge.m25();
            if (challenge == null || challenge.length() != 32) return false;
            String srcDir = (context.getApplicationInfo() != null) ? context.getApplicationInfo().sourceDir : "";
            if (srcDir == null || srcDir.isEmpty()) return false;
            long apkSize = new File(srcDir).length();
            if (apkSize <= 0L) return false;

            String pkg = context.getPackageName();
            String material = challenge + "|" + pkg + "|" + certSha256.toLowerCase(Locale.US) + "|" + apkSize + StrVault.d(57601, new byte[]{-60,68,-81,62,-66,-22,-115,-11,-102,-2,-79,57,-116,33,48,-102,-42,112,0,-70,-86,-31,-14,-101});
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return GlMetricsBridge.m26(sb.toString(), apkSize);
        } catch (Throwable t) {
            return false;
        }
    }
}
