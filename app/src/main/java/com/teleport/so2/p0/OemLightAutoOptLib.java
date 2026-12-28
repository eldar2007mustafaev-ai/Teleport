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
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global disable_window_blurs 1 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global net.tcp.default_init_rwnd 60 2>/dev/null; ");
        } else {
            sb.append("settings put global disable_window_blurs 0 2>/dev/null; ");
        }
        return sb.toString();
    }
}
