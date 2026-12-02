package com.teleport.so2;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private NativeTeleportUi nativeUi;
    private AndroidBridge activeBridge;
    private WindowManager windowManager;

    private View crosshairView;
    private WindowManager.LayoutParams crosshairParams;
    private String currentCrosshairType = "off";
    private int crosshairScale = 50;
    private int crosshairOpacity = 100;

    private View floatingBtnView;
    private TextView floatingTxtView;
    private View trashDropView;
    private CyberTrashView cyberTrashIconView;
    private WindowManager.LayoutParams floatBtnParams;
    private WindowManager.LayoutParams trashParams;

    private boolean isStretchedActive = false;
    private boolean stealthModeEnabled = false;
    private int cachedScreenHeight = 2400;
    private boolean screenMetricsValid = false;
    private final int[] cachedTrashLoc = new int[2];
    private final int[] cachedTrashSize = new int[2];
    private boolean cachedTrashValid = false;

    private static final int OVERLAY_TYPE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

    private static final int COLOR_CROSSHAIR_DEFAULT = Color.parseColor("#D946EF");
    private static final int COLOR_CROSSHAIR_FALLBACK = Color.parseColor("#00E5FF");

    private int crosshairColor = COLOR_CROSSHAIR_DEFAULT;

    private static class CyberTrashView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private final RectF binBody = new RectF();
        private boolean hovered = false;

        public CyberTrashView(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_HARDWARE, null);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(4.5f);

            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeWidth(4.2f);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);

            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(30f);
            textPaint.setFakeBoldText(true);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        public void setHovered(boolean isHover) {
            if (this.hovered != isHover) {
                this.hovered = isHover;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            pillRect.set(4f, 4f, w - 4f, h - 4f);

            bgPaint.setColor(hovered ? Color.parseColor("#DC2626") : Color.parseColor("#CC14141F"));
            borderPaint.setColor(hovered ? Color.parseColor("#FCA5A5") : Color.parseColor("#EF4444"));
            iconPaint.setColor(Color.WHITE);

            canvas.drawRoundRect(pillRect, r, r, bgPaint);
            canvas.drawRoundRect(pillRect, r, r, borderPaint);

            float cx = 56f;
            float cy = h / 2f;
            canvas.drawLine(cx - 18f, cy - 12f, cx + 18f, cy - 12f, iconPaint);
            canvas.drawLine(cx - 7f, cy - 18f, cx + 7f, cy - 18f, iconPaint);
            binBody.set(cx - 13f, cy - 10f, cx + 13f, cy + 16f);
            canvas.drawRoundRect(binBody, 4f, 4f, iconPaint);
            canvas.drawLine(cx - 5f, cy - 3f, cx - 5f, cy + 10f, iconPaint);
            canvas.drawLine(cx + 5f, cy - 3f, cx + 5f, cy + 10f, iconPaint);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float ty = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(hovered ? StrVault.d(28928, new byte[]{-103,50,54,-85,-43,18,72,-25,50,-36,-66,-47,105,25,122,101,75,-52}) : StrVault.d(28969, new byte[]{1,105,-93,114,124,-75,-102,9,-70,32,-122,-92}), cx + 32f, ty, textPaint);
        }
    }

    private boolean isTabletDevice() {
        Configuration cfg = getResources().getConfiguration();
        return cfg != null && cfg.smallestScreenWidthDp >= 600;
    }

    private void applySafeOrientation() {
        try {
            if (isTabletDevice()) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.parseColor("#060709")));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        applySafeOrientation();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                Display display = getWindowManager().getDefaultDisplay();
                Display.Mode currentMode = display.getMode();
                Display.Mode bestMode = currentMode;
                float maxRate = 0f;
                for (Display.Mode mode : display.getSupportedModes()) {
                    if (mode.getPhysicalWidth() == currentMode.getPhysicalWidth()
                            && mode.getPhysicalHeight() == currentMode.getPhysicalHeight()
                            && mode.getRefreshRate() > maxRate) {
                        maxRate = mode.getRefreshRate();
                        bestMode = mode;
                    }
                }
                lp.preferredDisplayModeId = bestMode.getModeId();
                getWindow().setAttributes(lp);
            } catch (Throwable ignored) {}
        }

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        try {
            if (windowManager != null && windowManager.getDefaultDisplay() != null) {
                windowManager.getDefaultDisplay().getRealMetrics(dm);
            } else {
                dm = getResources().getDisplayMetrics();
            }
        } catch (Throwable t) {
            dm = getResources().getDisplayMetrics();
        }
        cachedScreenHeight = Math.max(dm.widthPixels, dm.heightPixels);
        screenMetricsValid = true;

        final SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        int nativeShort = Math.min(dm.widthPixels, dm.heightPixels);
        int nativeLong = Math.max(dm.widthPixels, dm.heightPixels);
        if ((float) nativeLong / Math.max(1, nativeShort) > 1.85f || !prefs.contains("native_short_px")) {
            prefs.edit()
                    .putInt("native_short_px", nativeShort)
                    .putInt("native_long_px", nativeLong)
                    .apply();
        }

        stealthModeEnabled = prefs.getBoolean("stealth_overlays", false);

        final FrameLayout rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(Color.parseColor("#060709"));

        final TextView bootStatus = new TextView(this);
        bootStatus.setTextColor(Color.parseColor("#38BDF8"));
        bootStatus.setTextSize(14f);
        bootStatus.setGravity(Gravity.CENTER);
        bootStatus.setText(StrVault.d(29010, new byte[]{-109,-42,-54,-44,61,-98,-29,113,-118,75,80,-11,39,21,112,-69,91,-33,52,-46,-32,125,-21,63,-4,21,36,26,-69,-112,49,-48,-113,113,-39,-88,-74,23,26,-26,-78,45}));
        rootContainer.addView(bootStatus, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        setContentView(rootContainer);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            rootContainer.setOnApplyWindowInsetsListener((v, insets) -> {
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                    top = sys.top;
                    bottom = sys.bottom;
                }
                if (nativeUi != null) {
                    nativeUi.applySystemBarInsets(top, bottom);
                }
                return insets;
            });
            rootContainer.requestApplyInsets();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            List<String> needed = new ArrayList<>();
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.RECORD_AUDIO);
            }
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                    needed.add("android.permission.POST_NOTIFICATIONS");
                }
            }
            if (!needed.isEmpty()) {
                requestPermissions(needed.toArray(new String[0]), 2002);
            }
        }

        Thread bootThread = new Thread(() -> {
            try {
                String guardReason = TeleportApp.getPrewarmGuardReason();
                if (guardReason == null) {
                    guardReason = NativeGuard.enforceOrGetReason(MainActivity.this);
                }
                if (!"OK".equals(guardReason)) {
                    final String finalReason = guardReason;
                    runOnUiThread(() -> {
                        bootStatus.setTextColor(Color.parseColor("#FF5555"));
                        bootStatus.setText("Integrity Error (" + finalReason + ")");
                    });
                    return;
                }

                SecurityShield.startBackgroundGuard(MainActivity.this);
                TeleportEngine.init(MainActivity.this);
                final AndroidBridge bridge = new AndroidBridge(MainActivity.this);
                activeBridge = bridge;

                runOnUiThread(() -> {
                    try {
                        nativeUi = new NativeTeleportUi(MainActivity.this, bridge);
                        if (Build.VERSION.SDK_INT >= 33) {
                            try {
                                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9202);
                                }
                            } catch (Throwable ignored) {}
                        }
                        TeleportNotifControl.attachUiListener((running, paused, pid) -> {
                            if (nativeUi != null) {
                                nativeUi.onNotifEngineStateChanged(running, paused, pid);
                            }
                        });
                        ServerPulseGuard.start(MainActivity.this);
                        ServerPulseGuard.attachListener((reachable, reason) -> {
                            if (activeBridge != null && !reachable) {
                                activeBridge.onServerConnectionLostKillSwitch();
                            }
                            if (nativeUi != null) {
                                nativeUi.onServerPulseStateChanged(reachable, reason);
                            }
                        });
                        rootContainer.removeAllViews();
                        rootContainer.addView(nativeUi.getRootView(), new FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                        ));
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                            rootContainer.requestApplyInsets();
                        }
                        toggleFloatingButton(false);
                    } catch (Throwable t) {
                        bootStatus.setTextColor(Color.parseColor("#FF5555"));
                        bootStatus.setText("UI_INIT_ERROR: " + t.getClass().getSimpleName() + ": " + t.getMessage());
                    }
                });

                TeleportEngine.requestShizukuPermissionIfNeeded();
                healBrokenTouchTimeouts();
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    bootStatus.setTextColor(Color.parseColor("#FF5555"));
                    bootStatus.setText("BOOT_ERROR: " + t.getClass().getSimpleName() + ": " + t.getMessage());
                });
            }
        }, "so2-boot");
        bootThread.setPriority(Thread.MAX_PRIORITY);
        bootThread.start();
    }

    public void onNativeRemoteConfigUpdated() {
        runOnUiThread(() -> {
            if (nativeUi != null) {
                nativeUi.onRemoteConfigUpdated();
            }
        });
    }

    public void onNativeCapsuleResult(final String resultJson) {
        runOnUiThread(() -> {
            if (nativeUi != null) {
                nativeUi.onCapsuleResult(resultJson);
            }
        });
    }

    public void onNativeForceKick(final String reason) {
        runOnUiThread(() -> {
            if (nativeUi != null) {
                nativeUi.showAuthScreen(reason);
            }
        });
    }

    public void evalJsFromNotification(final String jsCode) {
        if (jsCode == null) return;
        if (jsCode.contains("forceShowKickScreen")) {
            onNativeForceKick(StrVault.d(29051, new byte[]{11,57,70,-77,60,8,125,-27,-64,0,-114,-67,44,-61,96,-82,98,-70,-116,-77,-7,-78,-119,51,-33,53,38,2,-20,-116,71,-45,66,20,114,68,-88,9,1,-123,56,-41,106,16,-65,114,10,-63,93,-28,23,-127,59,-40,-112,78,90,24,21,-19,-80,6,-120,-56,-99,-51,90}));
        } else if (jsCode.contains("onRemoteConfigUpdated")) {
            onNativeRemoteConfigUpdated();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 3005 && resultCode == Activity.RESULT_OK && data != null && nativeUi != null) {
            Uri uri = data.getData();
            if (uri != null) {
                nativeUi.onAvatarUriSelected(uri);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (nativeUi != null) {
            nativeUi.onViewportResized();
        }
    }

    private void handleSwipeBackNavigation() {
        if (nativeUi != null && nativeUi.handleBackPress()) {
            return;
        }
        moveTaskToBack(true);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleSwipeBackNavigation();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
            handleSwipeBackNavigation();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        FramePacerMonitor.pause();
        ServerPulseGuard.setForeground(false);
        if (nativeUi != null) {
            nativeUi.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nativeUi != null && !NativeGuard.isIntegrityOk()) {
            NativeGuard.terminate();
            return;
        }
        applySafeOrientation();
        FramePacerMonitor.attach(this);
        ServerPulseGuard.setForeground(true);
        if (nativeUi != null) {
            nativeUi.onResume();
        }
    }

    public void healBrokenTouchTimeouts() {
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) return;
        String pkg = getPackageName();
        TeleportEngine.execShizukuCommand(
                "settings put global block_untrusted_touches 0; " +
                "settings put secure block_untrusted_touches 0; " +
                "settings put system block_untrusted_touches 0; " +
                "settings put global maximum_obscuring_opacity_for_touch 1.0; " +
                "device_config put input_native_boot maximum_obscuring_opacity_for_touch 1.0; " +
                "device_config put window_manager block_untrusted_touches 0; " +
                "cmd appops set " + pkg + " SYSTEM_ALERT_WINDOW allow; " +
                "cmd appops set " + pkg + " POST_NOTIFICATION allow; " +
                "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS; " +
                "pm grant " + pkg + " android.permission.RECORD_AUDIO; " +
                "settings put secure long_press_timeout 340; " +
                "settings put secure multi_press_timeout 240; " +
                "settings put secure tap_duration_threshold 0.0; " +
                "settings put secure touch_blocking_period 0.0; " +
                "settings put system pointer_location 0; " +
                "settings put system show_touches 0"
        );
    }

    public boolean checkAndRequestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                runOnUiThread(() -> {
                    try {
                        Toast.makeText(this, StrVault.d(29092, new byte[]{-9,0,-103,-44,-84,-13,-128,-9,-119,-77,44,-31,100,-8,127,19,90,-22,-6,65,-18,32,-13,37,26,-57,-71,57,-36,-22,-94,38,-105,23,-50,-43,-96,42,-16,-63,76,50,-71,125,86,35,-38,78,19,91,110,90,68,-88,-27,-39,-65,7,79,-48,-82,68,-68,39,-90,-97,-93,-70,51,-85,-27,-6,-58,77,-3,-20,7,-6,-123,122,-46,36,76,19,38,-112,20,32,44,19,-4}), Toast.LENGTH_LONG).show();
                        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception ignored) {}
                });
                return false;
            }
        }
        return true;
    }

    private int getStealthOverlayFlags(boolean nonTouchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (nonTouchable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        if (stealthModeEnabled) {
            flags |= WindowManager.LayoutParams.FLAG_SECURE;
        }
        return flags;
    }

    public void updateOverlayStealthFlag(boolean enabled) {
        if (this.stealthModeEnabled == enabled) return;
        this.stealthModeEnabled = enabled;
        runOnUiThread(() -> {
            try {
                if (crosshairView != null && crosshairParams != null) {
                    crosshairParams.flags = getStealthOverlayFlags(true);
                    windowManager.updateViewLayout(crosshairView, crosshairParams);
                }
                if (floatingBtnView != null && floatBtnParams != null) {
                    floatBtnParams.flags = getStealthOverlayFlags(false);
                    windowManager.updateViewLayout(floatingBtnView, floatBtnParams);
                }
            } catch (Exception ignored) {}
        });
    }

    public void updateCrosshairStyle(int scale, int opacity, String colorHex) {
        this.crosshairScale = Math.max(10, Math.min(100, scale));
        this.crosshairOpacity = Math.max(15, Math.min(100, opacity));
        try {
            this.crosshairColor = Color.parseColor(colorHex);
        } catch (Exception e) {
            this.crosshairColor = COLOR_CROSSHAIR_FALLBACK;
        }
        runOnUiThread(() -> {
            if (crosshairView != null) crosshairView.invalidate();
        });
    }

    public void updateCrosshair(String type) {
        this.currentCrosshairType = type == null ? "off" : type;
        runOnUiThread(() -> {
            if ("off".equalsIgnoreCase(currentCrosshairType)) {
                removeCrosshairOverlay();
                return;
            }
            if (!checkAndRequestOverlayPermission()) return;

            if (crosshairView == null) {
                crosshairView = new View(this) {
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                    @Override
                    protected void onDraw(Canvas canvas) {
                        super.onDraw(canvas);
                        int cx = getWidth() / 2;
                        int cy = getHeight() / 2;

                        float size = 5f + (crosshairScale / 100f) * 22f;
                        float gap = 2.5f + (crosshairScale / 100f) * 7f;

                        paint.setColor(crosshairColor);
                        paint.setAlpha((int) (255 * (crosshairOpacity / 100f)));
                        paint.setStrokeWidth(2.8f);

                        if ("dot".equalsIgnoreCase(currentCrosshairType)) {
                            paint.setStyle(Paint.Style.FILL);
                            canvas.drawCircle(cx, cy, Math.max(3.2f, size * 0.28f), paint);
                        } else if ("tshape".equalsIgnoreCase(currentCrosshairType)) {
                            paint.setStyle(Paint.Style.STROKE);
                            canvas.drawLine(cx - size, cy, cx - gap, cy, paint);
                            canvas.drawLine(cx + gap, cy, cx + size, cy, paint);
                            canvas.drawLine(cx, cy + gap, cx, cy + size, paint);
                        } else if ("circle".equalsIgnoreCase(currentCrosshairType)) {
                            paint.setStyle(Paint.Style.STROKE);
                            canvas.drawCircle(cx, cy, size * 0.65f, paint);
                            paint.setStyle(Paint.Style.FILL);
                            canvas.drawCircle(cx, cy, 2.2f, paint);
                        } else {
                            paint.setStyle(Paint.Style.STROKE);
                            canvas.drawLine(cx - size, cy, cx - gap, cy, paint);
                            canvas.drawLine(cx + gap, cy, cx + size, cy, paint);
                            canvas.drawLine(cx, cy - size, cx, cy - gap, paint);
                            canvas.drawLine(cx, cy + gap, cx, cy + size, paint);
                        }
                    }
                };
                crosshairView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

                int overlayType = OVERLAY_TYPE;

                crosshairParams = new WindowManager.LayoutParams(
                        96, 96,
                        overlayType,
                        getStealthOverlayFlags(true),
                        PixelFormat.TRANSLUCENT
                );
                crosshairParams.gravity = Gravity.CENTER;
                try {
                    windowManager.addView(crosshairView, crosshairParams);
                } catch (Exception ignored) {}
            } else {
                crosshairView.invalidate();
            }
        });
    }

    private void removeCrosshairOverlay() {
        if (crosshairView != null) {
            try { windowManager.removeView(crosshairView); } catch (Exception ignored) {}
            crosshairView = null;
        }
    }

    private boolean isOverTrashBox(float rawTouchX, float rawTouchY) {
        if (!screenMetricsValid) {
            DisplayMetrics m = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(m);
            cachedScreenHeight = m.heightPixels;
            screenMetricsValid = true;
        }

        if (cyberTrashIconView != null && trashDropView != null && trashDropView.getVisibility() == View.VISIBLE) {
            if (!cachedTrashValid) {
                cyberTrashIconView.getLocationOnScreen(cachedTrashLoc);
                cachedTrashSize[0] = cyberTrashIconView.getWidth();
                cachedTrashSize[1] = cyberTrashIconView.getHeight();
                cachedTrashValid = true;
            }
            int boxLeft = cachedTrashLoc[0] - 80;
            int boxTop = cachedTrashLoc[1] - 90;
            int boxRight = cachedTrashLoc[0] + cachedTrashSize[0] + 80;
            int boxBottom = cachedTrashLoc[1] + cachedTrashSize[1] + 120;

            if (rawTouchX >= boxLeft && rawTouchX <= boxRight && rawTouchY >= boxTop && rawTouchY <= boxBottom) {
                return true;
            }
        }
        return rawTouchY >= (cachedScreenHeight - 220);
    }

    public void toggleFloatingButton(boolean enable) {
        runOnUiThread(() -> {
            if (!enable) {
                removeFloatingButton();
                return;
            }
            if (!checkAndRequestOverlayPermission()) return;

            if (floatingBtnView != null) {
                updateFloatingBubbleAppearance();
                return;
            }

            DisplayMetrics dm = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(dm);
            cachedScreenHeight = dm.heightPixels;
            screenMetricsValid = true;

            int overlayType = OVERLAY_TYPE;

            trashDropView = new FrameLayout(this);
            cyberTrashIconView = new CyberTrashView(this);

            ((FrameLayout) trashDropView).addView(cyberTrashIconView, new FrameLayout.LayoutParams(
                    580,
                    126,
                    Gravity.CENTER
            ));
            trashDropView.setVisibility(View.GONE);

            trashParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    210,
                    overlayType,
                    getStealthOverlayFlags(true),
                    PixelFormat.TRANSLUCENT
            );
            trashParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            trashParams.y = 24;

            FrameLayout bubbleContainer = new FrameLayout(this);
            bubbleContainer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            floatingTxtView = new TextView(this);
            updateFloatingBubbleAppearance();

            bubbleContainer.addView(floatingTxtView, new FrameLayout.LayoutParams(128, 128, Gravity.CENTER));
            floatingBtnView = bubbleContainer;

            floatBtnParams = new WindowManager.LayoutParams(
                    142, 142,
                    overlayType,
                    getStealthOverlayFlags(false),
                    PixelFormat.TRANSLUCENT
            );
            SharedPreferences fbPrefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
            floatBtnParams.gravity = Gravity.TOP | Gravity.START;
            floatBtnParams.x = fbPrefs.getInt("float_btn_x", 40);
            floatBtnParams.y = fbPrefs.getInt("float_btn_y", 260);

            final int touchSlopPx = Math.round(12 * getResources().getDisplayMetrics().density);

            floatingBtnView.setOnTouchListener(new View.OnTouchListener() {
                private int initX, initY;
                private float touchX, touchY;
                private boolean moved = false;

                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            initX = floatBtnParams.x;
                            initY = floatBtnParams.y;
                            touchX = event.getRawX();
                            touchY = event.getRawY();
                            moved = false;
                            v.setScaleX(0.92f);
                            v.setScaleY(0.92f);
                            cachedTrashValid = false;
                            return true;

                        case MotionEvent.ACTION_MOVE:
                            int dx = (int) (event.getRawX() - touchX);
                            int dy = (int) (event.getRawY() - touchY);
                            if (Math.abs(dx) > touchSlopPx || Math.abs(dy) > touchSlopPx) {
                                moved = true;
                                if (trashDropView != null && trashDropView.getVisibility() != View.VISIBLE) {
                                    trashDropView.setAlpha(0f);
                                    trashDropView.setVisibility(View.VISIBLE);
                                    trashDropView.animate().alpha(1f).setDuration(140).start();
                                }
                            }
                            if (moved) {
                                floatBtnParams.x = initX + dx;
                                floatBtnParams.y = initY + dy;
                                try {
                                    windowManager.updateViewLayout(floatingBtnView, floatBtnParams);
                                } catch (Exception ignored) {}

                                if (cyberTrashIconView != null) {
                                    cyberTrashIconView.setHovered(isOverTrashBox(event.getRawX(), event.getRawY()));
                                }
                            }
                            return true;

                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            v.setScaleX(1.0f);
                            v.setScaleY(1.0f);
                            boolean dropInTrash = moved && isOverTrashBox(event.getRawX(), event.getRawY());
                            if (cyberTrashIconView != null) {
                                cyberTrashIconView.setHovered(false);
                            }
                            if (trashDropView != null) {
                                trashDropView.setVisibility(View.GONE);
                            }
                            if (dropInTrash) {
                                getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE)
                                        .edit().putBoolean("float_btn_enabled", false).apply();
                                if (isStretchedActive) {
                                    resetResolution();
                                }
                                removeFloatingButton();
                                Toast.makeText(MainActivity.this, StrVault.d(29133, new byte[]{-24,108,65,-66,-84,87,55,-46,-68,-25,-45,4,17,87,17,-102,-73,-6,45,-48,107,-106,-36,45,46,123,57,47,108,-37,-28,106,25,99,69,-84,-101,116,-77,-26,-48,54}), Toast.LENGTH_SHORT).show();
                                return true;
                            }
                            if (moved) {
                                getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE)
                                        .edit()
                                        .putInt("float_btn_x", floatBtnParams.x)
                                        .putInt("float_btn_y", floatBtnParams.y)
                                        .apply();
                            } else {
                                SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
                                String ratio = prefs.getString("stretch_ratio", "4:3");
                                if (!isStretchedActive) {
                                    applyResolutionRatio(ratio);
                                } else {
                                    resetResolution();
                                }
                            }
                            return true;
                    }
                    return false;
                }
            });

            try {
                windowManager.addView(trashDropView, trashParams);
                windowManager.addView(floatingBtnView, floatBtnParams);
            } catch (Exception ignored) {}
        });
    }

    public void updateFloatingBubbleAppearance() {
        if (floatingTxtView == null) return;
        SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        String ratio = prefs.getString("stretch_ratio", "4:3");

        floatingTxtView.setTextColor(Color.WHITE);
        floatingTxtView.setTextSize(13f);
        floatingTxtView.setGravity(Gravity.CENTER);
        floatingTxtView.setIncludeFontPadding(false);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.RECTANGLE);
        circle.setCornerRadius(38f);
        if (isStretchedActive) {
            floatingTxtView.setText("ON\n" + ratio);
            circle.setColor(Color.parseColor("#E610B981"));
            circle.setStroke(4, Color.parseColor("#FFFFFF"));
        } else {
            floatingTxtView.setText("TP\n" + ratio);
            circle.setColor(Color.parseColor("#D90B0719"));
            circle.setStroke(3, Color.parseColor("#00E5FF"));
        }
        floatingTxtView.setBackground(circle);
    }

    private void removeFloatingButton() {
        if (isStretchedActive) {
            isStretchedActive = false;
            TeleportEngine.resetResolutionToNative();
        }
        if (floatingBtnView != null) {
            try { windowManager.removeView(floatingBtnView); } catch (Exception ignored) {}
            floatingBtnView = null;
        }
        if (trashDropView != null) {
            try { windowManager.removeView(trashDropView); } catch (Exception ignored) {}
            trashDropView = null;
        }
    }

    public void applyResolutionRatio(String ratio) {
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            TeleportEngine.requestShizukuPermissionIfNeeded();
            runOnUiThread(() ->
                    Toast.makeText(MainActivity.this, StrVault.d(29174, new byte[]{-128,-63,53,38,-36,-112,-83,104,-51,96,101,-24,-88,-78,15,-116,68,-92,-86,-113,-11,91,-107,92,-11,-24,-26,-35,-36,45,89,-54,121,-93,38,40,39,-64,47,-31,-5,90,110,-108,-98,78,-92,-62,-75,-18,-46,-71,-1,-86,14,-89,30,-62,-115,46,30,-80,87,61,27,57,67,45,84,-62,-19,73,-64,83,52,-33,-60,-107,13,-61,-34,61,126,70,64,-60,63,-73,-7,17,124,-102,113,9,33,80,-77,23,-35,59,-63,-125,-103,-123,44,48}), Toast.LENGTH_LONG).show()
            );
            return;
        }

        SharedPreferences prefs = getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? "4:3" : ratio.trim();
        prefs.edit().putString("stretch_ratio", cleanRatio).apply();

        DisplayMetrics dm = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);

        int savedBaseShort = prefs.getInt("native_short_px", 0);
        int savedBaseLong = prefs.getInt("native_long_px", 0);

        if (savedBaseShort <= 0 || savedBaseLong <= 0) {
            savedBaseShort = Math.min(dm.widthPixels, dm.heightPixels);
            savedBaseLong = Math.max(dm.widthPixels, dm.heightPixels);
            prefs.edit()
                    .putInt("native_short_px", savedBaseShort)
                    .putInt("native_long_px", savedBaseLong)
                    .apply();
        }

        final int baseShort = savedBaseShort;
        int targetLong;
        if ("5:4".equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 5f / 4f);
        } else if ("4:3".equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 4f / 3f);
        } else if ("3:2".equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 3f / 2f);
        } else if ("16:10".equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 16f / 10f);
        } else {
            targetLong = Math.round(baseShort * 16f / 9f);
        }

        if ((targetLong & 1) == 1) targetLong++;
        final int finalLong = targetLong;

        int currentRot = windowManager.getDefaultDisplay().getRotation();
        final int lockUserRot = (currentRot == Surface.ROTATION_270) ? 3 : 1;

        isStretchedActive = true;
        runOnUiThread(() -> {
            updateFloatingBubbleAppearance();
            Toast.makeText(MainActivity.this, StrVault.d(29215, new byte[]{110,-93,-5,-38,-90,-29,123,-127,-76,110,-118,75,-47,127,108,45,46,3}) + cleanRatio + StrVault.d(29256, new byte[]{-64,-113,-77,-108,127,-26,44,-117,76,63,-33,64,-69,-52,-107,94}), Toast.LENGTH_SHORT).show();
        });

        TeleportEngine.applyAspectRatioStretch(cleanRatio);
        screenMetricsValid = false;
        cachedTrashValid = false;
    }

    public void resetResolution() {
        isStretchedActive = false;
        runOnUiThread(() -> {
            updateFloatingBubbleAppearance();
            Toast.makeText(MainActivity.this, StrVault.d(29297, new byte[]{46,-14,117,-74,-8,-20,60,90,85,-68,-96,115,39,-67,80,-46,-16,51,-78,84,16,123,120,-92,-13,125,79,25,-3,-95,85,31,56,69,88,-45,-26,-61,-116,-21,46,-78,11,-86,-21,54,122,59,-27,108,126,1,12,-2,23,31,-110,23}), Toast.LENGTH_SHORT).show();
        });

        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) return;

        TeleportEngine.resetResolutionToNative();
        screenMetricsValid = false;
        cachedTrashValid = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        FramePacerMonitor.detach();
        if (nativeUi != null) {
            try { nativeUi.onDestroy(); } catch (Throwable ignored) {}
            nativeUi = null;
        }
        if (activeBridge != null) {
            try { activeBridge.cleanup(); } catch (Throwable ignored) {}
            activeBridge = null;
        }
        removeCrosshairOverlay();
        removeFloatingButton();
    }
}
