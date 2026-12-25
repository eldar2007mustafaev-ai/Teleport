package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Ultra-Lightweight Auto-Optimization Library (v128):
 * Automatically engages whenever ANY touch config is enabled.
 * Zero CPU cooking, zero heavy app-kills, <15ms shell overhead:
 * - Restores clean 144Hz SurfaceFlinger & InputDispatcher frame pacing (fixes 15 FPS judder!)
 * - Disables heavy window blurs & GPU debug layers
 * - Applies light background freezer & disables idle Wi-Fi/BLE scan wakeups
 * - Stabilizes TCP window for cleaner ping without overheating the SoC
 */
final class OemLightAutoOptLib {

    static final String[][] LIGHT_OPT_KEYS = new String[][]{
            {StrVault.d(53205, new byte[]{90,71,110,65,50,73}), StrVault.d(56802, new byte[]{-80,-53,81,66,50,79,-3,15,-98,5,-85,122,19,104,27,74,-10,68,-29,-37})},
            {StrVault.d(60399, new byte[]{73,-56,40,-122,-73,-48}), StrVault.d(5996, new byte[]{82,42,-41,38,-110,2,-65,-53,-9,40,-8,27,-123,-22,-37,-5,-42,103,-11})},
            {StrVault.d(9593, new byte[]{42,-3,116,16,-62,-124}), StrVault.d(13190, new byte[]{82,-1,-31,-9,122,87,-118,73,-78})},
            {StrVault.d(16787, new byte[]{-61,30,108,-11,-74,-108}), StrVault.d(20384, new byte[]{-103,80,60,25,96,-20,92,-86,123,46,24,-48,11,101,40,11,-25,-28,-85})},
            {StrVault.d(23981, new byte[]{83,81,109,80,12,-105}), StrVault.d(27578, new byte[]{-62,-123,24,-75,-63,42,-115,37,-29,-48,32,-90,-2,83,-38,-32,70,120,-44,58,110,15,-69,-23})},
            {StrVault.d(31175, new byte[]{-20,-17,101,-120,124,91}), StrVault.d(34772, new byte[]{-22,120,-116,37,52,-58,27,-114,-72,81,99,11,-121,45,-42,36,6,-111,87,69,-47,12,2})},
            {StrVault.d(38369, new byte[]{96,-42,-121,-1,91,55}), StrVault.d(41966, new byte[]{68,14,103,-14,100,41,33,-73,121,79,126,70,-33,-89,15,-105,-50,113,70,77,-101,104,-101,25,62})},
    };

    private OemLightAutoOptLib() {}

    static String buildLightAutoOptCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            // 1. Restore true 144Hz SurfaceFlinger & Input frame-pacing (undoing broken backpressure/resampling props!)
            sb.append(StrVault.d(9145, new byte[]{-35,-88,-36,8,-18,59,-115,-127,-100,95,72,43,-102,44,96,-25,56,45,75,14,52,110,15,72,107,-121,109,-46,53,84,115,-81,22,112,96,0,19,-99,-98,0,44,-72,119,-13,-125,89,-10,-107,66,69,89,-46,30}));
            sb.append(StrVault.d(12742, new byte[]{117,25,64,-90,59,43,-112,-82,59,-115,48,5,-83,95,83,-105,102,26,-41,-108,85,14,66,-17,48,24,-54,78,85,-36,93,-50,112,35,66,112,-118,17,61,-69,110,19,-84,-24,-65,-96,100,69,17}));
            sb.append(StrVault.d(16339, new byte[]{-126,-109,125,-7,-26,-21,28,51,-32,-17,-83,-58,-51,5,-60,17,61,-65,106,-9,94,-65,-35,-124,125,120,-100,120,23,-90,-112,13,19,-30,79,-40,121,54,109,23,-90,64,37,103,118,44,65,76,46,51,-100,71,-34,54,106}));
            sb.append(StrVault.d(19936, new byte[]{22,36,36,-82,83,-115,-87,50,-60,84,-72,87,-121,15,32,77,-8,-108,120,-10,-11,-116,-70,126,127,75,-61,-54,40,-55,36,-122,-30,43,102,23,-8,62,8,121,-1,68,63,-17,78,29,12,-82,-104,47,46,13,-8,4,46,71,-1,118,-32,-45,-6,73,-128,88,-75,-77,6,-84,-98,127,-118,-56,16,83,16,-66,-9,-3,-127,114,11,-103,88,-78,-37,-94,-59,-83,28,12}));

            // 2. Light, cool UI & GPU smoothness (no heavy CPU overclocking / no heat!)
            sb.append(StrVault.d(23533, new byte[]{-38,-33,-113,-9,-40,110,-72,-73,49,-8,62,-11,52,-98,-69,4,42,-2,17,88,-106,-49,-31,84,27,75,49,-54,122,81,106,-116,-128,52,-62,59,115,24,101,75,57,-3,22,-81,103}));
            sb.append(StrVault.d(27130, new byte[]{-45,121,-108,66,-28,-49,-18,-16,-68,15,-123,-36,-16,-91,-90,-2,-38,33,-67,-6,-1,111,-114,78,22,77,93,109,0,-64,-64,53,50,-61,-25,28,-86,46,-118,46,118,15,67,-45,-56,16,1,-124,49,124,9,-94,18,-6,112,84}));
            // Preserve gpu_debug_layer_app if user enabled Full-Res Plasticine Vulkan LOD layer!
            sb.append("");
            sb.append("");
            sb.append("");

            // 3. Gentle background economy & light ping stability (zero am kill-all stutters!)
            sb.append(StrVault.d(41518, new byte[]{1,122,-62,-93,125,-40,108,-109,92,85,18,-119,-123,100,-26,-24,-92,74,90,-125,-100,3,89,-56,-42,100,-55,49,123,62,-108,-85,-29,-64,-3,27,40,-1,83,-19,78,79,-79,-48,13,102,-53,-110,-127,32,46,-30,-122,51,56,2,43,122,118,77}));
            sb.append(StrVault.d(45115, new byte[]{94,101,-25,76,-77,-28,110,-79,-97,48,-97,-54,-5,77,45,-110,-1,39,-64,-8,86,-49,30,-17,-104,126,-83,97,-102,99,-105,2,104,36,49,4,-72,103,8,60,-122,-25,3,-17,-47,-122,8,-26,-32,-27,12,-14,-118,-53,-48,-110,-80,-42,54}));
            sb.append(StrVault.d(48712, new byte[]{-113,66,29,12,0,104,20,124,82,107,29,-104,-34,-25,-20,8,-46,-56,65,106,22,-7,-122,28,115,-103,-44,34,-23,109,-115,-127,43,-110,-104,-102,110,-112,8,-118,-30,119,-88,-116,-3,-108,-21,15,0,73,-100,50,0,-46,65,40,-50,-66,68,-84,92,70}));
        } else {
            sb.append(StrVault.d(52309, new byte[]{4,-127,39,-58,-91,-68,69,84,-35,-33,-40,63,-26,-62,87,6,-99,-66,-120,-115,127,-76,48,9,4,21,95,4,-85,71,-89,-121,96,-101,-35,60,-99,116,-81,127,-75,-120,32,116,39,-33,-21,-120,-28,82,63,-25,41,17,79,39}));
            // Preserve gpu_debug_layer_app so Blurry Graphics PRO (VK_LAYER_TP_LOD) stays intact!
        }
        sb.append("for k in window_animation_scale transition_animation_scale animator_duration_scale; do v=$(settings get global $k 2>/dev/null | tr -d '\\r\\n '); case \"$v\" in 0|0.0|0.00) settings put global $k 1.0 >/dev/null 2>&1;; esac; done;\n");
        return sb.toString();
    }
}
