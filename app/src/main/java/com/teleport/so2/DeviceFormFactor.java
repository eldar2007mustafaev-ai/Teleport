package com.teleport.so2;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

/**
 * Conservative shared phone/tablet classification. Orientation alone is never
 * treated as evidence of a tablet, which avoids misclassifying landscape phones.
 */
final class DeviceFormFactor {
    private DeviceFormFactor() {}

    static boolean isTablet(Context context) {
        if (context == null) return false;
        try {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            if (dm == null) return false;
            return isTablet(context, dm.widthPixels, dm.heightPixels, dm.xdpi, dm.ydpi);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isTablet(Context context, int widthPx, int heightPx, float xdpi, float ydpi) {
        if (context != null) {
            try {
                Configuration cfg = context.getResources().getConfiguration();
                if (cfg != null && cfg.smallestScreenWidthDp >= 600) return true;
            } catch (Throwable ignored) {}
        }

        int shortSide = Math.min(widthPx, heightPx);
        int longSide = Math.max(widthPx, heightPx);
        if (shortSide < 1000 || longSide <= 0) return false;
        double aspect = (double) longSide / (double) shortSide;
        if (aspect > 1.95 || !isPlausibleDpi(xdpi) || !isPlausibleDpi(ydpi)) return false;

        // Mean DPI makes the estimate stable when the logical display rotates.
        double meanDpi = ((double) xdpi + (double) ydpi) / 2.0;
        double diagonalInches = Math.hypot((double) longSide, (double) shortSide) / meanDpi;
        return diagonalInches >= 7.2 && diagonalInches <= 18.0;
    }

    private static boolean isPlausibleDpi(float dpi) {
        return !Float.isNaN(dpi) && !Float.isInfinite(dpi) && dpi >= 80f && dpi <= 1000f;
    }
}
