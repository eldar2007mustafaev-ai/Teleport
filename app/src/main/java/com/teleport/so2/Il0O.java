package com.teleport.so2;

import com.teleport.so2.p4.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p0.*;
import com.teleport.so2.p1.*;

import android.Manifest;
import android.app.Activity;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.content.Context;
import android.content.res.Configuration;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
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

public class Il0O extends Activity {

    private NativeTeleportUi nativeUi;
    private TeleportSplashView splashView;
    private AndroidBridge activeBridge;
    private TeleportNotifControl.UiStateSyncListener notifSyncListener;
    private volatile boolean replayReqInFlight = false;
    private WindowManager windowManager;

    private View crosshairView;
    private WindowManager.LayoutParams crosshairParams;
    private String currentCrosshairType = StrVault.d(24351, new byte[]{14,31,-50});
    private int crosshairScale = 50;
    private int crosshairOpacity = 100;

    private View floatingBtnView;
    private TextView floatingTxtView;
    private View trashDropView;
    private CyberTrashView cyberTrashIconView;
    private WindowManager.LayoutParams floatBtnParams;
    private WindowManager.LayoutParams trashParams;

    private boolean isStretchedActive = false;
    private boolean displayChangePending = false;
    private volatile int displayChangeGeneration = 0;
    private boolean stealthModeEnabled = false;
    private int cachedScreenHeight = 2400;
    private boolean screenMetricsValid = false;
    private final int[] cachedTrashLoc = new int[2];
    private final int[] cachedTrashSize = new int[2];
    private boolean cachedTrashValid = false;

    private static final int OVERLAY_TYPE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

    private static final int COLOR_CROSSHAIR_DEFAULT = Color.parseColor(StrVault.d(27934, new byte[]{17,24,117,-107,-35,81,28}));
    private static final int COLOR_CROSSHAIR_FALLBACK = Color.parseColor(StrVault.d(31517, new byte[]{-20,3,-32,76,52,37,-43}));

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

            bgPaint.setColor(hovered ? Color.parseColor(StrVault.d(35100, new byte[]{100,-25,31,-5,-111,-25,-22})) : Color.parseColor(StrVault.d(38683, new byte[]{-24,-43,-60,-14,66,-37,-76,106,12})));
            borderPaint.setColor(hovered ? Color.parseColor(StrVault.d(42266, new byte[]{-72,-47,-10,82,-29,50,-114})) : Color.parseColor(StrVault.d(45849, new byte[]{-35,118,-54,-66,-18,117,66})));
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
        return DeviceFormFactor.isTablet(this);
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
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.parseColor(StrVault.d(49432, new byte[]{-38,114,-58,-104,-116,127,44}))));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        applySafeOrientation();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        // Let Android select the refresh rate dynamically. Forcing the panel maximum
        // can increase heat and power draw without improving this mostly static UI.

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

        final SharedPreferences prefs = getSharedPreferences(StrVault.d(53015, new byte[]{-31,0,-47,47,87,-27,-9,64,77,-102,116,72,18,-115,88,79,66,-33}), Context.MODE_PRIVATE);
        int nativeShort = Math.min(dm.widthPixels, dm.heightPixels);
        int nativeLong = Math.max(dm.widthPixels, dm.heightPixels);
        if ((float) nativeLong / Math.max(1, nativeShort) > 1.85f || !prefs.contains(StrVault.d(56598, new byte[]{99,-65,-79,-17,-5,-80,-1,-13,12,-37,-65,-2,-125,37,105}))) {
            prefs.edit()
                    .putInt(StrVault.d(60181, new byte[]{115,105,-117,26,-27,90,53,15,-65,108,126,20,95,-3,59}), nativeShort)
                    .putInt(StrVault.d(5764, new byte[]{101,-35,30,-106,-73,63,-17,-60,103,124,-119,-81,94,-90}), nativeLong)
                    .apply();
        }

        stealthModeEnabled = false;
        prefs.edit().putBoolean(StrVault.d(9347, new byte[]{-53,81,-40,-124,84,-79,88,-1,42,0,103,123,44,-13,-80,41}), false).apply();

        final FrameLayout rootContainer = new FrameLayout(this);
        // Tapjacking defense: reject obscured overlay clicks over license/settings buttons
        rootContainer.setFilterTouchesWhenObscured(true);
        // Always allow screenshots and screen recording inside Teleport PRO (never black screen!)
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 33) {
            try { setRecentsScreenshotEnabled(true); } catch (Throwable ignored) {}
        }
        rootContainer.setBackgroundColor(Color.parseColor(StrVault.d(12930, new byte[]{-32,-63,109,-66,87,-105,-6})));

        final TextView bootStatus = new TextView(this);
        bootStatus.setTextColor(Color.parseColor(StrVault.d(16513, new byte[]{32,-115,61,-26,84,-10,-66})));
        bootStatus.setTextSize(14f);
        bootStatus.setGravity(Gravity.CENTER);
        bootStatus.setText(StrVault.d(29010, new byte[]{-109,-42,-54,-44,61,-98,-29,113,-118,75,80,-11,39,21,112,-69,91,-33,52,-46,-32,125,-21,63,-4,21,36,26,-69,-112,49,-48,-113,113,-39,-88,-74,23,26,-26,-78,45}));
        final TeleportSplashView splash = new TeleportSplashView(this);
        splashView = splash;
        rootContainer.addView(splash, new FrameLayout.LayoutParams(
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
            // v309: runtime permissions are no longer requested at cold start.
            // The in-app UI asks for each permission one by one, in its own
            // cyber-styled explanation window, only after the license key is
            // entered and the session is activated.
            SafeDiagLogger.init(Il0O.this);
        }

        Thread bootThread = new Thread(() -> {
            try {
                String guardReason = I0lO.getPrewarmGuardReason();
                if (!StrVault.d(41983, new byte[]{-125,70}).equals(guardReason)) {
                    guardReason = NativeGuard.enforceOrGetReason(Il0O.this);
                }
                if (!StrVault.d(27262, new byte[]{-91,23}).equals(guardReason) || !O0Il.isLoaded() || ((O0Il.m23() & 0x177) != 0x177)) {
                    final String finalReason = guardReason;
                    final String errMsg = StrVault.d(34428, new byte[]{-118,-87,9,-39,118,93,93,-13,26,94,-121,-82,-29,67,120,-21,-12}) + finalReason + StrVault.m(1436743239, new byte[]{-110});
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        bootStatus.setTextColor(Color.parseColor(StrVault.d(30845, new byte[]{-21,-7,12,-5,-114,-117,118})));
                        bootStatus.setText(errMsg);
                        if (splashView != null) splashView.showError(errMsg);
                    });
                    return;
                }

                SecurityShield.startBackgroundGuard(Il0O.this);
                TeleportEngine.init(Il0O.this);
                final boolean shizukuReady = TeleportEngine.isShizukuReady() || ShizukuManager.isPermissionGranted();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (splashView != null) splashView.setStage(1, "Проверка Shizuku…");
                });
                final AndroidBridge bridge = new AndroidBridge(Il0O.this);
                activeBridge = bridge;

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (splashView != null) splashView.setStage(2, null);
                });
                try { Thread.sleep(150L); } catch (InterruptedException ignored) {}

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (splashView != null) splashView.setStage(3, null);
                    try {
                        nativeUi = new NativeTeleportUi(Il0O.this, bridge);
                        notifSyncListener = (running, paused, pid) -> {
                            if (nativeUi != null) {
                                nativeUi.onNotifEngineStateChanged(running, paused, pid);
                            }
                        };
                        TeleportNotifControl.attachUiListener(notifSyncListener);
                        ServerPulseGuard.start(Il0O.this);
                        ServerPulseGuard.attachListener((reachable, reason) -> {
                            if (activeBridge != null && !reachable) {
                                activeBridge.onServerConnectionLostKillSwitch();
                            }
                            if (nativeUi != null) {
                                nativeUi.onServerPulseStateChanged(reachable, reason);
                            }
                        });
                        final View mainView = nativeUi.getRootView();
                        final FrameLayout.LayoutParams mainLp = new FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                        );
                        Runnable revealMain = () -> {
                            try {
                                if (isFinishing() || isDestroyed()) return;
                                if (mainView.getParent() == null) {
                                    rootContainer.addView(mainView, 0, mainLp);
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                                    try { rootContainer.requestApplyInsets(); } catch (Throwable ignored) {}
                                }
                                try { toggleFloatingButton(false); } catch (Throwable ignored) {}
                                if (splash != null && splash.getParent() == rootContainer) {
                                    splash.animate().alpha(0f).setDuration(300L).withEndAction(() -> {
                                        try { rootContainer.removeView(splash); } catch (Throwable ignored) {}
                                    }).start();
                                }
                            } catch (Throwable ignored) {}
                        };
                        if (splash != null && !splash.isErrorShown() && splash.getParent() == rootContainer && mainView.getParent() == null) {
                            splash.complete(revealMain);
                        } else {
                            rootContainer.removeAllViews();
                            rootContainer.addView(mainView, mainLp);
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                                try { rootContainer.requestApplyInsets(); } catch (Throwable ignored) {}
                            }
                            try { toggleFloatingButton(false); } catch (Throwable ignored) {}
                        }
                    } catch (Throwable t) {
                        String topFrame = "";
                        try {
                            StackTraceElement[] st = t.getStackTrace();
                            if (st != null && st.length > 0 && st[0] != null) {
                                topFrame = StrVault.m(1291033099, new byte[]{106}) + st[0].getClassName() + StrVault.k(184300520, 1346659983, new byte[]{96}) + st[0].getMethodName() + StrVault.m(1501699421, new byte[]{32}) + st[0].getLineNumber();
                            }
                        } catch (Throwable ignored) {}
                        final String errMsg = StrVault.d(48760, new byte[]{77,-9,21,-46,-50,-92,96,55,5,-63,49,-102,-27,-17,43}) + t.getClass().getSimpleName() + StrVault.d(52343, new byte[]{12,-41}) + t.getMessage() + topFrame;
                        bootStatus.setTextColor(Color.parseColor(StrVault.d(45177, new byte[]{93,-94,-52,38,-75,38,42})));
                        bootStatus.setText(errMsg);
                        if (splashView != null) splashView.showError(errMsg);
                    }
                });

                // v309: do not trigger Shizuku permission at boot; it is part of
                // the post-activation sequential permission onboarding.
                healBrokenTouchTimeouts();
            } catch (Throwable t) {
                final String errMsg = StrVault.d(59509, new byte[]{15,11,33,-24,38,8,-100,33,67,-90,-103,-103}) + t.getClass().getSimpleName() + StrVault.d(5092, new byte[]{-96,92}) + t.getMessage();
                runOnUiThread(() -> {
                    bootStatus.setTextColor(Color.parseColor(StrVault.d(55926, new byte[]{-17,-40,80,52,-62,126,-110})));
                    bootStatus.setText(errMsg);
                    if (splashView != null) splashView.showError(errMsg);
                });
            }
        }, StrVault.d(8675, new byte[]{63,-106,-14,47,49,68,30,-33}));
        bootThread.setPriority(Thread.NORM_PRIORITY);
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
        if (jsCode.contains(StrVault.d(12258, new byte[]{-56,39,118,-34,-1,18,-114,109,40,-103,98,31,101,118,77,-16,57,62,-39}))) {
            onNativeForceKick(StrVault.d(29051, new byte[]{11,57,70,-77,60,8,125,-27,-64,0,-114,-67,44,-61,96,-82,98,-70,-116,-77,-7,-78,-119,51,-33,53,38,2,-20,-116,71,-45,66,20,114,68,-88,9,1,-123,56,-41,106,16,-65,114,10,-63,93,-28,23,-127,59,-40,-112,78,90,24,21,-19,-80,6,-120,-56,-99,-51,90}));
        } else if (jsCode.contains(StrVault.d(15841, new byte[]{80,56,-98,-8,71,-52,3,-117,-77,-82,77,100,-73,-70,-81,96,121,-72,-64,-107,110}))) {
            onNativeRemoteConfigUpdated();
        }
    }

    public void requestInstantReplayCapture() {
        if (replayReqInFlight) return;
        replayReqInFlight = true;
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 3012);
            return;
        }
        launchScreenCaptureConsent();
    }

    private void launchScreenCaptureConsent() {
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null) {
                replayReqInFlight = false;
                if (nativeUi != null) nativeUi.onReplayPermissionResult(false);
                return;
            }
            Intent capIntent = (Build.VERSION.SDK_INT >= 34)
                    ? mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                    : mpm.createScreenCaptureIntent();
            startActivityForResult(capIntent, 3011);
        } catch (Throwable t) {
            replayReqInFlight = false;
            if (nativeUi != null) nativeUi.onReplayPermissionResult(false);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        ShizukuManager.onAndroidPermissionResult(requestCode, grantResults);
        if (nativeUi != null && (requestCode == 3101 || requestCode == 3102 || requestCode == 3103)) {
            nativeUi.onRuntimePermissionResult(requestCode, permissions, grantResults);
        }
        if (requestCode == 3012) {
            launchScreenCaptureConsent();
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
        } else if (requestCode == 3011) {
            replayReqInFlight = false;
            if (resultCode == Activity.RESULT_OK && data != null) {
                O0lI.requestStart(this, resultCode, data);
                if (nativeUi != null) nativeUi.onReplayPermissionResult(true);
            } else {
                if (nativeUi != null) nativeUi.onReplayPermissionResult(false);
            }
        } else if (requestCode == 3104) {
            if (nativeUi != null) nativeUi.onOverlayPermissionResult();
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
        // keep engine alive on pause
        if (nativeUi != null) {
            nativeUi.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        if (nativeUi != null && !NativeGuard.isIntegrityOk()) {
            NativeGuard.terminate();
            return;
        }
        applySafeOrientation();
        try { FramePacerMonitor.attach(this); } catch (Throwable ignored) {}
        ServerPulseGuard.setForeground(true);
        if (nativeUi != null) {
            nativeUi.onResume();
        }
    }

    public void healBrokenTouchTimeouts() {
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) return;
        String pkg = getPackageName();
        TeleportEngine.execShizukuCommand(
                " " +
                " " +
                " " +
                " " +
                " " +
                " " +
                StrVault.d(40922, new byte[]{114,82,-87,-2,69,14,-69,-22,17,-115,16,-97,46,-9,-3}) + pkg + StrVault.d(44505, new byte[]{68,-53,-30,-88,12,123,67,84,-89,-126,112,-40,-51,-44,-61,-61,58,-79,34,82,126,75,-68,-9,41,22,80,69}) +
                StrVault.d(48088, new byte[]{-19,-80,61,27,-99,123,37,45,42,-88,34,59,-78,-21,-28}) + pkg + StrVault.d(51671, new byte[]{-84,-4,16,-38,-95,-9,53,49,115,-80,40,48,-20,-105,-34,109,29,99,27,35,100,-67,23,109,51,57}) +
                StrVault.d(55254, new byte[]{18,-69,93,-106,-111,5,-50,102,-46}) + pkg + StrVault.d(58837, new byte[]{-73,68,29,-103,99,120,-60,-75,100,68,-127,0,47,19,12,-96,81,26,2,1,-48,-11,41,-118,-115,-108,-58,-91,49,-6,17,-27,61,89,72,-73,3,5,-69,126}) +
                StrVault.d(11586, new byte[]{127,-19,-45,-84,-109,12,-124,-96,-83,2,-52,47,98,-32,102,24,51,-120,23,30,-38,37,39,-83,-17,122,-95,-74,49,-49,106,96,-40,5,-14,15,122,-16,95,-55,119,-47,-54,12}) +
                StrVault.d(15169, new byte[]{-70,-94,-87,53,99,63,125,11,78,-102,45,67,6,32,68,-76,-114,100,-128,49,59,42,118,-26,54,-52,28,82,-84,43,-6,-123,60,-20,-100,-38,123,11,91,-105,2,21,41,80,-49}) +
                " " +
                " " +
                StrVault.d(25918, new byte[]{-56,86,-50,-81,103,-5,-3,35,92,-116,24,95,-82,107,114,53,72,46,-12,-77,-55,-3,92,-88,57,124,-70,97,-119,37,33,-25,-74,27,123,38,-126,109,59,-11}) +
                StrVault.d(29501, new byte[]{-11,-86,-54,31,64,-36,52,-24,-80,-60,25,43,-110,25,-72,-53,125,-60,112,103,-35,27,-31,-51,-71,104,71,-84,93,-31,-88,50,79,-93})
        );
    }

    public boolean checkAndRequestOverlayPermission() { return false; }

    private int getStealthOverlayFlags(boolean nonTouchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (nonTouchable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        // v267: Never set FLAG_SECURE on overlays (prevents black square crosshair on recordings & system screenshot block!)
        flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
        return flags;
    }

    public void updateOverlayStealthFlag(boolean enabled) {
        this.stealthModeEnabled = false;
        runOnUiThread(() -> {
            try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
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

    public void updateCrosshair(String type) { runOnUiThread(this::removeCrosshairOverlay); }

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

    public void toggleFloatingButton(boolean enable) { runOnUiThread(this::removeFloatingButton); }

    public void updateFloatingBubbleAppearance() {
        if (floatingTxtView == null) return;
        SharedPreferences prefs = getSharedPreferences(StrVault.d(35995, new byte[]{-61,72,21,-26,-41,54,-25,-20,-18,-45,12,103,-9,23,89,29,54,-90}), Context.MODE_PRIVATE);
        String ratio = prefs.getString(StrVault.d(39578, new byte[]{-24,-74,-105,-112,22,-10,120,91,-35,88,-112,50,-42}), StrVault.d(43161, new byte[]{-9,-9,-88}));

        floatingTxtView.setTextColor(Color.WHITE);
        floatingTxtView.setTextSize(13f);
        floatingTxtView.setGravity(Gravity.CENTER);
        floatingTxtView.setIncludeFontPadding(false);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.RECTANGLE);
        circle.setCornerRadius(38f);
        if (isStretchedActive) {
            floatingTxtView.setText(StrVault.d(46744, new byte[]{-101,-86,-37}) + ratio);
            circle.setColor(Color.parseColor(StrVault.d(50327, new byte[]{-100,65,-39,-22,4,-109,82,108,32})));
            circle.setStroke(4, Color.parseColor(StrVault.d(53910, new byte[]{103,-85,123,86,83,-19,-2})));
        } else {
            floatingTxtView.setText(StrVault.d(57493, new byte[]{-35,-18,93}) + ratio);
            circle.setColor(Color.parseColor(StrVault.d(61076, new byte[]{54,103,120,-88,87,116,-3,7,84})));
            circle.setStroke(3, Color.parseColor(StrVault.d(6659, new byte[]{27,86,-115,34,20,-43,-66})));
        }
        floatingTxtView.setBackground(circle);
    }

    private void removeFloatingButton() {
        if (isStretchedActive || displayChangePending) {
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
                    Toast.makeText(Il0O.this, StrVault.d(29174, new byte[]{-128,-63,53,38,-36,-112,-83,104,-51,96,101,-24,-88,-78,15,-116,68,-92,-86,-113,-11,91,-107,92,-11,-24,-26,-35,-36,45,89,-54,121,-93,38,40,39,-64,47,-31,-5,90,110,-108,-98,78,-92,-62,-75,-18,-46,-71,-1,-86,14,-89,30,-62,-115,46,30,-80,87,61,27,57,67,45,84,-62,-19,73,-64,83,52,-33,-60,-107,13,-61,-34,61,126,70,64,-60,63,-73,-7,17,124,-102,113,9,33,80,-77,23,-35,59,-63,-125,-103,-123,44,48}), Toast.LENGTH_LONG).show()
            );
            return;
        }

        SharedPreferences prefs = getSharedPreferences(StrVault.d(10242, new byte[]{21,-92,93,4,124,-121,71,-61,-105,-66,124,122,-28,14,-30,-85,-42,73}), Context.MODE_PRIVATE);
        String cleanRatio = (ratio == null || ratio.trim().isEmpty()) ? StrVault.d(13825, new byte[]{-65,-2,-118}) : ratio.trim();
        prefs.edit().putString(StrVault.d(17408, new byte[]{-41,85,-123,85,-92,-19,69,-76,71,83,-49,83,3}), cleanRatio).apply();

        DisplayMetrics dm = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);

        int savedBaseShort = prefs.getInt(StrVault.d(20991, new byte[]{-120,26,42,8,66,-87,-2,58,15,106,12,-88,74,-126,-75}), 0);
        int savedBaseLong = prefs.getInt(StrVault.d(24574, new byte[]{-13,-62,14,32,-46,-12,25,19,50,61,-18,-11,-60,-45}), 0);

        if (savedBaseShort <= 0 || savedBaseLong <= 0) {
            savedBaseShort = Math.min(dm.widthPixels, dm.heightPixels);
            savedBaseLong = Math.max(dm.widthPixels, dm.heightPixels);
            prefs.edit()
                    .putInt(StrVault.d(28157, new byte[]{22,105,82,89,-126,-26,-128,23,22,-109,-10,116,-89,59,49}), savedBaseShort)
                    .putInt(StrVault.d(31740, new byte[]{-116,56,-66,-81,63,40,-121,-28,60,-14,-84,101,68,127}), savedBaseLong)
                    .apply();
        }

        final int baseShort = savedBaseShort;
        int targetLong;
        if (StrVault.d(35323, new byte[]{109,-27,18}).equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 5f / 4f);
        } else if (StrVault.d(38906, new byte[]{-74,32,97}).equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 4f / 3f);
        } else if (StrVault.d(42489, new byte[]{-76,-77,-16}).equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 3f / 2f);
        } else if (StrVault.d(46072, new byte[]{61,46,-60,-84,64}).equals(cleanRatio)) {
            targetLong = Math.round(baseShort * 16f / 10f);
        } else {
            targetLong = Math.round(baseShort * 16f / 9f);
        }

        if ((targetLong & 1) == 1) targetLong++;
        final int finalLong = targetLong;

        int currentRot = windowManager.getDefaultDisplay().getRotation();
        final int lockUserRot = (currentRot == Surface.ROTATION_270) ? 3 : 1;

        if (displayChangePending) return;
        displayChangePending = true;
        final int generation = ++displayChangeGeneration;
        runOnUiThread(() -> {
            updateFloatingBubbleAppearance();
            Toast.makeText(Il0O.this, StrVault.d(29215, new byte[]{110,-93,-5,-38,-90,-29,123,-127,-76,110,-118,75,-47,127,108,45,46,3}) + cleanRatio + StrVault.d(29256, new byte[]{-64,-113,-77,-108,127,-26,44,-117,76,63,-33,64,-69,-52,-107,94}), Toast.LENGTH_SHORT).show();
        });

        TeleportEngine.changeDisplayAsync(cleanRatio, success -> {
            if (generation != displayChangeGeneration) return;
            displayChangePending = false;
            isStretchedActive = DisplayStretchGuard.isStretchMarkedActive(Il0O.this);
            updateFloatingBubbleAppearance();
            if (!success && !isFinishing() && !isDestroyed()) {
                Toast.makeText(Il0O.this, TeleportEngine.getLastStretchErrorReason(), Toast.LENGTH_LONG).show();
            }
        });
        screenMetricsValid = false;
        cachedTrashValid = false;
    }

    public void resetResolution() {
        displayChangePending = true;
        final int generation = ++displayChangeGeneration;
        runOnUiThread(() -> {
            updateFloatingBubbleAppearance();
            Toast.makeText(Il0O.this, StrVault.d(29297, new byte[]{46,-14,117,-74,-8,-20,60,90,85,-68,-96,115,39,-67,80,-46,-16,51,-78,84,16,123,120,-92,-13,125,79,25,-3,-95,85,31,56,69,88,-45,-26,-61,-116,-21,46,-78,11,-86,-21,54,122,59,-27,108,126,1,12,-2,23,31,-110,23}), Toast.LENGTH_SHORT).show();
        });

        TeleportEngine.changeDisplayAsync(null, success -> {
            if (generation != displayChangeGeneration) return;
            displayChangePending = false;
            isStretchedActive = DisplayStretchGuard.isStretchMarkedActive(Il0O.this);
            updateFloatingBubbleAppearance();
            if (!success && !isFinishing() && !isDestroyed()) {
                Toast.makeText(Il0O.this, "Не удалось восстановить разрешение. Проверьте доступ Shizuku и повторите сброс.", Toast.LENGTH_LONG).show();
            }
        });
        screenMetricsValid = false;
        cachedTrashValid = false;
    }

    @Override
    protected void onDestroy() {
        ++displayChangeGeneration;
        displayChangePending = false;
        splashView = null;
        if (isStretchedActive || DisplayStretchGuard.isStretchMarkedActive(this)) {
            isStretchedActive = false;
            TeleportEngine.resetResolutionToNative();
        }
        notifSyncListener = null;
        try { TeleportNotifControl.attachUiListener(null); } catch (Throwable ignored) {}
        try { ServerPulseGuard.attachListener(null); } catch (Throwable ignored) {}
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
        super.onDestroy();
    }
}
