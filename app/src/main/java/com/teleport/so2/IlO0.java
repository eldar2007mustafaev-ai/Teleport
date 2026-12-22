package com.teleport.so2;

import com.teleport.so2.p4.*;
import com.teleport.so2.p0.*;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

public class IlO0 extends Service {
    private WindowManager windowManager;
    private TextView floatingBtn;
    private TextView trashView;
    private WindowManager.LayoutParams params;
    private WindowManager.LayoutParams trashParams;
    private volatile boolean isStretchedNow = false;
    private volatile boolean destroyed = false;
    private final java.util.concurrent.atomic.AtomicBoolean stretchOpInFlight = new java.util.concurrent.atomic.AtomicBoolean(false);
    private boolean isTrashShown = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                stopSelf();
                return START_NOT_STICKY;
            }
        } catch (Throwable ignored) { stopSelf(); return START_NOT_STICKY; }
        if (intent != null && intent.hasExtra(StrVault.d(37116, new byte[]{97,101,109,-78,9}))) {
            String r = intent.getStringExtra(StrVault.d(40699, new byte[]{5,-75,59,-112,-5}));
            if (r != null && !r.trim().isEmpty()) {
                getSharedPreferences(StrVault.d(44282, new byte[]{-96,-114,67,122,24,19,-46,-45,31,23,-9,51,88,-61,-119,81,101,-106}), Context.MODE_PRIVATE)
                        .edit().putString(StrVault.d(47865, new byte[]{-123,-46,-63,-104,-96,-51,103,5,-82,-43,124,78,-90}), r.trim()).apply();
            }
        }
        if (floatingBtn == null) {
            createFloatingButton();
            createTrashView();
        }
        updateStealthFlag();
        return START_STICKY;
    }

    private void createFloatingButton() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) {
            stopSelf();
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int size = (int) (48 * density);

        isStretchedNow = DisplayStretchGuard.isStretchMarkedActive(this);
        floatingBtn = new TextView(this);
        floatingBtn.setText(isStretchedNow ? StrVault.m(1685783840, new byte[]{-5,-38,47}) : StrVault.m(1757224928, new byte[]{-10}));
        floatingBtn.setTextSize(17);
        floatingBtn.setGravity(Gravity.CENTER);
        floatingBtn.setTextColor(Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor(StrVault.d(51448, new byte[]{-94,-94,27,114,119,-54,-3,-51,-38})));
        bg.setStroke((int) (2 * density), Color.parseColor(StrVault.d(55031, new byte[]{-23,26,-30,64,77,38,-64})));
        floatingBtn.setBackground(bg);

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        params = new WindowManager.LayoutParams(
                size,
                size,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        SharedPreferences fbsPrefs = getSharedPreferences(StrVault.d(58614, new byte[]{26,-1,8,23,23,-35,-98,-126,-32,94,48,51,101,100,58,38,-110,-127}), Context.MODE_PRIVATE);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("");
        params.x = fbsPrefs.getInt(StrVault.d(4197, new byte[]{18,-52,106,40,-31,64,14,113,-22,-110,-100}), 50);
        params.y = fbsPrefs.getInt(StrVault.d(7780, new byte[]{-123,117,-128,80,84,118,-11,120,-114,76,18}), 260);

        floatingBtn.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        showTrash(true);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int newX = initialX + (int) (event.getRawX() - initialTouchX);
                        int newY = initialY + (int) (event.getRawY() - initialTouchY);
                        params.x = newX;
                        params.y = newY;
                        try {
                            windowManager.updateViewLayout(floatingBtn, params);
                        } catch (Throwable ignored) {}

                        DisplayMetrics dm = getResources().getDisplayMetrics();
                        if (trashView != null) {
                            boolean overTrash = newY > dm.heightPixels - 300;
                            trashView.setBackground(getTrashDrawable(overTrash));
                        }
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        showTrash(false);
                        return true;
                    case MotionEvent.ACTION_UP:
                        showTrash(false);
                        DisplayMetrics dmUp = getResources().getDisplayMetrics();
                        if (params.y > dmUp.heightPixels - 300) {
                            getSharedPreferences(StrVault.d(11363, new byte[]{-125,-16,74,96,-78,-25,-19,-99,65,-38,35,-44,-67,71,-56,3,8,-20}), Context.MODE_PRIVATE)
                                    .edit().putBoolean(StrVault.d(14946, new byte[]{-127,-42,-41,-14,-106,-16,-48,116,-62,-29,-29,108,119,53,90,-19,101}), false).apply();
                            stopSelf();
                            return true;
                        }

                        long dx = (long) Math.abs(event.getRawX() - initialTouchX);
                        long dy = (long) Math.abs(event.getRawY() - initialTouchY);
                        if (dx < 12 && dy < 12) {
                            toggleStretchOnTap();
                        } else {
                            getSharedPreferences(StrVault.d(18529, new byte[]{-72,102,38,-32,-18,-16,75,2,-4,-13,33,-80,-47,-77,80,-45,30,-20}), Context.MODE_PRIVATE)
                                    .edit()
                                    .putInt(StrVault.d(22112, new byte[]{38,44,-5,-43,55,-104,17,-82,-1,-110,8}), params.x)
                                    .putInt(StrVault.d(25695, new byte[]{29,-44,-21,117,103,3,19,-81,-86,8,-119}), params.y)
                                    .apply();
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(floatingBtn, params);
        } catch (Throwable ignored) {}
    }

    private void createTrashView() {
        float density = getResources().getDisplayMetrics().density;
        trashView = new TextView(this);
        trashView.setText(StrVault.d(29428, new byte[]{-96,119,127,-37,85,79,53,-46,-80,2,113,76,-95,70,-18,-126,-18,70,-48,-21}));
        trashView.setTextSize(14);
        trashView.setGravity(Gravity.CENTER);
        trashView.setTextColor(Color.WHITE);
        trashView.setBackground(getTrashDrawable(false));
        trashView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        trashParams = new WindowManager.LayoutParams(
                (int) (140 * density),
                (int) (48 * density),
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        trashParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        trashParams.setTitle("");
        trashParams.y = 80;
    }

    private GradientDrawable getTrashDrawable(boolean hovered) {
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(24 * density);
        bg.setColor(hovered ? Color.parseColor(StrVault.d(29278, new byte[]{-25,106,107,-82,-102,79,-96,20,102})) : Color.parseColor(StrVault.d(32861, new byte[]{-78,-123,-37,-44,-101,11,-50,87,-109})));
        bg.setStroke((int) (1.5 * density), hovered ? Color.parseColor(StrVault.d(36444, new byte[]{-10,-47,103,-46,103,87,-99})) : Color.parseColor(StrVault.d(40027, new byte[]{-14,-93,122,9,-63,105,-83})));
        return bg;
    }

    private void showTrash(boolean show) {
        if (trashView == null || windowManager == null) return;
        try {
            if (show && !isSharedPreferencesStealth()) {
                if (!isTrashShown) {
                    trashView.setBackground(getTrashDrawable(false));
                    windowManager.addView(trashView, trashParams);
                    isTrashShown = true;
                }
            } else {
                if (isTrashShown) {
                    try { trashView.clearAnimation(); } catch (Throwable ignored) {}
                    windowManager.removeViewImmediate(trashView);
                    isTrashShown = false;
                }
            }
        } catch (Throwable ignored) {}
    }

    private boolean isSharedPreferencesStealth() {
        return false;
    }

    private void updateStealthFlag() {
        if (floatingBtn == null || params == null || windowManager == null) return;
        try {
            params.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
            windowManager.updateViewLayout(floatingBtn, params);
        } catch (Throwable ignored) {}
    }

    private void toggleStretchOnTap() {
        if (!stretchOpInFlight.compareAndSet(false, true)) {
            return;
        }
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            stretchOpInFlight.set(false);
            Toast.makeText(this, StrVault.d(29469, new byte[]{127,93,8,35,-83,60,-78,37,-24,-48,-66,93,124,1,37,-15,126,-101,59,76,79,77,-119,-73,107,47,9,75,-98,-117,3,-31,113,75,-86,-55,-8,79,31,-10,-92,-85,-107,-16,-39,27,88}), Toast.LENGTH_SHORT).show();
            TeleportEngine.requestShizukuPermissionIfNeeded();
            return;
        }
        SharedPreferences prefs = getSharedPreferences(StrVault.d(50776, new byte[]{20,56,-54,62,45,9,-28,32,-101,-85,75,111,27,68,58,50,-95,-58}), Context.MODE_PRIVATE);
        String ratio = prefs.getString(StrVault.d(54359, new byte[]{123,-82,17,90,29,52,120,-117,-123,101,-42,-110,4}), StrVault.d(57942, new byte[]{-33,49,70}));

        TeleportEngine.executeDisplayOperation(() -> {
            try {
            if (destroyed) return;
            boolean activeOnDev = isStretchedNow
                    || DisplayStretchGuard.isStretchMarkedActive(IlO0.this)
                    || DisplayStretchGuard.hasActiveOverrideOnDevice();
            if (activeOnDev) {
                boolean ok = TeleportEngine.resetResolutionToNativeSync();
                isStretchedNow = !ok;
                if (floatingBtn != null) {
                    floatingBtn.post(() -> {
                        if (destroyed) return;
                        if (floatingBtn != null) floatingBtn.setText(ok ? StrVault.k(1571995621, 1940658469, new byte[]{107}) : StrVault.m(1218917260, new byte[]{115,84,64}));
                        Toast.makeText(
                                IlO0.this,
                                ok ? StrVault.d(3525, new byte[]{80,1,33,22,97,-54,87,-73,-113,-65,-116,-30,9,112,-82,44,-109,-8,-59,77,-24,-95,-38,-16,-84,45,16,-35,73,-56,-35,70,-46,1,-50,57,-7,-39,3,116,-46,5,120,-1,59,-45,-70,77,-19,-29,-97,-45,98,-27,37,19,-34,-66,60,29,-30,-113,34,-32,94,41,-66,69,53,39,64,-47,118,-46,-8,60,-58,-13,63,-66,89,6,-73,-53,0,59,50,60,42,16,113,69,-7,-14,-36,-65,-8,-73})
                                   : StrVault.d(7108, new byte[]{17,-64,54,72,84,11,-5,78,102,-89,-30,125,99,-109,-1,102,33,53,115,-126,-60,55,33,105,119,40,-126,15,-1,5,-82,-76,76,-4,-26,127,120,104,-32,27,-25,-114,127,-92,-112,-36,26,73,-31,47,84,-70,-61,-81,83,92,56,-2,24,-107,26,66,87,-19,21,-37,-63,118,117,78,-47,93,36,79,6,-4,-115,82,-65,-7}),
                                Toast.LENGTH_LONG
                        ).show();
                    });
                }
                return;
            }
            if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
                if (floatingBtn != null) {
                    floatingBtn.post(() -> Toast.makeText(IlO0.this, StrVault.d(14676, new byte[]{-17,-99,24,-125,-125,98,38,72,-2,-128,-49,23,-53,-64,35,-52,-29,-103,2,-32,116,-77,37,-126,-87,40,96,-55,-30,12,67,-15,103,-127,40,118,15,-39,51,-46,118,101,-65,-37,-49,-27,-91,-16,100,-11,-57,-14,-89,28,-92,23,52,-122,97,29,-45,75,19,-72,-124}), Toast.LENGTH_SHORT).show());
                }
                return;
            }
            if (!NetGate.requireOnline(IlO0.this)) {
                return;
            }
            String applied = TeleportEngine.applyAspectRatioStretchSync(ratio);
            boolean ok = applied != null && !applied.isEmpty();
            isStretchedNow = ok || DisplayStretchGuard.isStretchMarkedActive(IlO0.this);
            if (floatingBtn != null) {
                floatingBtn.post(() -> {
                    if (destroyed) return;
                    if (floatingBtn != null) floatingBtn.setText(ok ? StrVault.m(2066446909, new byte[]{-127,-8,50}) : StrVault.k(783041654, 2136414677, new byte[]{56}));
                    Toast.makeText(
                            IlO0.this,
                            ok ? (StrVault.d(14274, new byte[]{81,-115,-37,19,-53,109,10,-56,-105,68,-71,109,-126}) + ratio + StrVault.d(17857, new byte[]{-4,2}) + applied + StrVault.d(21440, new byte[]{-117,-72,-18,13,-49,-49,52,-124}))
                               : TeleportEngine.getLastStretchErrorReason(),
                            Toast.LENGTH_LONG
                    ).show();
                });
            }
            } finally {
                // Destruction may occur while WindowManager is applying the override.
                if (destroyed) TeleportEngine.resetResolutionToNativeSync();
                stretchOpInFlight.set(false);
            }
        });
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        super.onDestroy();
        if (isStretchedNow || DisplayStretchGuard.isStretchMarkedActive(this)) {
            isStretchedNow = false;
            TeleportEngine.resetResolutionToNative();
        }
        showTrash(false);
        trashView = null;
        if (floatingBtn != null && windowManager != null) {
            try {
                windowManager.removeView(floatingBtn);
            } catch (Throwable ignored) {}
            floatingBtn = null;
        }
    }
}
