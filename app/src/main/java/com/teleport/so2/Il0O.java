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
            List<String> needed = new ArrayList<>();
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.RECORD_AUDIO);
            }
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission(StrVault.d(20096, new byte[]{-47,-79,115,16,66,-87,-123,-84,-87,-55,97,12,124,-8,-32,-48,33,57,-41,-6,18,114,74,52,14,-114,-96,54,108,59,-113,0,90,47,-71,-35,116})) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(StrVault.d(23679, new byte[]{-20,-121,82,12,115,63,-11,-107,-21,33,100,103,-15,-110,46,-54,-38,-106,51,21,-94,-78,67,-98,88,121,85,-1,-81,-17,-29,-109,-5,-87,11,45,-86}));
                }
            }
            if (Build.VERSION.SDK_INT < 29) {
                if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
                }
            }
            if (!needed.isEmpty()) {
                requestPermissions(needed.toArray(new String[0]), 2002);
            }
            SafeDiagLogger.init(Il0O.this);
        }

        Thread bootThread = new Thread(() -> {
            try {
                String guardReason = I0lO.getPrewarmGuardReason();
                if (guardReason == null) {
                    guardReason = NativeGuard.enforceOrGetReason(Il0O.this);
                }
                if (!StrVault.d(27262, new byte[]{-91,23}).equals(guardReason) || !O0Il.isLoaded() || ((O0Il.m23() & 0x177) != 0x177)) {
                    final String finalReason = guardReason;
                    final String errMsg = StrVault.d(34428, new byte[]{-118,-87,9,-39,118,93,93,-13,26,94,-121,-82,-29,67,120,-21,-12}) + finalReason + StrVault.m(1436743239, new byte[]{-110});
                    runOnUiThread(() -> {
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
                    if (splashView != null) splashView.setStage(1, "Проверка Shizuku [" + (shizukuReady ? "ВКЛ" : "ВЫКЛ") + "]");
                });
                final AndroidBridge bridge = new AndroidBridge(Il0O.this);
                activeBridge = bridge;

                runOnUiThread(() -> {
                    if (splashView != null) splashView.setStage(2, null);
                });
                try { Thread.sleep(150L); } catch (InterruptedException ignored) {}

                runOnUiThread(() -> {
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

                TeleportEngine.requestShizukuPermissionIfNeeded();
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.RECORD_AUDIO);
            }
        }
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
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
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
                StrVault.d(19424, new byte[]{-29,118,8,-75,119,-120,-33,-128,-111,-32,113,-60,58,-22,34,9,4,10,110,93,1,107,117,-29,-105,-34,43,-116,51,5,-14,-27,-75,47,7,65,32,92,-17,-115,-85,35,57,-59,-127,-82,-109}) +
                StrVault.d(23007, new byte[]{96,107,43,95,-70,-77,-89,-82,-71,121,38,-54,-52,27,-95,53,115,-73,51,-126,71,-81,116,-52,107,-19,95,112,89,94,-34,78,-35,-16,-7,107,57,-8,11,-96,82,-8,-55,10,4,-111,-73}) +
                StrVault.d(26590, new byte[]{-37,-74,-100,71,88,65,-128,-40,-72,-32,26,0,112,-91,-18,126,-128,-74,-123,32,-34,-48,1,-74,34,14,47,125,-4,-2,-105,-22,-26,31,-101,-50,-12,16,73,63,100,-48,-53,-5,48,-42,-84}) +
                StrVault.d(30173, new byte[]{109,-14,92,114,78,90,-119,-37,123,7,111,10,-57,-89,-123,82,103,-64,-46,31,125,-120,-39,-2,19,-34,84,35,-9,73,11,-87,30,-19,15,48,20,36,-58,-123,106,31,0,69,-126,11,-13,-122,65,36,-89,11,67,-111,-50,-106,-78,85,-74,-66,25}) +
                StrVault.d(33756, new byte[]{-75,71,-42,-55,14,65,-85,18,57,-77,-77,77,-70,2,83,24,34,-81,-62,-7,-67,-33,-33,10,-3,69,-12,124,7,24,118,-58,-126,8,-15,-65,-76,-58,-19,-41,67,-101,-4,-121,-115,114,60,112,-15,21,-5,66,96,16,29,8,-25,73,47,27,-55,118,-11,-61,-42,-86,-50,-67,7,9,126,-9,-46,60,5,39,-77}) +
                StrVault.d(37339, new byte[]{86,-46,-99,105,-21,-114,-125,-57,-41,-111,-15,3,-3,-73,-33,-110,-78,-55,-1,33,93,-84,110,85,67,-127,37,105,-66,9,120,-67,-86,-106,63,-104,7,-63,-33,77,-39,29,-63,54,35,-97,-51,54,-117,-4,-87,16,11,-90,-110,-98,-51,-80,-40,-1}) +
                StrVault.d(40922, new byte[]{114,82,-87,-2,69,14,-69,-22,17,-115,16,-97,46,-9,-3}) + pkg + StrVault.d(44505, new byte[]{68,-53,-30,-88,12,123,67,84,-89,-126,112,-40,-51,-44,-61,-61,58,-79,34,82,126,75,-68,-9,41,22,80,69}) +
                StrVault.d(48088, new byte[]{-19,-80,61,27,-99,123,37,45,42,-88,34,59,-78,-21,-28}) + pkg + StrVault.d(51671, new byte[]{-84,-4,16,-38,-95,-9,53,49,115,-80,40,48,-20,-105,-34,109,29,99,27,35,100,-67,23,109,51,57}) +
                StrVault.d(55254, new byte[]{18,-69,93,-106,-111,5,-50,102,-46}) + pkg + StrVault.d(58837, new byte[]{-73,68,29,-103,99,120,-60,-75,100,68,-127,0,47,19,12,-96,81,26,2,1,-48,-11,41,-118,-115,-108,-58,-91,49,-6,17,-27,61,89,72,-73,3,5,-69,126}) +
                StrVault.d(4420, new byte[]{100,-2,31,-19,-23,-32,-42,-9,2}) + pkg + StrVault.d(8003, new byte[]{-38,-16,-125,98,-28,-59,-127,-55,6,103,-96,-127,30,114,15,36,28,-46,-2,18,85,60,108,73,71,53,42,-113,-113,-115,-63,-126,13,43}) +
                StrVault.d(11586, new byte[]{127,-19,-45,-84,-109,12,-124,-96,-83,2,-52,47,98,-32,102,24,51,-120,23,30,-38,37,39,-83,-17,122,-95,-74,49,-49,106,96,-40,5,-14,15,122,-16,95,-55,119,-47,-54,12}) +
                StrVault.d(15169, new byte[]{-70,-94,-87,53,99,63,125,11,78,-102,45,67,6,32,68,-76,-114,100,-128,49,59,42,118,-26,54,-52,28,82,-84,43,-6,-123,60,-20,-100,-38,123,11,91,-105,2,21,41,80,-49}) +
                StrVault.d(18752, new byte[]{-99,39,-101,117,87,-87,-102,-54,27,-57,94,-121,-122,-39,-18,11,49,-80,-76,-11,-109,-3,47,-7,-70,8,111,63,28,80,103,73,-72,22,62,8,45,79,91,-29,-126,77,-119,-95,120,-22,43,52}) +
                StrVault.d(22335, new byte[]{120,-45,34,-128,-117,65,-126,31,69,-3,-109,123,-77,-35,48,-70,86,-73,-51,127,3,-70,-22,-123,-116,-111,79,-121,88,93,63,101,115,94,40,92,34,63,-30,-67,-110,93,-32,116,-101,51,-68}) +
                StrVault.d(25918, new byte[]{-56,86,-50,-81,103,-5,-3,35,92,-116,24,95,-82,107,114,53,72,46,-12,-77,-55,-3,92,-88,57,124,-70,97,-119,37,33,-25,-74,27,123,38,-126,109,59,-11}) +
                StrVault.d(29501, new byte[]{-11,-86,-54,31,64,-36,52,-24,-80,-60,25,43,-110,25,-72,-53,125,-60,112,103,-35,27,-31,-51,-71,104,71,-84,93,-31,-88,50,79,-93})
        );
    }

    public boolean checkAndRequestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                runOnUiThread(() -> {
                    try {
                        Toast.makeText(this, StrVault.d(29092, new byte[]{-9,0,-103,-44,-84,-13,-128,-9,-119,-77,44,-31,100,-8,127,19,90,-22,-6,65,-18,32,-13,37,26,-57,-71,57,-36,-22,-94,38,-105,23,-50,-43,-96,42,-16,-63,76,50,-71,125,86,35,-38,78,19,91,110,90,68,-88,-27,-39,-65,7,79,-48,-82,68,-68,39,-90,-97,-93,-70,51,-85,-27,-6,-58,77,-3,-20,7,-6,-123,122,-46,36,76,19,38,-112,20,32,44,19,-4}), Toast.LENGTH_LONG).show();
                        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse(StrVault.d(33084, new byte[]{-71,51,49,-72,-114,13,-43,-116}) + getPackageName()));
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

    public void updateCrosshair(String type) {
        this.currentCrosshairType = type == null ? StrVault.d(36667, new byte[]{61,-127,-108}) : type;
        runOnUiThread(() -> {
            if (StrVault.d(40250, new byte[]{110,84,0}).equalsIgnoreCase(currentCrosshairType)) {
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

                        if (StrVault.d(43833, new byte[]{117,95,-126}).equalsIgnoreCase(currentCrosshairType)) {
                            paint.setStyle(Paint.Style.FILL);
                            canvas.drawCircle(cx, cy, Math.max(3.2f, size * 0.28f), paint);
                        } else if (StrVault.d(47416, new byte[]{82,-110,-94,-29,102,-95}).equalsIgnoreCase(currentCrosshairType)) {
                            paint.setStyle(Paint.Style.STROKE);
                            canvas.drawLine(cx - size, cy, cx - gap, cy, paint);
                            canvas.drawLine(cx + gap, cy, cx + size, cy, paint);
                            canvas.drawLine(cx, cy + gap, cx, cy + size, paint);
                        } else if (StrVault.d(50999, new byte[]{26,25,-9,-55,-72,-53}).equalsIgnoreCase(currentCrosshairType)) {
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
            try {
                if (windowManager != null && windowManager.getDefaultDisplay() != null) {
                    windowManager.getDefaultDisplay().getRealMetrics(dm);
                } else {
                    dm = getResources().getDisplayMetrics();
                }
            } catch (Throwable ignored) {
                dm = getResources().getDisplayMetrics();
            }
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
            SharedPreferences fbPrefs = getSharedPreferences(StrVault.d(54582, new byte[]{-119,-51,76,-109,61,-49,-69,74,1,-92,100,-100,72,6,39,105,115,60}), Context.MODE_PRIVATE);
            floatBtnParams.gravity = Gravity.TOP | Gravity.START;
            floatBtnParams.x = fbPrefs.getInt(StrVault.d(58165, new byte[]{-27,125,-127,-17,-53,-99,32,-44,-32,-113,-105}), 40);
            floatBtnParams.y = fbPrefs.getInt(StrVault.d(3748, new byte[]{-34,3,-89,-116,9,-56,-62,64,-36,-122,-75}), 260);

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
                                getSharedPreferences(StrVault.d(7331, new byte[]{-36,85,5,-76,-95,21,72,85,-96,-116,34,103,6,-27,51,-61,-61,81}), Context.MODE_PRIVATE)
                                        .edit().putBoolean(StrVault.d(10914, new byte[]{94,-128,11,62,-53,-93,-8,9,-53,41,-14,13,-110,67,-97,109,-42}), false).apply();
                                if (isStretchedActive) {
                                    resetResolution();
                                }
                                removeFloatingButton();
                                Toast.makeText(Il0O.this, StrVault.d(29133, new byte[]{-24,108,65,-66,-84,87,55,-46,-68,-25,-45,4,17,87,17,-102,-73,-6,45,-48,107,-106,-36,45,46,123,57,47,108,-37,-28,106,25,99,69,-84,-101,116,-77,-26,-48,54}), Toast.LENGTH_SHORT).show();
                                return true;
                            }
                            if (moved) {
                                getSharedPreferences(StrVault.d(14497, new byte[]{122,100,-78,81,116,-30,-93,-6,34,57,-16,12,-53,-110,-48,24,69,113}), Context.MODE_PRIVATE)
                                        .edit()
                                        .putInt(StrVault.d(18080, new byte[]{-9,-126,119,121,4,-110,70,38,40,-100,60}), floatBtnParams.x)
                                        .putInt(StrVault.d(21663, new byte[]{107,-54,-20,41,-22,-99,-90,-25,-67,82,-18}), floatBtnParams.y)
                                        .apply();
                            } else {
                                SharedPreferences prefs = getSharedPreferences(StrVault.d(25246, new byte[]{-58,-28,-33,-87,67,66,67,99,-46,-56,-98,59,5,-42,-74,-118,-20,-59}), Context.MODE_PRIVATE);
                                String ratio = prefs.getString(StrVault.d(28829, new byte[]{-13,-84,5,66,65,-82,38,86,-72,1,-18,-66,-127}), StrVault.d(32412, new byte[]{75,-33,-90}));
                                if (displayChangePending) return true;
                                isStretchedActive = DisplayStretchGuard.isStretchMarkedActive(Il0O.this);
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
        if (isStretchedActive || DisplayStretchGuard.isStretchMarkedActive(this)) {
            isStretchedActive = false;
            TeleportEngine.resetResolutionToNative();
        }
        super.onDestroy();
        notifSyncListener = null;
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
