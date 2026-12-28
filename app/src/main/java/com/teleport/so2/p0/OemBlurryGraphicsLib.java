package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/**
 * Unified Graphics Mod Engine (v203, Android 10-16, Zero Root via Shizuku):
 * - Style 1: Smooth Plasticine (NVIDIA Profile Inspector 0x70000078):
 *     Vulkan VK_FILTER_LINEAR + MIPMAP_LINEAR (LOD +6/+10/+15/+20) + ANGLE forceTextureLodOffset2..4 WITHOUT nearest flags!
 * - Style 2: Blocky Potato (Кубики):
 *     Vulkan VK_FILTER_NEAREST + MIPMAP_NEAREST (LOD +5/+9/+12/+16) + ANGLE forceTextureLodOffset1..4 + nearest flags!
 * - Optional Pitch-Black Skybox (0,0,0) & Android 12-16 Game Mode Downscale (100%..55%).
 */
public final class OemBlurryGraphicsLib {

    private static final String PREF_NAME = StrVault.d(53277, new byte[]{21,99,-105,-113,-88,108,119,1,-58,127,-72,10,-3,60});
    private static final String KEY_ENABLED = StrVault.d(56900, new byte[]{-5,110,-49,-87,110,-59,-72,63,25,-56,18,-35,-53,-19,59,-2,-92,-71});
    private static final String KEY_LOD_LEVEL = StrVault.d(60523, new byte[]{-31,102,120,-121,78,-110,-43,-36,-127,76,-51,12,44,-71,59,-12,126,126,47,-28});
    private static final String KEY_RENDER_SCALE = StrVault.d(64146, new byte[]{-13,60,-61,-79,-22,-81,-14,32,74,-116,5,74,-41,-10,35,-95,25,-36,7,127,69,-3,-110});
    private static final String KEY_UNIV_FALLBACK = StrVault.d(37780, new byte[]{-72,70,-71,87,-128,30,-42,52,-112,71,-99,69,-45,-109,-18,96,-104,-113,57,-14,-78,-122,-103,1});
    private static final String KEY_WM_ACTIVE = StrVault.d(41417, new byte[]{-83,116,-41,-106,-98,113,-13,-17,5,-1,21,-126,-30,39,-31,61,71,105,26,63});
    private static final String KEY_PLASTICINE_MODE = StrVault.d(2233, new byte[]{-73,38,72,53,41,-12,121,-37,81,-109,56,45,-32,-58,71,52,104,17,90,90,121,98,-99,-45,99,-93});
    private static final String KEY_TARGET_PKG = StrVault.x(59554, new byte[]{-90,-109,-29,-109,-80,-79,-7,-88,-57,-115,-94,-60,-36}, new byte[]{109,-101,-73,98,-113,80,-121,102,106,47,-36,-77,-40});
    private static final String KEY_TARGET_LABEL = StrVault.x(6964, new byte[]{20,0,125,-48,28,123,28,22,-32,16,101,-93,-20,5}, new byte[]{-1,-115,57,44,42,74,63,-128,-127,-21,-51,-24,-126,11});
    static final String DEFAULT_TARGET_PKG = StrVault.m(1477152861, new byte[]{104,31,86,-81,69,-26,95,38,44,-76,58,48,-65,46,-75,-118,-74,63,29,-88,122,114});
    static final String DEFAULT_TARGET_LABEL = StrVault.m(942678672, new byte[]{-78,-88,-55,-5,0,-31,-57,111,-1,85});

    static final String[][] BLURRY_KEYS = new String[][]{
            {StrVault.d(5856, new byte[]{32,120,62,78,88,111}), StrVault.d(9479, new byte[]{2,18,3,39,-64,59,4,-91,-77,16,-5,112,102,-103,-74,127,-25,8,8,-51,-93,40,-19,38,19,-109,6,-8,24,-83})},
            {StrVault.d(13102, new byte[]{-36,-54,70,-62,-76,77}), StrVault.d(16725, new byte[]{23,19,-101,-83,90,32,-48,-126,-49,16,44,-89,83,-97,70,79,-59,33,-91,101,-43,-34,-19,-120,-5,-39,89,47,43,34,-45,-103})},
            {StrVault.d(20348, new byte[]{-13,-118,67,3,-121,122}), StrVault.d(23971, new byte[]{-105,-83,57,24,-72,72,-46,-16,-57,-87,82,-94,-7,-32,-21,-14,111,99,89,-83,-47,-122,-6})},
            {StrVault.d(27594, new byte[]{-111,47,117,39,-115,-77}), StrVault.d(31217, new byte[]{-113,-25,-128,115,74,85,-45,89,-24,16,119,103,80})},
            {StrVault.d(34840, new byte[]{-89,123,-86,-63,31,-24}), StrVault.d(38463, new byte[]{-21,117,36,-66,-117,111,98,-32,-23,39,-59,-51,93,100,-18,-39,37,-68,-5})},
            {StrVault.d(42086, new byte[]{20,-103,66,12,124,82}), StrVault.d(45709, new byte[]{62,70,33,-23,87,-121,-108,44,95,-93,28,13,76,38,-72,103})},
            {StrVault.d(49332, new byte[]{6,85,122,62,-97,-37}), StrVault.d(52955, new byte[]{29,-11,-21,-114,-27,108,-12,72,32,-91,30,-127,-6,-73,91,-40,81,-89,-17,56})},
            {StrVault.d(56578, new byte[]{28,14,-119,50,-64,-75}), StrVault.d(60201, new byte[]{-64,-100,28,-91,-17,-79,-47,17,-1,51,7,47,-79,109,108})}
    };

    private OemBlurryGraphicsLib() {}

    static String sanitizePkgName(String raw) {
        if (raw == null) return DEFAULT_TARGET_PKG;
        StringBuilder clean = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_') {
                clean.append(c);
            }
        }
        String res = clean.toString();
        if (res.length() < 3 || !res.contains(".")) return DEFAULT_TARGET_PKG;
        return res;
    }

    static String getSavedTargetPackage(Context ctx) {
        if (ctx == null) return DEFAULT_TARGET_PKG;
        try {
            String raw = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_TARGET_PKG, DEFAULT_TARGET_PKG);
            return sanitizePkgName(raw);
        } catch (Throwable ignored) {
            return DEFAULT_TARGET_PKG;
        }
    }

    static String getSavedTargetLabel(Context ctx) {
        if (ctx == null) return DEFAULT_TARGET_LABEL;
        try {
            String lbl = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_TARGET_LABEL, DEFAULT_TARGET_LABEL);
            return (lbl != null && !lbl.trim().isEmpty()) ? lbl.trim() : DEFAULT_TARGET_LABEL;
        } catch (Throwable ignored) {
            return DEFAULT_TARGET_LABEL;
        }
    }

    static void setSavedTargetPackage(Context ctx, String pkg, String label) {
        if (ctx == null) return;
        try {
            String safePkg = sanitizePkgName(pkg);
            String safeLabel = (label != null && !label.trim().isEmpty()) ? label.trim() : safePkg;
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_TARGET_PKG, safePkg)
                    .putString(KEY_TARGET_LABEL, safeLabel)
                    .apply();
        } catch (Throwable ignored) {}
    }

    static boolean isBlurryGraphicsActive(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_ENABLED, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isPlasticineMode(Context ctx) {
        if (ctx == null) return true;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_PLASTICINE_MODE, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static boolean isUniversalDownscaleFallbackEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_UNIV_FALLBACK, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void setUniversalDownscaleFallbackEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_UNIV_FALLBACK, enabled).apply();
        } catch (Throwable ignored) {}
    }

    static boolean isWmDownscaleActive(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_WM_ACTIVE, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void setWmDownscaleActive(Context ctx, boolean active) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_WM_ACTIVE, active).apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isAnyVulkanGfxModActive(Context ctx) {
        return isBlurryGraphicsActive(ctx) || OemBlackSkyLib.isBlackSkyActive(ctx);
    }

    static int getSavedLodLevel(Context ctx) {
        if (ctx == null) return 4;
        try {
            int v = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getInt(KEY_LOD_LEVEL, 4);
            return Math.max(1, Math.min(4, v));
        } catch (Throwable ignored) {
            return 4;
        }
    }

    static int getSavedRenderScale(Context ctx) {
        if (ctx == null) return 100;
        try {
            int v = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getInt(KEY_RENDER_SCALE, 100);
            return Math.max(40, Math.min(100, v));
        } catch (Throwable ignored) {
            return 100;
        }
    }

    static void persistState(Context ctx, boolean enabled, int lodLevel, int renderScalePct, boolean plasticineMode) {
        if (ctx == null) return;
        try {
            SharedPreferences p = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            p.edit()
                    .putBoolean(KEY_ENABLED, enabled)
                    .putInt(KEY_LOD_LEVEL, Math.max(1, Math.min(4, lodLevel)))
                    .putInt(KEY_RENDER_SCALE, Math.max(40, Math.min(100, renderScalePct)))
                    .putBoolean(KEY_PLASTICINE_MODE, plasticineMode)
                    .apply();
        } catch (Throwable ignored) {}
    }

    static void persistState(Context ctx, boolean enabled, int lodLevel, int renderScalePct) {
        persistState(ctx, enabled, lodLevel, renderScalePct, isPlasticineMode(ctx));
    }

    static String angleFeaturesForLevel(int level, boolean plasticineMode) {
        int safe = Math.max(1, Math.min(4, level));
        if (plasticineMode) {
            // v264 Smooth Plasticine: smooth LOD offset + disableAnisotropicFiltering (verified in libGLESv2_angle.so)
            switch (safe) {
                case 1:  return StrVault.d(4473, new byte[]{123,34,-7,-119,-62,104,109,-93,-88,-69,-37,37,124,30,46,48,-25,-49,-2,-18,-75,19,76,31,-86,-66,-70,85,77,-19,-111,106,-127,-108,-109,116,51,-126,-123,7,-26,55,111,-43,-39,-62,-90,12,24,-22});
                case 2:
                case 3:
                case 4:
                default: return StrVault.d(13976, new byte[]{-90,79,3,61,103,10,36,-7,36,-85,24,-58,101,45,0,-20,-22,-55,-50,-14,-43,73,-13,32,-20,-127,55,-127,112,67,-27,-26,-121,-109,-33,114,2,52,56,125,88,106,-127,13,-24,-121,16,-122,-114,87});
            }
        } else {
            // v264 Blocky Potato: NEAREST + NEAREST mip + LOD offset + disableAnisotropicFiltering
            switch (safe) {
                case 1:  return StrVault.d(52541, new byte[]{14,2,-82,6,22,88,112,-87,-54,63,-108,120,8,-57,23,65,21,61,-40,-104,-92,-49,18,-30,99,40,-39,-58,-30,-10,-94,-111,-124,-26,-101,48,41,-65,-42,-65,-107,-85,19,-126,-38,-74,4,4,44,2,5,-48,31,-28,120,82,100,-100,-68,119,-37,-64,-43,105,-1,100,24,-98,63,-97,127,94,66,-27,83,-78,87,10,45,55,-50,96,4,87,10,-126,-81,-123,-18,41,-59,4,82,12,98,5,-56});
                case 2:  return StrVault.d(54072, new byte[]{98,104,58,-117,53,94,63,-103,-92,-4,55,44,103,-8,-23,-56,110,-41,39,-41,59,-6,-80,46,-74,126,-66,7,12,-74,116,-101,-89,73,43,-84,-17,-33,-25,48,-1,79,78,73,-37,36,-88,113,-54,96,107,-70,110,30,110,63,104,-44,34,122,-71,100,76,-125,-58,-48,83,16,43,110,23,109,94,-77,-65,-23,92,-53,47,45,19,-73,14,29,-44,-37,90,-76,-4,92,-83,109,-80,-23,-27,23,-102});
                case 3:
                case 4:
                default: return StrVault.d(56013, new byte[]{93,119,29,-71,-33,116,-20,45,55,-17,-46,-107,96,17,66,-13,16,-57,93,110,-94,13,58,-86,-30,-68,-36,119,-2,-48,-76,-25,109,51,122,111,75,-10,10,-53,123,-13,-94,25,-70,87,81,-74,111,-76,-43,-97,-8,11,-40,-62,61,-112,123,-117,8,-57,95,123,80,-118,-111,-84,69,115,-85,-78,68,-59,28,101,-22,-8,-121,112,-125,-103,-77,116,124,-38,-57,61,7,77,-2,19,-18,-14,-44,43,-95});
            }
        }
    }

    static String buildCombinedApplyCmd(Context ctx, boolean blurryOn, int lodLevel, int renderScalePct, boolean blackSkyOn, boolean plasticineMode) {
        if (!blurryOn && !blackSkyOn) {
            return buildDisableCmd(ctx);
        }
        final int safeLevel = Math.max(1, Math.min(4, lodLevel));
        final int safeScale = blurryOn ? Math.max(40, Math.min(100, renderScalePct)) : 100;
        final String layerName = OemBlackSkyLib.resolveVulkanLayerName(blurryOn, safeLevel, blackSkyOn, plasticineMode);
        final String angleFeats = blurryOn ? angleFeaturesForLevel(safeLevel, plasticineMode) : "";
        final String hostPkg = (ctx != null && ctx.getPackageName() != null && !ctx.getPackageName().isEmpty())
                ? ctx.getPackageName()
                : StrVault.d(23970, new byte[]{-128,-42,4,12,50,-32,19,33,48,-108,54,-26,60,-75,91,-43});
        final String gamePkg = getSavedTargetPackage(ctx);

        StringBuilder sb = new StringBuilder(2200);
        OemGraphicsDriverLib.appendPackageDiscovery(sb, hostPkg, gamePkg);

        // 1. ANGLE OpenGL-over-Vulkan routing (smooth LOD offset for Plasticine, nearest blocks for Potato)
        OemGraphicsDriverLib.appendAngleRouting(sb, true, angleFeats);

        // 2. Native Teleport PRO Vulkan Layer (single profile: Plasticine 0x70000078, Blocky Potato, Black Sky, or Combined)
        sb.append(StrVault.d(34518, new byte[]{-70,-58,-74,-112,27,55,106,-6,-111,-116,-49,0,-24,62,-89,117,-66,65,48,-46,70,-50,99,91,-92,-10,116,-49,-14,104,-52,124,-35,-61,-79,121,78,-71,23,11,-19,32,-40,34,-12,-8,101,37,74,1,61,36,91,-28,15,123,-10,-76,78}));
        sb.append(StrVault.d(46031, new byte[]{7,118,-68,-6,-124,-92,-21,-102,52,-76,15,-97,4,-103,-14,-53,57,111,-114,-91,61,-20,15,-48,102,-105,-97,-30,-98,104,60,39,26,-114,0,-70,-26,94,120,-120,-127,-16,-18,39,-9,122,-93,-47,109,17,101,59,-117,85,9,-31,-48,12,-35,-38,115}));
        sb.append(StrVault.d(38141, new byte[]{-98,-14,93,93,44,-16,-127,2,-17,59,98,33,33,-79,-28,-119,-22,-104,-92,-94,114,63,-128,-121,49,-78,-24,106,26,114,-112,-22,-97,18,-59,-6,-20,-115,9,90,20})).append(hostPkg).append(StrVault.d(41764, new byte[]{28,-30,24,116,84,-2,-52,-1,55,-69,-16,111,4,0,55}));
        sb.append(StrVault.d(45387, new byte[]{88,-113,-37,-22,18,119,12,69,-69,116,88,-15,-70,-112,45,-40,117,-99,-11,-87,-22,-38,-95,26,103,-12,-87,43,-16,24,-114,62,62,82,21,119,-2,31})).append(layerName).append(StrVault.d(49010, new byte[]{-59,64,100,91,-20,12,-117,93,62,2,-73,-42,-19,-67,37}));

        // 3. Per-GPU & multi-OEM tuning
        OemGraphicsDriverLib.appendGpuVendorTuning(sb, ctx);

        // 4. Android 12-16 Game Mode Downscale
        OemGraphicsDriverLib.appendGameModeDownscale(sb, safeScale);

        // 5. Clean restart game processes so Vulkan layer + ANGLE attach immediately
        OemGraphicsDriverLib.appendForceStopGames(sb);
        sb.append(StrVault.d(52633, new byte[]{15,37,36,-45,-75,86,-53,-22,-30,122,75,-19,49,-94}));
        sb.append(" settings delete global enable_gpu_debug_layers 2>/dev/null; settings delete global gpu_debug_app 2>/dev/null; settings delete global gpu_debug_layer_app 2>/dev/null; settings delete global gpu_debug_layers 2>/dev/null; "); return sb.toString();
    }

    static String buildCombinedApplyCmd(Context ctx, boolean blurryOn, int lodLevel, int renderScalePct, boolean blackSkyOn) {
        return buildCombinedApplyCmd(ctx, blurryOn, lodLevel, renderScalePct, blackSkyOn, isPlasticineMode(ctx));
    }

    static String buildApplyCmd(Context ctx, int lodLevel, int renderScalePct) {
        return buildCombinedApplyCmd(ctx, true, lodLevel, renderScalePct, OemBlackSkyLib.isBlackSkyActive(ctx), isPlasticineMode(ctx));
    }

    static String buildDisableCmd(Context ctx) {
        return buildDisableCmd(ctx, getSavedTargetPackage(ctx));
    }

    static String buildDisableCmd(Context ctx, String explicitPkg) {
        final String hostPkg = (ctx != null && ctx.getPackageName() != null && !ctx.getPackageName().isEmpty())
                ? ctx.getPackageName()
                : StrVault.d(24101, new byte[]{120,-45,-66,-74,84,22,91,110,100,-66,-123,34,117,51,77,29});
        final String gamePkg = sanitizePkgName(explicitPkg);

        StringBuilder sb = new StringBuilder(1400);
        OemGraphicsDriverLib.appendPackageDiscovery(sb, hostPkg, gamePkg);
        // 1. Wipe ANGLE routing & all debug.angle.* overrides
        OemGraphicsDriverLib.appendAngleRouting(sb, false, "");
        // 2. Wipe all Vulkan debug layer settings (put 0/empty + delete)
        OemGraphicsDriverLib.appendVulkanLayerStockReset(sb);
        // 3. Revert GPU / OEM vendor tweaks (MSAA, GPU Tuner, HWUI renderer, blurs, thermal refresh)
        OemGraphicsDriverLib.appendGpuVendorStockReset(sb);
        // 4. Reset Android 12-16 Game Mode & game_overlay downscale back to 100% standard
        OemGraphicsDriverLib.appendGameModeDownscale(sb, 100);
        // 5. Force-stop game processes AT THE VERY END so next launch loads 100% clean stock graphics!
        OemGraphicsDriverLib.appendForceStopGames(sb);
        sb.append(StrVault.d(41958, new byte[]{20,110,84,-39,-113,29,74,-19,-12,107,15,-1,16,11,-65}));
        return sb.toString();
    }
}