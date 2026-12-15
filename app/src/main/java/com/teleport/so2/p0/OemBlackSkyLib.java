package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Pitch-Black Skybox & Vulkan Layer Profile Router (Android 10-16, Zero Root via Shizuku, v203):
 * Selects a single conflict-free Vulkan layer entry combining:
 * - Smooth Plasticine (NVIDIA Profile Inspector 0x70000078: LINEAR + MIPMAP_LINEAR, LOD +6/+10/+15/+20)
 * - Blocky Potato (NEAREST pixel cubes, LOD +5/+9/+12/+16)
 * - Pitch-Black Skybox (0,0,0) standalone or combined with either texture style.
 */
final class OemBlackSkyLib {

    private static final String PREF_NAME = StrVault.d(42730, new byte[]{92,64,-1,-83,-5,-91,61,-35,110,15,33,-24,42,5});
    private static final String KEY_BLACK_SKY = StrVault.d(46353, new byte[]{-77,-125,124,120,125,-7,12,-77,108,91,111,0,90,69,-80,96,107});

    private OemBlackSkyLib() {}

    static boolean isBlackSkyActive(Context ctx) {
        // v293: Black Sky feature removed from UI; always report inactive so no orphaned _BSKY layer remains.
        return false;
    }

    static void persistState(Context ctx, boolean enabled) {
        if (ctx == null) return;
        try {
            SharedPreferences p = ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            p.edit().putBoolean(KEY_BLACK_SKY, enabled).apply();
        } catch (Throwable ignored) {}
    }

    static String resolveVulkanLayerName(boolean blurryOn, int lodLevel, boolean blackSkyOn) {
        return resolveVulkanLayerName(blurryOn, lodLevel, blackSkyOn, true);
    }

    static String resolveVulkanLayerName(boolean blurryOn, int lodLevel, boolean blackSkyOn, boolean plasticineMode) {
        if (!blurryOn && blackSkyOn) {
            return StrVault.d(49976, new byte[]{-30,-20,123,108,-111,-121,15,-89,103,73,-15,-54,85,59,-128,-116,87,-102,119,93,-110});
        }
        int lvl = Math.max(1, Math.min(4, lodLevel));
        if (plasticineMode) {
            if (blackSkyOn) {
                switch (lvl) {
                    case 1:  return StrVault.d(53599, new byte[]{0,106,-2,119,35,88,63,-116,-68,124,-7,97,-17,-57,-93,-3,77,-65,-4,5,-51,107,99,65,-103,69,37});
                    case 2:  return StrVault.d(57222, new byte[]{-128,39,117,-112,-69,81,-88,66,-41,-20,-117,-94,74,-30,-12,-19,41,-83,-119,5,-64,59});
                    case 3:  return StrVault.d(64468, new byte[]{-14,-21,-106,-94,22,-84,19,86,124,76,-109,-89,-90,24,-68,60,87,112,-4,-43,-124,-27,-89,39,-112,-57,60,-73,41});
                    case 4:
                    default: return StrVault.d(60845, new byte[]{-2,-34,13,-102,-100,6,68,12,-93,108,-18,-120,19,49,95,25,-57,52,5,19,-119,99,2,66,37,-55});
                }
            } else {
                switch (lvl) {
                    case 1:  return StrVault.d(2555, new byte[]{-58,-16,97,-78,-64,43,57,38,-44,0,-111,-53,-74,78,109,-96,17,73,124,-127,-19,-73});
                    case 2:  return StrVault.d(6178, new byte[]{94,77,106,81,-30,-126,-114,-40,-5,-108,-49,75,39,31,74,-15,9});
                    case 3:  return StrVault.d(13424, new byte[]{119,-3,87,-125,-119,-83,82,40,39,17,-113,-84,-2,-11,-106,21,-81,21,88,93,-104,-75,76,-38});
                    case 4:
                    default: return StrVault.d(9801, new byte[]{39,7,50,-92,-84,16,123,118,102,-40,44,63,-100,64,127,109,-12,-118,-109,84,-117});
                }
            }
        } else {
            if (blackSkyOn) {
                switch (lvl) {
                    case 1:  return StrVault.d(17047, new byte[]{-1,-31,-118,-75,35,-74,-52,-68,52,12,8,-78,-69,-54,-92,8,69,48,-93,41,-6,-23,62,-6,89});
                    case 2:  return StrVault.d(20670, new byte[]{103,-17,-49,-18,-123,71,-88,-70,-98,80,-97,64,7,10,85,-50,-88,127,7,119});
                    case 3:  return StrVault.d(27916, new byte[]{63,40,42,92,37,-25,3,14,44,100,20,-15,-99,-7,-77,25,-1,88,-56,-83,-94,-109,-77,-13,-46,-54});
                    case 4:
                    default: return StrVault.d(24293, new byte[]{-95,84,66,-65,9,79,76,-68,-5,-36,28,-35,-4,-116,20,73,69,-17,74,-86,-115,-6,30,-46});
                }
            } else {
                switch (lvl) {
                    case 1:  return StrVault.d(31539, new byte[]{-83,90,58,71,96,-7,-82,-58,44,0,-96,89,103,116,-2,75,89,-110,-122,-19});
                    case 2:  return StrVault.d(35162, new byte[]{66,58,114,96,-74,-3,-7,36,127,-72,117,61,-102,25,81});
                    case 3:  return StrVault.d(42408, new byte[]{-96,14,-102,66,-56,-16,57,-92,-85,-83,52,-70,-74,-80,-127,-39,-29,-29,-3,49,18});
                    case 4:
                    default: return StrVault.d(38785, new byte[]{54,82,-1,-59,-24,-98,16,114,-46,60,-93,21,57,25,72,57,83,117,-28});
                }
            }
        }
    }
}
