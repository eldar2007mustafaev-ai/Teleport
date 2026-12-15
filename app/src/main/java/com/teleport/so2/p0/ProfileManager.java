package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ProfileManager {

    private static final String PREF_NAME = StrVault.d(14723, new byte[]{-64,57,-32,15,83,-37,-39,70,-72,-12,61,120,-128,-121,-24,102,119,43,-11,-37,-60,102,119,73,56,121});

    @SuppressLint("HardwareIds")
    public static String getHardwareAndroidId(Context context) {
        try {
            String aid = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            return (aid != null && !aid.isEmpty()) ? aid : StrVault.d(18306, new byte[]{-107,-102,-34,89,18,115,6,-39,-4,-10,85,30,94,3,118,32});
        } catch (Exception e) {
            return StrVault.d(21889, new byte[]{-77,-35,122,41,-92,-120,111,9,119,105,20,-36,100,112,-82,29});
        }
    }

    public static void saveNativeScreenDefaults(Context context, int longSide, int shortSide, int dpi) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (!prefs.contains(StrVault.d(25472, new byte[]{107,79,-2,2,64,-118,-101,99,117,81,-91}))) {
            prefs.edit()
                    .putInt(StrVault.d(29055, new byte[]{-106,83,-25,64,-111,82,125,-70,57,-101,8}), longSide)
                    .putInt(StrVault.d(32638, new byte[]{109,14,37,88,-16,-120,102,4,59,-113,-38,9}), shortSide)
                    .putInt(StrVault.d(36221, new byte[]{-35,85,-105,-76,-32,74,-125,-11,4,21}), dpi)
                    .apply();
        }
    }

    public static int getNativeLong(Context c, int fallback) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(39804, new byte[]{58,-89,-116,-100,108,67,-96,52,63,107,86}), fallback);
    }

    public static int getNativeShort(Context c, int fallback) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(43387, new byte[]{57,26,23,-122,102,-64,66,-69,-19,12,-8,-32}), fallback);
    }

    public static String getSavedKey(Context context) {
        return NativeGuard.isSessionActive() ? SecurityShield.getVerifiedKey(context) : "";
    }

    public static boolean isActivated(Context context) {
        return NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive();
    }

    public static void saveActivatedProfile(Context context, String nickname, String key) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String now = new SimpleDateFormat(StrVault.d(21452, new byte[]{18,-42,60,-50,7,-40,-6,50,-12,9,0,-67,7,31,38,-84}), Locale.getDefault()).format(new Date());
        String trimmed = key != null ? key.trim().toUpperCase(Locale.US) : "";
        String masked = trimmed.length() >= 4 ? (StrVault.d(46970, new byte[]{30,-94,-105,38,-79,85,11,100,-126,-33,8,124,-7}) + trimmed.substring(trimmed.length() - 4)) : StrVault.k(1400955454, 368378699, new byte[]{7});
        prefs.edit()
                .remove(StrVault.d(25025, new byte[]{-43,117,-31,34,111,-123,-29,64,-67,-93,79,105,-64}))
                .putString(StrVault.d(28598, new byte[]{88,126,-19,-84,-29,106,82,71}), nickname != null ? nickname.trim() : "")
                .putString(StrVault.d(32171, new byte[]{-117,-100,100,-64,-73,99,-112,-107}), masked)
                .putString(StrVault.d(35744, new byte[]{16,-2,10,47,73,19,-6,57,35,-36,32,118,-31,-80,56,90}), getHardwareAndroidId(context))
                .putString(StrVault.d(39317, new byte[]{-123,0,-28,-32,28,100,-34,-20,31,65,-127,3,16,81}), now)
                .putBoolean(StrVault.d(42890, new byte[]{86,79,-33,-66,-74,-113,-47,-78,45,-59,112,113,-65,-49,93}), true)
                .apply();
    }

    public static boolean isOnboardingDone(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(StrVault.d(50553, new byte[]{18,-93,-115,-23,98,38,116,-22,-22,97,110,-60,107,-33,-65}), false) && isActivated(context);
    }

    public static void savePreset(Context context, String presetId) {
        int chunk = 30;
        int threshold = 14;
        int zone = 75;
        int hz = 240;

        if (StrVault.m(690544371, new byte[]{87,3,123,20,-58}).equals(presetId)) {
            chunk = 18;
            threshold = 10;
            hz = 180;
        } else if (StrVault.d(22444, new byte[]{62,-7,-10,-84,56,-82,12,78}).equals(presetId)) {
            chunk = 30;
            threshold = 14;
            hz = 240;
        } else if (StrVault.m(1395453687, new byte[]{96,-41,-56,94,-71}).equals(presetId)) {
            chunk = 44;
            threshold = 10;
            hz = 240;
        } else if (StrVault.x(32410, new byte[]{-4,-101,-20}, new byte[]{-52,109,-53}).equals(presetId)) {
            chunk = 12;
            threshold = 16;
            hz = 144;
        }

        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(StrVault.d(54136, new byte[]{60,62,-63,41,-85,-79,-12,121,-105,-17,49,-125,-44}), presetId)
                .putInt(StrVault.d(57719, new byte[]{118,-22,116,123,-9,-33,-120,-43,-17}), chunk)
                .putInt(StrVault.d(61302, new byte[]{50,-101,-10,113,16,-90,-120,15,-85,-73,6,22,-114}), threshold)
                .putInt(StrVault.d(6885, new byte[]{60,65,70,48,-122,105,107,71}), zone)
                .putInt(StrVault.d(10468, new byte[]{-92,81,-100,127,96,-3,22,-29,-34,-11,-40}), hz)
                .apply();
    }

    public static void saveTeleportSettings(Context context, int chunkSize, int threshold, int aimZonePct, int pollHz) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putInt(StrVault.d(14051, new byte[]{56,-44,66,-78,93,-36,-33,-44,90}), Math.max(10, Math.min(50, chunkSize)))
                .putInt(StrVault.d(17634, new byte[]{104,121,-108,-83,-29,116,107,-34,83,69,1,61,91}), threshold)
                .putInt(StrVault.d(21217, new byte[]{-83,-99,-122,-125,67,-41,74,0}), aimZonePct)
                .putInt(StrVault.d(24800, new byte[]{-22,-96,-4,-91,51,10,63,28,-7,7,-95}), pollHz)
                .putBoolean(StrVault.x(1730, new byte[]{-121,75,-1,72,-10,49,-25,112,6,92,-99,122,-40,-84}, new byte[]{63,-59,25,-101,-65,-80,24,113,17,8,78,91,-120,37,-107}), true)
                .apply();
    }

    // Device scan may supply defaults only on a fresh install. Never overwrite
    // values already present: they may be user-tuned or migrated from an older build.
    public static void saveAutoTeleportSettingsIfUnset(Context context, int chunkSize, int threshold, int aimZonePct, int pollHz) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String kChunk = StrVault.d(14051, new byte[]{56,-44,66,-78,93,-36,-33,-44,90});
        String kThreshold = StrVault.d(17634, new byte[]{104,121,-108,-83,-29,116,107,-34,83,69,1,61,91});
        String kZone = StrVault.d(21217, new byte[]{-83,-99,-122,-125,67,-41,74,0});
        String kHz = StrVault.d(24800, new byte[]{-22,-96,-4,-91,51,10,63,28,-7,7,-95});
        if (prefs.getBoolean(StrVault.m(1507397510, new byte[]{123,46,-48,-82,114,7,52,-40,-20,3,-117,-60,67,62,62,124,83,-20,70,39,-68,62,61,-5,-6,58,21,65,-19}), false)
                || prefs.contains(kChunk) || prefs.contains(kThreshold)
                || prefs.contains(kZone) || prefs.contains(kHz)) {
            return;
        }
        prefs.edit()
                .putInt(kChunk, Math.max(10, Math.min(50, chunkSize)))
                .putInt(kThreshold, threshold)
                .putInt(kZone, aimZonePct)
                .putInt(kHz, pollHz)
                .apply();
    }

    public static int getChunk(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(28383, new byte[]{81,29,-113,33,5,-46,-128,34,-69}), 30);
    }

    public static int getThreshold(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(31966, new byte[]{34,-40,4,7,-82,30,56,-59,-94,-37,77,-75,109}), 14);
    }

    public static int getZone(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(35549, new byte[]{-70,62,86,6,28,-62,69,-18}), 75);
    }

    public static int getPollHz(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(39132, new byte[]{-43,103,28,-114,-18,-36,-125,2,-72,12,78}), 240);
    }

    public static void addTeleportCountToTotal(Context context, int delta) {
        if (delta <= 0) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        int cur = prefs.getInt(StrVault.d(42715, new byte[]{-54,28,77,71,52,-36,66,123,-70,-116,-37,89,-100,-84,21,22,82,0,5,32}), 0);
        prefs.edit().putInt(StrVault.d(46298, new byte[]{9,-6,121,-121,-42,-95,37,-70,111,-107,-28,-11,-51,-78,-3,-3,-55,-76,-92,20}), cur + delta).apply();
    }

    public static String getProfileJson(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        JSONObject obj = new JSONObject();
        try {
            obj.put(StrVault.d(49881, new byte[]{-3,32,-33,69,-83,98,18,87}), prefs.getString(StrVault.d(53464, new byte[]{-11,-7,-109,119,-109,-37,-3,-42}), StrVault.d(57047, new byte[]{-13,-119,112,-97,-15,-75,-52,99,54,108})));
            obj.put(StrVault.d(60630, new byte[]{72,52,-79}), prefs.getString(StrVault.d(46463, new byte[]{-29,51,-30,30,-122,74,-51,-87}), StrVault.k(171357413, 679010893, new byte[]{110})));
            obj.put(StrVault.d(6213, new byte[]{-92,5,38,-47,95,-112,-88,-109,51,72}), getHardwareAndroidId(context));
            obj.put(StrVault.d(9796, new byte[]{-88,17,58,-22,-78,-111,32,-40,-115,113,-74,-75,85}), prefs.getString(StrVault.d(13379, new byte[]{12,89,102,96,-57,-50,34,-32,-99,-75,-119,-37,10}), StrVault.d(16962, new byte[]{-111,-82,114,12,47,90,116,-40})));
            obj.put(StrVault.d(20545, new byte[]{19,110,53,-61,22,82,-70,93,-102}), getChunk(context));
            obj.put(StrVault.d(24128, new byte[]{-20,-17,-55,-115,103,-114,-126,47,-29,74,65,32,-109}), getThreshold(context));
            obj.put(StrVault.d(27711, new byte[]{81,-67,-96,116,-111,35,-10,99,67,82,-51}), getPollHz(context));
            obj.put(StrVault.d(31294, new byte[]{64,45,89,-51,7,67,13,-84,73,-18,72,23,97,27,-19}), prefs.getInt(StrVault.d(34877, new byte[]{74,-128,50,106,-13,71,-85,2,-18,-19,126,-98,24,-85,71,47,-121,64,-38,105}), 0));
            obj.put(StrVault.d(38460, new byte[]{66,-12,-86,64,-13,-100,-40,-117,79}), ApiManager.TEST_MODE);
        } catch (Exception ignored) {}
        return obj.toString();
    }
}
