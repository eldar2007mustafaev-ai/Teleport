package com.teleport.so2;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.WindowMetrics;
import org.json.JSONObject;

public class DeviceScanner {

    public static String scanAndCalculateOptimal(Context context) {
        JSONObject res = new JSONObject();
        try {
            String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.toUpperCase() : StrVault.d(28922, new byte[]{-14,-57,37,-1,-41,107,-106});
            String model = Build.MODEL != null ? Build.MODEL : StrVault.d(32519, new byte[]{-83,-17,-16,-124,20,-105});

            int shortSide = 1080;
            int longSide = 2400;
            int dpi = 440;
            int refreshRate = 60;

            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
                WindowMetrics metrics = wm.getMaximumWindowMetrics();
                Rect b = metrics.getBounds();
                shortSide = Math.min(b.width(), b.height());
                longSide = Math.max(b.width(), b.height());
                dpi = context.getResources().getDisplayMetrics().densityDpi;
                try {
                    Display d = context.getDisplay();
                    if (d != null) refreshRate = Math.round(d.getRefreshRate());
                } catch (Throwable ignored) {}
            } else if (wm != null && wm.getDefaultDisplay() != null) {
                Display d = wm.getDefaultDisplay();
                d.getRealMetrics(dm);
                shortSide = Math.min(dm.widthPixels, dm.heightPixels);
                longSide = Math.max(dm.widthPixels, dm.heightPixels);
                dpi = dm.densityDpi;
                refreshRate = Math.round(d.getRefreshRate());
            } else {
                dm = context.getResources().getDisplayMetrics();
                shortSide = Math.min(dm.widthPixels, dm.heightPixels);
                longSide = Math.max(dm.widthPixels, dm.heightPixels);
                dpi = dm.densityDpi;
            }

            if (refreshRate < 60) refreshRate = TeleportEngine.getDeviceMaxRefreshRate();
            double ratio = (double) longSide / (double) Math.max(1, shortSide);

            String ratioName;
            if (ratio < 1.45) ratioName = StrVault.d(36116, new byte[]{86,71,-26});
            else if (ratio < 1.56) ratioName = StrVault.d(39713, new byte[]{90,-36,-34});
            else if (ratio < 1.68) ratioName = StrVault.d(43310, new byte[]{96,-34,-123,115,47});
            else if (ratio < 1.85) ratioName = StrVault.d(46907, new byte[]{87,41,120,68});
            else if (ratio < 2.05) ratioName = StrVault.d(50504, new byte[]{46,96,16,-106});
            else if (ratio < 2.18) ratioName = StrVault.d(54101, new byte[]{-99,94,-20,50,75,8});
            else ratioName = StrVault.d(57698, new byte[]{64,91,19,-117});

            android.content.res.Configuration cfg = context.getResources().getConfiguration();
            int swDp = (cfg != null) ? cfg.smallestScreenWidthDp : 360;
            DisplayMetrics realDm = context.getResources().getDisplayMetrics();
            double xdpi = realDm.xdpi >= 72f ? realDm.xdpi : Math.max(160, dpi);
            double ydpi = realDm.ydpi >= 72f ? realDm.ydpi : Math.max(160, dpi);
            double meanDpi = (xdpi + ydpi) / 2.0;
            double diagIn = Math.hypot((double) longSide, (double) shortSide) / Math.max(1.0, meanDpi);
            if (diagIn < 4.0 || diagIn > 18.0) {
                diagIn = (swDp >= 580) ? (swDp >= 780 ? 11.5 : 8.8) : 6.5;
            }
            boolean isTablet = DeviceFormFactor.isTablet(context, shortSide, longSide, (float) xdpi, (float) ydpi);
            String formFactor;
            if (isTablet) {
                if (diagIn >= 11.8) formFactor = StrVault.d(61295, new byte[]{-55,81,-60,35,-107,-96,54,-80,120});
                else if (diagIn >= 9.3) formFactor = StrVault.d(6892, new byte[]{59,18,-60,47,-101,-52,-30,124,81,5,-123,-18});
                else formFactor = StrVault.d(10489, new byte[]{-80,-79,33,16,73,119,32,60,-41,-75,-30});
            } else {
                formFactor = (diagIn < 6.3) ? StrVault.d(14086, new byte[]{40,93,-37,-51,38,119,-33,67,32,-116,27,-18,8}) : StrVault.d(17683, new byte[]{39,114,-34,-75,-81,120,-83,15,-83});
            }

            int optimalChunk = isTablet
                    ? (refreshRate >= 120 ? 38 : 30)
                    : (refreshRate >= 120 ? 32 : (refreshRate >= 90 ? 26 : 22));
            int optimalThreshold = isTablet ? 13 : (refreshRate >= 120 ? 10 : 12);
            int optimalZonePct = isTablet ? 70 : 75;
            int optimalPollHz = Math.max(120, Math.min(240, refreshRate >= 90 ? 240 : 180));

            ProfileManager.saveAutoTeleportSettingsIfUnset(context, optimalChunk, optimalThreshold, optimalZonePct, optimalPollHz);

            res.put(StrVault.d(21280, new byte[]{-69,-62,83,-119,119,62}), StrVault.d(24877, new byte[]{28,-10}));
            res.put(StrVault.d(28474, new byte[]{107,81,74,-6,-32,123,-62,54,-93,-106,-43}), manufacturer + " " + model);
            res.put(StrVault.d(32071, new byte[]{-24,34,32,0,0,3,-86,-76,-87,120}), longSide + "x" + shortSide);
            res.put(StrVault.d(35668, new byte[]{-83,105,106}), dpi);
            res.put(StrVault.d(39265, new byte[]{-20,75,-61,100,-88,29,-88,57,-55,-100,-16,-42}), refreshRate);
            res.put(StrVault.d(42862, new byte[]{29,39,34,-3,61,22,-4,-49,-57,-118,10,-75}), ratioName);
            res.put(StrVault.d(46459, new byte[]{-102,-72,-56,-93,-83,-21,29,21,101}), isTablet);
            res.put(StrVault.d(50056, new byte[]{92,39,27,-113,-104,120,-13,-29,-48,40,-10}), formFactor);
            res.put(StrVault.d(53653, new byte[]{28,-82,-27,-78,-55,59,103,-87,-60,-85,-41,93,108,105,-112}), Math.round(diagIn * 10.0) / 10.0);
            res.put(StrVault.d(57250, new byte[]{-18,-93,47,-95,113,106,37,53,125,125,-73,106,91}), optimalChunk);
            res.put(StrVault.d(60847, new byte[]{41,4,-107,-73,-28,109,-109,-37,65,-123,21,-54,-73,-79,66,10,45}), optimalThreshold);
            DeviceHardwareCatalogLib.PhoneSpec dbp = DeviceHardwareCatalogLib.detect(refreshRate);
            res.put(StrVault.d(6444, new byte[]{101,117,-4}), dbp.socName);
            res.put(StrVault.d(10041, new byte[]{42,20,11}), dbp.gpuName);
            res.put(StrVault.d(13638, new byte[]{59,-112,45,11,55,-72,-94,-110,-35}), dbp.panelType);
            res.put(StrVault.d(17235, new byte[]{0,-43,51,-106,31,107,-80}), dbp.touchHz);
            res.put(StrVault.d(20832, new byte[]{-69,-43,68,-39,27,121,120,30,-75,-45,-19,88,-120,-128,65}), dbp.thermalCeilingC);
            res.put(StrVault.d(24429, new byte[]{-88,-77,17,102,-125,41,-43,29,95,-82,104}), DeviceHardwareCatalogLib.isEncryptedDbVerified());
            res.put(StrVault.d(28026, new byte[]{-31,-123,47,-89,27,58,-28,-55,-47,6,-104,-120}), DeviceHardwareCatalogLib.getCatalogSize());
        } catch (Exception e) {
            try {
                res.put(StrVault.d(31623, new byte[]{77,39,81,81,-15,24}), StrVault.d(35220, new byte[]{-83,-70,80,-8,14}));
                res.put(StrVault.d(38817, new byte[]{107,-116,-3,-120,-45}), e.getMessage());
            } catch (Exception ignored) {}
        }
        return res.toString();
    }
}
