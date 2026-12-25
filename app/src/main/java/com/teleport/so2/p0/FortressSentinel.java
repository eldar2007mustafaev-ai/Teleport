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
        return s.contains("bin.mt") || s.contains("binmt")
                || s.contains("signaturekiller") || s.contains("np.manager")
                || s.contains("xposed") || s.contains("lsposed") || s.contains("edxposed")
                || s.contains("sandhook") || s.contains("frida")
                || s.contains("top.canyie.pine") || s.contains("com.lody.whale")
                || s.contains("lab.galaxy.yahfa") || s.contains("substrate");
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
                    if (clName.contains("inmemory") || clStr.contains("appcloner")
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
                            if (fname.contains("killer") || fname.contains("hook") || fname.contains("patch")) {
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
                    Class<?> atCls = Class.forName("android.app.ActivityThread");
                    Field spmField = atCls.getDeclaredField("sPackageManager");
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
            boolean pkgOk = (pkg != null && pkg.length() == 16 && pkg.startsWith("com.tele") && pkg.endsWith(".so2"));
            boolean clonerDetected = false;
            try {
                File fDir = (context != null) ? context.getFilesDir() : null;
                if (fDir != null) {
                    String path = fDir.getAbsolutePath().toLowerCase(Locale.US);
                    if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
                    if (path.contains("virtual") || path.contains("parallel") || path.contains("dualspace")
                            || path.contains("multispace") || path.contains("multiapp")
                            || path.contains("vphone") || path.contains("vmos")
                            || path.contains("blackbox") || path.contains("twoyi") || path.contains("gbox")
                            || path.contains("excelliance") || path.contains("dkplugin") || path.contains("lbe")) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected && !path.endsWith("/" + pkg + "/files")) {
                        clonerDetected = true;
                    }
                    if (!clonerDetected) {
                        int firstPkg = path.indexOf("/" + pkg + "/");
                        if (firstPkg > 0) {
                            String prefix = path.substring(0, firstPkg);
                            boolean genuinePrefix = prefix.equals("/data/data")
                                    || prefix.startsWith("/data/user/")
                                    || prefix.startsWith("/data/user_de/")
                                    || prefix.startsWith("/data_mirror/")
                                    || prefix.startsWith("/mnt/expand/");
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
                        "de.robv.android.xposed.XposedBridge",
                        "top.canyie.pine.Pine",
                        "com.swift.sandhook.SandHook",
                        "cc.binmt.signature.PmsHookApplication",
                        "com.lody.whale.xposed.XposedBridge",
                        "lab.galaxy.yahfa.HookMain"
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
                        if (sfName.contains("justtrustme") || sfName.contains("sslunpinning") || sfName.contains("trustmealready")) {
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
                    boolean badMark = lblLow.contains("crack") || lblLow.contains("6rusok")
                            || lblLow.contains("modby") || lblLow.contains("patch")
                            || lblLow.contains("hack") || lblLow.contains("bypass");
                    labelClean = notDebuggable && !badMark && (lblLow.isEmpty() || lblLow.contains("teleport"));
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
