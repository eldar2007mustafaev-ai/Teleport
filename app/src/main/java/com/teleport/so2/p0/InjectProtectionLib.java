package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.provider.Settings;
import org.json.JSONObject;

/**
 * Layer 30 Inject Protection & Runtime Isolation Engine (v134):
 * 1) Hardware-Identical uinput Clone (exact EVIOCGNAME + EVIOCGPHYS + INPUT_PROP + InputId)
 * 2) Organic Touch Envelope (kinematic bounds + anti-rail micro-entropy + contact breathing)
 * 3) Zero Settings.System Leaks (removes all legacy teleport_* keys on start & stop)
 * 4) Encrypted Hidden Runtime Paths (0600 dotfiles, 45s launch token, UID 0/2000 gate, PR_SET_DUMPABLE=0)
 * 5) OEM Worker Process Naming (miui.disp.cal on Xiaomi/HyperOS, vendor.hwc.cal on other Android)
 * 6) FLAG_SECURE Overlay Privacy & Neutral WindowManager Titles
 */
final class InjectProtectionLib {

    private InjectProtectionLib() {}

    static String buildHygieneScrubCmd() {
        return "setprop debug.so2.sens_profile '' 2>/dev/null; setprop debug.velocitytracker.strategy '' 2>/dev/null; setprop debug.velocitytracker.alt.strategy '' 2>/dev/null; setprop debug.input.filter.type '' 2>/dev/null; setprop debug.inputconsumer.resample '' 2>/dev/null; setprop debug.input.resampling.enabled '' 2>/dev/null; setprop debug.input.coalesce_motion_events '' 2>/dev/null; setprop debug.input.enable_motion_prediction '' 2>/dev/null; setprop debug.input.motion_predictor.enabled '' 2>/dev/null; setprop debug.input.smoothing '' 2>/dev/null; setprop debug.velocitytracker.enable_prediction '' 2>/dev/null; setprop debug.input.no_resampling '' 2>/dev/null; setprop debug.input.no_resampling_consumer '' 2>/dev/null; setprop debug.input.unbuffered_dispatch '' 2>/dev/null; setprop debug.input.disable_smoothing '' 2>/dev/null; setprop debug.sensors.hal.batching '' 2>/dev/null; setprop debug.angle.feature_overrides_enabled '' 2>/dev/null; setprop debug.angle.feature_overrides_disabled '' 2>/dev/null; cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; cmd device_config delete input_native_boot resampling_enabled 2>/dev/null; cmd device_config delete input_native_boot motion_predictor_enabled 2>/dev/null; settings delete global angle_egl_features 2>/dev/null; settings delete global angle_debug_package 2>/dev/null; settings delete global angle_gl_driver_selection_pkgs 2>/dev/null; settings delete global angle_gl_driver_selection_values 2>/dev/null; settings put global enable_gpu_debug_layers 0 2>/dev/null; settings delete global enable_gpu_debug_layers 2>/dev/null; settings delete global gpu_debug_app 2>/dev/null; settings delete global gpu_debug_layer_app 2>/dev/null; settings delete global gpu_debug_layers 2>/dev/null; settings delete global gpu_debug_layers_gles 2>/dev/null; settings delete global block_untrusted_touches 2>/dev/null; settings delete secure block_untrusted_touches 2>/dev/null; settings delete system block_untrusted_touches 2>/dev/null; settings delete global maximum_obscuring_opacity_for_touch 2>/dev/null; settings delete secure touch_slop 2>/dev/null; settings delete global touch_slop 2>/dev/null; settings delete system touch_slop 2>/dev/null; settings delete secure touch_blocking_period 2>/dev/null; settings delete secure tap_duration_threshold 2>/dev/null; settings delete secure long_press_timeout 2>/dev/null; settings delete secure multi_press_timeout 2>/dev/null; rm -f /data/local/tmp/.tp_uwatch* 2>/dev/null; " + (StrVault.d(54911, new byte[]{-11,18,-12,105,-16,-108,60,21,-120,98,53,19,46,-68,52,-36,-85,37,43,90,99,-52,-94,116,58,-77,11,110,42,120,-57,-11,63,-94,-116,7,-128,-82,116,13,9,-4,-22,-85,27,86,26}) +
               StrVault.d(42043, new byte[]{74,-95,123,8,-97,96,-126,-99,-29,48,91,70,-98,2,44,-71,-58,3,3,-104,-67,70,27,-8,-10,93,-59,-41,-10,52,11,22,-94,13,-109,9,-115,-29,16,-3,69,90,-27,-79,66,110,115,-38,100,-57,-32,-88,61,14,-115}) +
               StrVault.d(45626, new byte[]{-31,104,49,-94,3,-119,93,116,-15,-116,24,92,0,-124,-14,-50,34,-1,-87,-82,-4,-79,-26,116,115,-13,32,2,-109,109,31,10,-23,-54,93,76,82,50,-119,32,-39,-25,-50,36,40,-71,98,73}) +
               StrVault.d(49209, new byte[]{-45,-100,-29,-65,-60,-81,-100,-9,18,59,116,-34,-57,-18,80,-120,39,-85,38,105,-74,0,9,40,4,-6,70,-60,-80,43,108,89,52,-6,-109,55,106,9,112,105,-122,81,-48,-85,-92,8,4,-62}) +
               StrVault.d(52792, new byte[]{92,101,-27,71,26,81,36,-37,127,-122,-1,88,103,-20,-1,-10,-48,55,50,-27,-13,-101,-93,-25,-123,5,107,-23,-122,70,-58,-109,-112,-32,-57,-83,-95,120,104,-50,-127,-12,69,-108,78,45,-119,50,-93,15,74}) +
               StrVault.d(56375, new byte[]{19,104,-98,-99,-86,85,-122,35,111,-17,-24,-3,25,-111,-31,118,-22,-117,-72,-62,-21,-59,-79,56,-118,-114,31,76,32,22,101,56,17,-108,-43,-12,-89,34,7,-76,85,-104,68,72,19,75,-39,-42,-91,-57,-103,-47}) +
               StrVault.d(59958, new byte[]{-120,-20,-39,69,35,79,49,-97,66,42,-28,89,-35,-47,89,-11,-103,111,60,-16,118,58,103,-116,-65,61,-97,110,57,-101,-23,100,0,-102,79,44,124,-63,55,104,-111,-20,59,-62,97,100,59,-28,29,119,-18,-63,91,-33,-26,62,31,98,-107}) +
               StrVault.d(5541, new byte[]{125,10,-99,-28,-117,45,-57,-64,6,64,113,99,51,-89,97,-121,-24,-122,61,-90,-44,64,21,-24,18,22,20,-29,-109,-57,85,-71,120,-98,116,-25,-6,53,-48,-10,-102,72,52,30,-81,25,115,108,44,95,-35,-86,-98,54,-14,-45,-96}) +
               StrVault.d(9124, new byte[]{122,-97,95,122,-33,-84,28,126,-13,-44,66,103,-61,86,73,35,23,-20,-49,7,-82,59,-121,-49,79,113,-54,27,94,-38,12,0,-97,-46,99,-94,115,9,-92,51,-22,69,110,122,-24,30,-54,-82,78,8,61,19,-112,126,-58,19,-30,43}) +
               StrVault.d(12707, new byte[]{105,-118,-108,70,-51,-41,110,-40,-5,32,56,-50,-75,-26,103,49,39,-2,-21,104,21,-83,85,104,124,-25,-124,-6,-49,106,-102,-120,98,61,118,-77,22,-10,-104,-128,-82,-1,105,-98,84,-128,-65,-75,20,17,87,73,-103,42,-112,-58}) +
               StrVault.d(16290, new byte[]{34,-30,-113,88,109,109,54,-79,-42,65,103,4,-103,-80,-121,-59,-12,112,-111,46,84,-86,-120,-60,-43,73,-111,-73,10,-1,91,65,70,94,-18,85,-59,65,-38,-107,-59,12,-40,56,8,124,-120,-117,-96,55,12,117,-90,92,87,0,40,94,118,-6}) +
               StrVault.d(19873, new byte[]{127,-63,125,81,86,102,-53,33,41,-85,-46,35,110,-49,-6,-80,-47,70,115,-87,-98,-21,116,-56,-34,-112,-107,79,89,-123,-109,15,-101,115,-41,-74,-35,53,46,98,-57,27,-93,-24,22,-108,-61,-39,-24,83,-46,-54,36,-125,74,33,-37,-102,-113}) +
               StrVault.d(23456, new byte[]{77,-96,-1,89,104,62,72,8,-121,-74,-66,-33,44,-85,-124,-2,-42,60,10,-123,-108,16,9,-108,-85,-104,24,-78,-43,-60,34,-106,101,-121,89,-114,-78,-89,26,-23,65,86,27,-95,68,41,-87,-19,60,-58,-36,-21,84,-103,61,-79,108,-88}) +
               StrVault.d(27039, new byte[]{-65,78,-44,19,24,-39,26,105,82,74,9,-10,32,109,-92,46,91,78,85,34,99,-4,91,-37,-96,96,-114,102,89,68,36,18,-75,22,-64,15,-95,37,69,-123,125,66,-14,-70,18,-70,-30,-116,107,-51,68,10,67,-64,119,111,-5,-34}) +
               StrVault.d(30622, new byte[]{-39,-21,-64,-37,5,32,-3,0,119,-70,-2,124,102,-91,114,-48,56,120,-44,-128,-82,35,65,65,-23,-77,-93,-53,32,120,-6,-37,-50,89,64,-94,-88,-67,17,-23,37,-12,106,53,8,71,-74,-56,-29,-128,-86,115,124,99,125}) +
               StrVault.d(34205, new byte[]{60,24,-128,-50,69,-92,108,67,-83,-111,-18,-66,80,58,87,-123,85,-58,-108,-1,-24,-110,102,31,-6,-71,-5,-72,26,99,17,-19,107,-124,117,41,18,-47,-96,125,-102,112,77,-79,93,15,-66,48,48,101,-29,-82,79}) +
               StrVault.d(37788, new byte[]{-5,41,-84,-12,-99,-40,-101,111,-52,-41,-47,-112,-55,-88,119,-31,10,124,72,3,73,-71,-66,-36,119,14,110,-123,103,102,96,4,12,-121,95,20,-105,-50,-39,21,-86,-88,-44,19,67,-84,-115,-1,90,-57,13,-98,-109,69,117,-37,-107}) +
               StrVault.d(41371, new byte[]{8,-7,-124,92,3,-82,3,-49,-15,-111,94,-82,-42,120,49,51,-116,19,-14,36,-31,11,-14,27,-108,-103,-80,71,6,-90,-50,-76,-100,48,-47,-76,-58,72,97,-63,-96,-43,-17,-42,-44,-51,-89,40,114,33,-82,-105,34,-43,-35,113,90,6,12}) +
               StrVault.d(44954, new byte[]{19,-32,24,-122,-54,14,-84,22,16,-4,-70,-68,42,98,37,92,-64,-53,-68,81,-47,114,106,-25,88,71,-43,85,-104,-97,-53,31,-124,80,59,44,92,-66,102,-7,-49,-120,98,76,-10,21,36,-110,26,120,-116,-33}) +
               StrVault.d(48537, new byte[]{-51,47,88,8,72,-102,-32,16,44,-4,55,94,-10,-22,-103,-83,86,87,19,57,16,47,74,-100,-88,123,47,24,-124,-49,-30,-41,8,40,-8,11,-51,-125,-76,11,68,-88,-75,-58,-17,66,-71,-91}));
    }

    static boolean isAdbEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String getProtectionStatusJson(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            boolean adbOn = isAdbEnabled(ctx);
            boolean isXi = OemRefreshUnlockLib.isXiaomiFamily();
            String workerName = isXi ? StrVault.d(52120, new byte[]{-24,102,-95,-78,-79,-127,69,-119,-3,-57,34,-111,50}) : StrVault.d(55703, new byte[]{-8,80,74,74,12,124,-102,-45,-25,-44,57,-79,125,-112});
            int score = adbOn ? 92 : 100;
            o.put(StrVault.d(59286, new byte[]{-36,91,-16,112,-128,111}), true);
            o.put(StrVault.d(4869, new byte[]{-12,11,-51,-10,7}), score);
            o.put(StrVault.d(8452, new byte[]{-37,-4,-85,15,116,-92}), 6);
            o.put(StrVault.d(12035, new byte[]{-4,-48,-20,9,49,-54,35,0,-4,96}), workerName);
            o.put(StrVault.d(15618, new byte[]{-74,-74,64,43,-32,-9,116,-114,70,-25}), adbOn);
            o.put(StrVault.d(19201, new byte[]{117,-24,-45,-69,70,13,2}), adbOn
                    ? StrVault.d(22784, new byte[]{17,63,-51,120,-19,87,87,-26,-86,-44,67,-97,18,-71,16,-58,-10,101,-14,-95,74}) + workerName + StrVault.d(26367, new byte[]{109,-52,-30,-106,90,-51,32,-60,-70,18,-77,-103,9,-55,-30,55,104,120,120,-111,101,24,-116,62,-91,-127,57,41,49,120,-53,109,-116,19,-85,13,44,-34,19,-17,-95,-78,10,-113,-4,53,-119,-84,-111,73,-64,-35,112,-94,-116,-41,73,-97,-36,-91,-97,104,2,22,114,-106,58,-15,-43,-128,-24,55,-67,16,105,-81})
                    : StrVault.d(29950, new byte[]{-46,-59,38,31,-127,98,106,-102,-50,-57,-75,-17,62,22,-48,72,-114,-115,127,-65,36}) + workerName + StrVault.d(33533, new byte[]{35,-31,34,-57,-41,21,13,69,-127,-23,30,-70,-65,-18,-110,-93,-106,-87,38,57,19,42,-125,106,-43,-44,-36,9,-96,-17,6,81,53,-79,-55,59,65,-57,75,68,38,102,41,84,50,23,-69,108,37,17,70,117,-93,-7,-77,108,86,-76,-95,-22,75,-23,-51,40,86,-98,33,-32,90,127,75}));
        } catch (Throwable ignored) {}
        return o.toString();
    }
}
