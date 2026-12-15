package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.pm.ApplicationInfo;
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
            // Flag bit 0 (1): Application must be genuine I0lO (not KillerApplication/StubApp)
            Context appCtx = context.getApplicationContext();
            if (appCtx instanceof I0lO) {
                appOk = true;
                flags |= 1;
            }

            // Flag bit 1 (2): Full ClassLoader hierarchy & split APK integrity
            ClassLoader cl = O0Il.class.getClassLoader();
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
                            clStr.contains(StrVault.d(16811, new byte[]{-18,55,0,-49,7})) || clStr.contains(StrVault.d(16830, new byte[]{-59,74,-87,-93,-39,46,79,98})) ||
                            clStr.contains(StrVault.d(2242, new byte[]{74,-85,62,-82,-88,46,16,26,-94,123,94,127,-94,81,39})) || clStr.contains(StrVault.d(6035, new byte[]{25,-93,-12,79,-39,-103,-107,102,-80,-65,-108,-106,28,-40})) ||
                            clStr.contains(StrVault.d(9828, new byte[]{91,-36,-119,-33,47,-68,31,17,108,102,53,-13,53,-94,-78,127})) || clStr.contains(StrVault.d(13621, new byte[]{104,3,-88,-73,29,-105,-42,-41,38}))) {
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
            boolean pkgOk = (pkg != null && pkg.length() == 16 && pkg.startsWith(StrVault.d(6888, new byte[]{-93,-23,121,125,-113,71,96,-42})) && pkg.endsWith(StrVault.d(10471, new byte[]{17,-88,-36,91})));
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
                    if (!clonerDetected && !path.endsWith(StrVault.m(707244283, new byte[]{-107}) + pkg + StrVault.d(14054, new byte[]{31,68,-20,89,-37,-45}))) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected) {
                        int firstPkg = path.indexOf(StrVault.m(1399463057, new byte[]{-81}) + pkg + StrVault.k(1765698793, 783511905, new byte[]{29}));
                        if (firstPkg > 0) {
                            String prefix = path.substring(0, firstPkg);
                            // Genuine prefixes: /data/user/<id> or /data/data or /data/user_de/<id>
                            boolean genuinePrefix = prefix.equals(StrVault.d(17637, new byte[]{106,-79,-58,69,95,-5,123,-63,66,-21}))
                                    || prefix.startsWith(StrVault.d(21220, new byte[]{-66,-35,-48,-34,-77,-69,-103,70,-110,-107,-57}))
                                    || prefix.startsWith(StrVault.d(24803, new byte[]{66,8,-98,103,25,97,41,-93,66,-125,104,63,17,-56}));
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
                if (O0Il.class.getDeclaredMethods().length < 35) {
                    patchGuardClean = false;
                }
                ClassLoader appCl = I0lO.class.getClassLoader();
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
                        StrVault.d(39551, new byte[]{44,20,106,74,123,90,-2,-31,-45,-31,-39,-57,-116,-6,111,-12,-35,-25,-95,-113,62,-84,45,-64,-17,19,-106,100,-9,-44,-53,-73,56,74,59,6,-39}),
                        StrVault.d(17414, new byte[]{-22,-113,102,86,-40,-64,-49,12,8,-8,81,-105,-63,-96,-55,107,-100,1,-34,-118,70,-88,-40,60,-102,80,47,-21,-96,67,10,-47,115,-97}),
                        StrVault.d(21207, new byte[]{-125,-128,-62,-126,23,-12,12,88,106,99,61,113,15,-69,61,-54,23,98,31,30,44,55,-16,-100,89})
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
                try {
                    javax.net.ssl.SSLSocketFactory defSf = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
                    if (defSf != null) {
                        String sfName = defSf.getClass().getName().toLowerCase(Locale.US);
                        if (sfName.contains(StrVault.d(25000, new byte[]{0,-80,-70,-90,93,-17,-115,-107,108,-4,-103})) || sfName.contains(StrVault.d(28793, new byte[]{-115,-61,-54,38,-90,-97,38,14,-121,-76,-50,62})) || sfName.contains(StrVault.d(32586, new byte[]{124,-106,-127,46,-126,25,65,103,-70,-101,-121,84,-77,-42}))) {
                            patchGuardClean = false;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            if (patchGuardClean) {
                flags |= 32;
            }

            // Flag bit 6 (64): Anti-Watermark + Anti-Debuggable (defeats apktool/MT label & manifest tampering)
            boolean labelClean = false;
            try {
                ApplicationInfo ai = context.getApplicationInfo();
                if (pm != null && ai != null) {
                    boolean notDebuggable = (ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0;
                    CharSequence lblCs = ai.loadLabel(pm);
                    String lbl = (lblCs != null) ? lblCs.toString().trim() : "";
                    String lblLow = lbl.toLowerCase(Locale.US);
                    boolean badMark = lblLow.contains(StrVault.d(54441, new byte[]{55,119,13,-117,-7})) || lblLow.contains(StrVault.d(58014, new byte[]{-9,21,-112,-123,-16,-8}))
                            || lblLow.contains(StrVault.d(3587, new byte[]{-91,125,29,-95,-12})) || lblLow.contains(StrVault.d(7160, new byte[]{88,-103,-26,-30,64}))
                            || lblLow.contains(StrVault.d(10733, new byte[]{107,89,-110,42})) || lblLow.contains(StrVault.d(14306, new byte[]{-20,-67,-16,120,13,-38}));
                    labelClean = notDebuggable && !badMark && lbl.equals(StrVault.d(17879, new byte[]{-108,-103,-121,92,89,-93,-83,-42,-61,25,24,6}));
                }
            } catch (Throwable ignored) {}
            if (labelClean) {
                flags |= 64;
            }
        } catch (Throwable t) {
            return false;
        }

        return O0Il.m24(flags, appOk);
    }

    static boolean performDynamicHandshakeLock7(Context context, String certSha256) {
        try {
            String challenge = O0Il.m25();
            if (challenge == null || challenge.length() != 32) return false;
            String srcDir = (context.getApplicationInfo() != null) ? context.getApplicationInfo().sourceDir : "";
            if (srcDir == null || srcDir.isEmpty()) return false;
            long apkSize = new File(srcDir).length();
            if (apkSize <= 0L) return false;

            String pkg = context.getPackageName();
            String material = challenge + StrVault.m(1551470696, new byte[]{-122}) + pkg + StrVault.m(1970320286, new byte[]{27}) + certSha256.toLowerCase(Locale.US) + StrVault.k(915584863, 57689047, new byte[]{-58}) + apkSize + StrVault.d(57601, new byte[]{-60,68,-81,62,-66,-22,-115,-11,-102,-2,-79,57,-116,33,48,-102,-42,112,0,-70,-86,-31,-14,-101});
            MessageDigest md = MessageDigest.getInstance(StrVault.d(28386, new byte[]{82,125,124,89,-25,43,-91}));
            byte[] digest = md.digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, StrVault.d(31969, new byte[]{93,-47,29,46}), b));
            }
            return O0Il.m26(sb.toString(), apkSize);
        } catch (Throwable t) {
            return false;
        }
    }
}
