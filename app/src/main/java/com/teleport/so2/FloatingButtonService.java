package com.teleport.so2;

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

public class FloatingButtonService extends Service {
    private WindowManager windowManager;
    private TextView floatingBtn;
    private TextView trashView;
    private WindowManager.LayoutParams params;
    private WindowManager.LayoutParams trashParams;
    private boolean isStretchedNow = false;
    private boolean isTrashShown = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && intent.hasExtra("ratio")) {
            String r = intent.getStringExtra("ratio");
            if (r != null && !r.trim().isEmpty()) {
                getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE)
                        .edit().putString("stretch_ratio", r.trim()).apply();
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
        floatingBtn.setText(isStretchedNow ? "⚡" : "T");
        floatingBtn.setTextSize(17);
        floatingBtn.setGravity(Gravity.CENTER);
        floatingBtn.setTextColor(Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#E60B192C"));
        bg.setStroke((int) (2 * density), Color.parseColor("#38BDF8"));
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
        SharedPreferences fbsPrefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = fbsPrefs.getInt("float_btn_x", 50);
        params.y = fbsPrefs.getInt("float_btn_y", 260);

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
                        } catch (Exception ignored) {}

                        DisplayMetrics dm = getResources().getDisplayMetrics();
                        if (trashView != null) {
                            boolean overTrash = newY > dm.heightPixels - 300;
                            trashView.setBackground(getTrashDrawable(overTrash));
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        showTrash(false);
                        DisplayMetrics dmUp = getResources().getDisplayMetrics();
                        if (params.y > dmUp.heightPixels - 300) {
                            getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE)
                                    .edit().putBoolean("float_btn_enabled", false).apply();
                            stopSelf();
                            return true;
                        }

                        long dx = (long) Math.abs(event.getRawX() - initialTouchX);
                        long dy = (long) Math.abs(event.getRawY() - initialTouchY);
                        if (dx < 12 && dy < 12) {
                            toggleStretchOnTap();
                        } else {
                            getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE)
                                    .edit()
                                    .putInt("float_btn_x", params.x)
                                    .putInt("float_btn_y", params.y)
                                    .apply();
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(floatingBtn, params);
        } catch (Exception ignored) {}
    }

    private void createTrashView() {
        float density = getResources().getDisplayMetrics().density;
        trashView = new TextView(this);
        trashView.setText(StrVault.d(29428, new byte[]{-96,119,127,-37,85,79,53,-46,-80,2,113,76,-95,70,-18,-126,-18,70,-48,-21}));
        trashView.setTextSize(14);
        trashView.setGravity(Gravity.CENTER);
        trashView.setTextColor(Color.WHITE);
        trashView.setBackground(getTrashDrawable(false));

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
        trashParams.y = 80;
    }

    private GradientDrawable getTrashDrawable(boolean hovered) {
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(24 * density);
        bg.setColor(hovered ? Color.parseColor("#CCDC2626") : Color.parseColor("#CC040914"));
        bg.setStroke((int) (1.5 * density), hovered ? Color.parseColor("#FCA5A5") : Color.parseColor("#FB7185"));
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
                    windowManager.removeView(trashView);
                    isTrashShown = false;
                }
            }
        } catch (Exception ignored) {}
    }

    private boolean isSharedPreferencesStealth() {
        SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        return prefs.getBoolean("stealth_overlays", false);
    }

    private void updateStealthFlag() {
        if (floatingBtn == null || params == null || windowManager == null) return;
        boolean stealth = isSharedPreferencesStealth();
        try {
            if (stealth) {
                params.flags |= WindowManager.LayoutParams.FLAG_SECURE;
            } else {
                params.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
            }
            windowManager.updateViewLayout(floatingBtn, params);
        } catch (Exception ignored) {}
    }

    private void toggleStretchOnTap() {
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            Toast.makeText(this, StrVault.d(29469, new byte[]{127,93,8,35,-83,60,-78,37,-24,-48,-66,93,124,1,37,-15,126,-101,59,76,79,77,-119,-73,107,47,9,75,-98,-117,3,-31,113,75,-86,-55,-8,79,31,-10,-92,-85,-107,-16,-39,27,88}), Toast.LENGTH_SHORT).show();
            TeleportEngine.requestShizukuPermissionIfNeeded();
            return;
        }
        SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        String ratio = prefs.getString("stretch_ratio", "4:3");

        if (isStretchedNow || DisplayStretchGuard.isStretchMarkedActive(this)) {
            isStretchedNow = false;
            TeleportEngine.resetResolutionToNative();
            floatingBtn.setText("T");
            Toast.makeText(this, StrVault.d(29551, new byte[]{-35,-6,-84,-59,77,-53,-77,-91,-71,16,67,42,-77,-111,124,-23,-127,-69,112,-54,77,-122,32,-93,-67}), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!NetGate.requireOnline(this)) {
            return;
        }
        if (TeleportEngine.applyAspectRatioStretch(ratio)) {
            isStretchedNow = true;
            floatingBtn.setText("⚡");
            Toast.makeText(this, StrVault.d(29510, new byte[]{-19,75,-71,-20,124,-93,120,-34,-21,5,-85,-98,-107}) + ratio + " + Teleport PRO", Toast.LENGTH_SHORT).show();
        } else {
            TeleportEngine.resetResolutionToNative();
            floatingBtn.setText("T");
            Toast.makeText(this, StrVault.d(29551, new byte[]{-35,-6,-84,-59,77,-53,-77,-91,-71,16,67,42,-77,-111,124,-23,-127,-69,112,-54,77,-122,32,-93,-67}), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (isStretchedNow) {
            isStretchedNow = false;
            TeleportEngine.resetResolutionToNative();
        }
        showTrash(false);
        trashView = null;
        if (floatingBtn != null && windowManager != null) {
            try {
                windowManager.removeView(floatingBtn);
            } catch (Exception ignored) {}
            floatingBtn = null;
        }
    }
}
