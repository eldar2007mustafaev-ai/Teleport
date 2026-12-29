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

    // v373: удалён весь мёртвый легаси-кластер оверлея (crosshairView, floatingBtnView,
    // trashDropView, CyberTrashView, displayChange*, applyResolutionRatio и т.д.) —
    // эти view НИКОГДА не создавались в этом классе, все методы работали с null.
    // Живой оверлей (crosshair, float-кнопка, stretch) целиком находится в AndroidBridge.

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

        final SharedPreferences prefs = getSharedPreferences(StrVault.d(53015, new byte[]{-31,0,-47,47,87,-27,-9,64,77,-102,116,72,18,-115,88,79,66,-33}), Context.MODE_PRIVATE);
        int nativeShort = Math.min(dm.widthPixels, dm.heightPixels);
        int nativeLong = Math.max(dm.widthPixels, dm.heightPixels);
        if ((float) nativeLong / Math.max(1, nativeShort) > 1.85f || !prefs.contains(StrVault.d(56598, new byte[]{99,-65,-79,-17,-5,-80,-1,-13,12,-37,-65,-2,-125,37,105}))) {
            prefs.edit()
                    .putInt(StrVault.d(60181, new byte[]{115,105,-117,26,-27,90,53,15,-65,108,126,20,95,-3,59}), nativeShort)
                    .putInt(StrVault.d(5764, new byte[]{101,-35,30,-106,-73,63,-17,-60,103,124,-119,-81,94,-90}), nativeLong)
                    .apply();
        }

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
                if (!StrVault.d(41983, new byte[]{-125,70}).equals(guardReason) || !O0Il.isLoaded() || ((O0Il.m23() & 0x177) != 0x177)) {
                    guardReason = NativeGuard.enforceOrGetReason(Il0O.this);
                }
                if (!StrVault.d(27262, new byte[]{-91,23}).equals(guardReason) || !O0Il.isLoaded() || ((O0Il.m23() & 0x177) != 0x177)) {
                    final String finalReason = guardReason + ":0x" + Integer.toHexString(O0Il.isLoaded() ? O0Il.m23() : 0);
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
                try { Thread.sleep(150L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }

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
                        Throwable root = t;
                        for (int depth = 0; depth < 4 && root.getCause() != null && root.getCause() != root; depth++) {
                            root = root.getCause();
                        }
                        String topFrame = "";
                        try {
                            StackTraceElement[] st = root.getStackTrace();
                            if (st != null && st.length > 0 && st[0] != null) {
                                topFrame = " " + st[0].getClassName() + "." + st[0].getMethodName() + ":" + st[0].getLineNumber();
                            }
                        } catch (Throwable ignored) {}
                        String rootMsg = root.getMessage();
                        if (rootMsg == null || rootMsg.isEmpty()) rootMsg = t.getMessage();
                        final String errMsg = StrVault.d(48760, new byte[]{77,-9,21,-46,-50,-92,96,55,5,-63,49,-102,-27,-17,43})
                                + root.getClass().getSimpleName() + StrVault.d(52343, new byte[]{12,-41})
                                + (rootMsg == null ? "" : rootMsg) + topFrame;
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


    public void onNativeForceKick(final String reason) {
        runOnUiThread(() -> {
            if (nativeUi != null) {
                nativeUi.showAuthScreen(reason);
            }
        });
    }

    // v373: удалён evalJsFromNotification — публичное API, интерпретирующее
    // JS-подобные команды «из уведомления», не вызывалось ниоткуда (grep по
    // всему дереву). Атака-поверхность без пользы.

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

    public void toggleFloatingButton(boolean enable) { runOnUiThread(this::removeFloatingButton); }

    private void removeFloatingButton() {
        // no-op: floating overlay was removed; keep method for existing call sites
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

}
