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

    private static boolean isMaliciousHookName(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String s = raw.toLowerCase(Locale.US);
        return s.contains(StrVault.d(17790, new byte[]{63,92,113,125,-7,23})) || s.contains(StrVault.d(21373, new byte[]{7,-37,123,-2,116}))
                || s.contains(StrVault.d(24956, new byte[]{109,-55,105,-107,117,36,-88,12,-89,40,106,115,80,-128,-23})) || s.contains(StrVault.d(28539, new byte[]{67,65,39,-84,-125,-35,-34,-119,-94,91}))
                || s.contains(StrVault.d(32122, new byte[]{114,40,-84,-71,78,17})) || s.contains(StrVault.d(35705, new byte[]{-45,20,-23,-5,38,83,6})) || s.contains(StrVault.d(39288, new byte[]{-122,-125,123,-102,68,125,-52,63}))
                || s.contains(StrVault.d(42871, new byte[]{-72,-57,55,50,-66,50,-120,94})) || s.contains(StrVault.d(46454, new byte[]{-23,81,-98,100,-65}))
                || s.contains(StrVault.d(50037, new byte[]{42,108,-71,-117,-127,-71,-77,-115,-16,-2,68,94,-46,-75,-14})) || s.contains(StrVault.d(53620, new byte[]{122,-119,90,-53,-14,-98,-58,12,110,93,-55,-83,105,74}))
                || s.contains(StrVault.d(57203, new byte[]{86,86,-122,57,-84,19,34,-86,-79,-117,-95,-29,55,-59,111,-74})) || s.contains(StrVault.d(60786, new byte[]{95,127,-6,0,125,-76,-19,17,58}));
    }

    static boolean verifyJavaRuntimeLock6(Context context) {
        int flags = 0;
        boolean appOk = false;

        try {
            // Flag bit 0 (1): Genuine I0lO Application instance
            Context appCtx = (context != null) ? context.getApplicationContext() : null;
            if ((appCtx instanceof I0lO) || (context instanceof I0lO) || (I0lO.getInstance() != null)) {
                appOk = true;
                flags |= 1;
            }

            // Flag bit 1 (2): ClassLoader & split APK filename integrity (ignore random /data/app/~~... dirs)
            ClassLoader cl = O0Il.class.getClassLoader();
            if (cl != null) {
                boolean badCl = false;
                ClassLoader cur = cl;
                int hops = 0;
                while (cur != null && hops < 12) {
                    String clName = cur.getClass().getName().toLowerCase(Locale.US);
                    String clStr = cur.toString().toLowerCase(Locale.US);
                    if (clName.contains(StrVault.d(64369, new byte[]{100,-126,8,26,54,78,-37,-125})) || clStr.contains(StrVault.d(2416, new byte[]{-37,-119,-29,23,93,0,-52,14,99}))
                            || isMaliciousHookName(clName) || isMaliciousHookName(clStr)) {
                        badCl = true;
                        break;
                    }
                    cur = cur.getParent();
                    hops++;
                }
                if (!badCl && context != null && context.getApplicationInfo() != null
                        && context.getApplicationInfo().splitSourceDirs != null) {
                    for (String splitPath : context.getApplicationInfo().splitSourceDirs) {
                        if (splitPath != null) {
                            String fname = new File(splitPath).getName().toLowerCase(Locale.US);
                            if (fname.contains(StrVault.d(5999, new byte[]{34,81,100,96,13,-30})) || fname.contains(StrVault.d(9582, new byte[]{58,-43,83,-99})) || fname.contains(StrVault.d(13165, new byte[]{104,4,-120,27,12}))) {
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

            // Flag bit 2 (4): No cracker Proxy on PackageManager / ActivityThread.sPackageManager (allow OEM proxies)
            boolean pmsClean = true;
            PackageManager pm = (context != null) ? context.getPackageManager() : null;
            if (pm == null) {
                pmsClean = false;
            } else if (Proxy.isProxyClass(pm.getClass())) {
                try {
                    java.lang.reflect.InvocationHandler ih = Proxy.getInvocationHandler(pm);
                    if (ih != null && isMaliciousHookName(ih.getClass().getName())) {
                        pmsClean = false;
                    }
                } catch (Throwable ignored) {}
            } else if (isMaliciousHookName(pm.getClass().getName())) {
                pmsClean = false;
            }
            if (pmsClean) {
                try {
                    Class<?> atCls = Class.forName(StrVault.d(16748, new byte[]{-14,2,12,45,91,56,19,-14,79,109,-122,122,-21,30,71,87,-73,-32,-109,-92,-60,23,-16,41,-123,4}));
                    Field spmField = atCls.getDeclaredField(StrVault.d(20331, new byte[]{67,37,-99,-39,-38,23,34,97,45,98,59,80,-25,65,-127}));
                    spmField.setAccessible(true);
                    Object spm = spmField.get(null);
                    if (spm != null) {
                        if (Proxy.isProxyClass(spm.getClass())) {
                            java.lang.reflect.InvocationHandler ih = Proxy.getInvocationHandler(spm);
                            if (ih != null && isMaliciousHookName(ih.getClass().getName())) {
                                pmsClean = false;
                            }
                        } else if (isMaliciousHookName(spm.getClass().getName())) {
                            pmsClean = false;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            if (pmsClean) {
                flags |= 4;
            }

            // Flag bit 3 (8): Clean call stack (no hook framework frames)
            boolean stackClean = true;
            StackTraceElement[] trace = Thread.currentThread().getStackTrace();
            if (trace != null) {
                for (StackTraceElement el : trace) {
                    if (isMaliciousHookName(el.getClassName())) {
                        stackClean = false;
                        break;
                    }
                }
            }
            if (stackClean) {
                flags |= 8;
            }

            // Flag bit 4 (16): Package name + Anti-Cloner (allow /mnt/expand & /data_mirror)
            String pkg = (context != null) ? context.getPackageName() : null;
            boolean pkgOk = (pkg != null && pkg.length() == 16 && pkg.startsWith(StrVault.d(23914, new byte[]{-32,-82,-115,75,23,10,-74,93})) && pkg.endsWith(StrVault.d(27497, new byte[]{52,-3,-61,-93})));
            boolean clonerDetected = false;
            try {
                File fDir = (context != null) ? context.getFilesDir() : null;
                if (fDir != null) {
                    String path = fDir.getAbsolutePath().toLowerCase(Locale.US);
                    if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
                    if (path.contains(StrVault.d(31080, new byte[]{-2,-26,-2,-127,-114,-43,95})) || path.contains(StrVault.d(34663, new byte[]{-78,-92,-34,18,38,-45,-112,99})) || path.contains(StrVault.d(38246, new byte[]{0,73,89,43,37,-99,43,69,63}))
                            || path.contains(StrVault.d(41829, new byte[]{-48,-90,-80,-50,-85,-47,71,91,26,1})) || path.contains(StrVault.d(45412, new byte[]{-81,-53,-92,92,-78,-61,-24,-17}))
                            || path.contains(StrVault.d(48995, new byte[]{123,90,-117,63,-59,4})) || path.contains(StrVault.d(52578, new byte[]{-72,-106,-82,-15}))
                            || path.contains(StrVault.d(56161, new byte[]{94,40,-10,71,-24,122,-23,100})) || path.contains(StrVault.d(59744, new byte[]{67,10,-30,-22,63})) || path.contains(StrVault.d(63327, new byte[]{39,85,4,-67}))
                            || path.contains(StrVault.d(1374, new byte[]{98,-42,-118,44,20,22,102,-52,-55,113,-55})) || path.contains(StrVault.d(4957, new byte[]{58,118,-85,-99,-55,81,-57,-67})) || path.contains(StrVault.d(8540, new byte[]{-72,-86,108}))) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected && !path.endsWith("/" + pkg + StrVault.d(12123, new byte[]{-35,-90,-2,-81,20,-17}))) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected) {
                        int firstPkg = path.indexOf("/" + pkg + "/");
                        if (firstPkg > 0) {
                            String prefix = path.substring(0, firstPkg);
                            boolean genuinePrefix = prefix.equals(StrVault.d(15706, new byte[]{-53,89,44,4,-118,107,-88,-69,-112,-107}))
                                    || prefix.startsWith(StrVault.d(19289, new byte[]{78,-18,70,-94,69,52,-56,-74,118,-55,-94}))
                                    || prefix.startsWith(StrVault.d(22872, new byte[]{89,12,-48,-112,-123,106,32,119,59,87,97,114,42,-74}))
                                    || prefix.startsWith(StrVault.d(26455, new byte[]{-106,41,35,-80,-85,-51,-78,84,82,-83,-82,6,-73}))
                                    || prefix.startsWith(StrVault.d(30038, new byte[]{-11,-75,40,-30,-51,42,80,-120,32,-68,-95,-47}));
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

            // Flag bit 5 (32): PatchGuard (unified ClassLoader + zero hook frameworks)
            boolean patchGuardClean = true;
            try {
                if (O0Il.class.getDeclaredMethods().length < 10) {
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
                        StrVault.d(33621, new byte[]{44,-22,-100,-35,26,67,-81,-26,75,60,-96,-54,12,-103,106,-28,-60,-46,-36,109,-7,-92,-36,-75,47,-113,-82,5,-35,-105,62,-75,100,-88,-96}),
                        StrVault.d(37204, new byte[]{67,-44,13,97,72,94,-124,40,-50,114,5,-50,-101,-20,95,-109,54,27,-48,-95}),
                        StrVault.d(40787, new byte[]{-93,41,7,115,-16,64,79,-127,47,71,46,-43,-73,58,-27,60,97,-15,31,20,62,-3,-115,-8,54,95,-85}),
                        StrVault.d(44370, new byte[]{-48,72,0,-105,-36,-113,-72,29,-4,44,7,9,-71,-110,-113,62,99,87,-82,59,-25,107,-65,-29,111,43,61,-66,-56,16,88,39,-103,-36,123,14,53}),
                        StrVault.d(47953, new byte[]{-75,-104,-9,-102,126,-88,-112,-25,-101,-69,-105,-55,-36,22,-69,-69,64,-115,29,61,54,14,72,-24,68,-62,10,-23,53,37,-29,54,22,103}),
                        StrVault.d(51536, new byte[]{104,87,-28,100,-111,-117,27,126,72,-56,114,75,97,-117,97,49,-11,-18,-29,105,-100,118,-43,17,-84})
                    };
                    for (String hc : hookClasses) {
                        try {
                            Class.forName(hc, false, appCl);
                            patchGuardClean = false;
                            break;
                        } catch (ClassNotFoundException ignored) {
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
            if (patchGuardClean) {
                try {
                    javax.net.ssl.SSLSocketFactory defSf = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
                    if (defSf != null) {
                        String sfName = defSf.getClass().getName().toLowerCase(Locale.US);
                        if (sfName.contains(StrVault.d(55119, new byte[]{-44,-114,-11,-106,-24,83,-116,17,14,-67,-123})) || sfName.contains(StrVault.d(58702, new byte[]{47,81,110,-27,-101,-121,72,-31,77,88,65,-60})) || sfName.contains(StrVault.d(62285, new byte[]{-67,42,-1,-119,-125,101,57,29,-44,36,-9,42,110,47}))) {
                            patchGuardClean = false;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            if (patchGuardClean) {
                flags |= 32;
            }

            // Flag bit 6 (64): Anti-Watermark + Anti-Debuggable (tolerant to safe label variants)
            boolean labelClean = false;
            try {
                ApplicationInfo ai = (context != null) ? context.getApplicationInfo() : null;
                if (pm != null && ai != null) {
                    boolean notDebuggable = (ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0;
                    CharSequence lblCs = ai.loadLabel(pm);
                    String lbl = (lblCs != null) ? lblCs.toString().trim() : "";
                    String lblLow = lbl.toLowerCase(Locale.US);
                    boolean badMark = lblLow.contains(StrVault.d(332, new byte[]{125,-21,63,-26,-70})) || lblLow.contains(StrVault.d(3915, new byte[]{59,38,-88,-53,78,-128}))
                            || lblLow.contains(StrVault.d(7498, new byte[]{19,65,22,57,17})) || lblLow.contains(StrVault.d(11081, new byte[]{-16,-16,-102,60,92}))
                            || lblLow.contains(StrVault.d(14664, new byte[]{-49,-55,105,68})) || lblLow.contains(StrVault.d(18247, new byte[]{94,-44,-15,-120,41,-65}));
                    labelClean = notDebuggable && !badMark && (lblLow.isEmpty() || lblLow.contains(StrVault.d(21830, new byte[]{-25,28,-109,-85,-53,-5,97,78})));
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
