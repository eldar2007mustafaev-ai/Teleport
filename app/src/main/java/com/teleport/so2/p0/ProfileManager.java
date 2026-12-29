package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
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





    public static int getChunk(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(28383, new byte[]{81,29,-113,33,5,-46,-128,34,-69}), 30);
    }

    public static int getThreshold(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt(StrVault.d(31966, new byte[]{34,-40,4,7,-82,30,56,-59,-94,-37,77,-75,109}), 14);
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

}
