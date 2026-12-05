package com.teleport.so2;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

/** Manual pixel-scale overlay. The setting is applied only after the user taps P. */
public final class PixelToggleService extends Service {
    private WindowManager wm;
    private TextView button;
    private WindowManager.LayoutParams lp;
    private TextView trashView;
    private WindowManager.LayoutParams trashLp;
    private boolean trashShown;
    private boolean applied;
    private int scale = 85;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) { stopSelf(); return START_NOT_STICKY; }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        if (intent != null) scale = intent.getIntExtra("pixel_scale", getSharedPreferences("teleport_pixel", MODE_PRIVATE).getInt("scale", 85));
        scale = Math.max(50, Math.min(95, scale));
        if (button == null) createButton();
        return START_NOT_STICKY;
    }

    private void createButton() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm == null) { stopSelf(); return; }
        float d = getResources().getDisplayMetrics().density;
        button = new TextView(this);
        button.setText("P"); button.setTextSize(17); button.setTextColor(Color.WHITE); button.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable(); bg.setShape(GradientDrawable.OVAL); bg.setColor(Color.rgb(38, 105, 190)); bg.setStroke((int)(2*d), Color.WHITE); button.setBackground(bg);
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams((int)(48*d),(int)(48*d),type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START; lp.x = (int)(24*d); lp.y = (int)(220*d);
        createTrashTarget(d, type);
        button.setOnTouchListener(new View.OnTouchListener() {
            int sx, sy; float tx, ty; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx=lp.x; sy=lp.y; tx=e.getRawX(); ty=e.getRawY(); moved=false; return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx=(int)(e.getRawX()-tx), dy=(int)(e.getRawY()-ty);
                        if (Math.abs(dx)>6 || Math.abs(dy)>6) {
                            moved=true;
                            showTrash(true);
                        }
                        lp.x=sx+dx; lp.y=sy+dy; try { wm.updateViewLayout(button,lp); } catch (Throwable ignored) {}
                        if (trashView != null) trashView.setBackground(trashBackground(isOverTrash(e.getRawX(), e.getRawY())));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        boolean remove = moved && isOverTrash(e.getRawX(), e.getRawY());
                        showTrash(false);
                        if (remove) {
                            Toast.makeText(PixelToggleService.this, "Плавающая кнопка удалена", Toast.LENGTH_SHORT).show();
                            stopSelf();
                        } else if (!moved) toggle();
                        return true;
                }
                return true;
            }
        });
        try { wm.addView(button, lp); } catch (Throwable t) { stopSelf(); }
    }

    private void createTrashTarget(float density, int overlayType) {
        trashView = new TextView(this);
        trashView.setText("🗑  УБРАТЬ КНОПКУ");
        trashView.setTextSize(13);
        trashView.setTextColor(Color.WHITE);
        trashView.setGravity(Gravity.CENTER);
        trashView.setBackground(trashBackground(false));
        trashLp = new WindowManager.LayoutParams(
                (int)(190*density), (int)(52*density), overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        trashLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        trashLp.y = (int)(42*density);
    }

    private GradientDrawable trashBackground(boolean hovered) {
        float d = getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(24*d);
        bg.setColor(hovered ? Color.rgb(190, 48, 65) : Color.rgb(48, 53, 65));
        bg.setStroke((int)(1.5*d), hovered ? Color.WHITE : Color.rgb(130, 140, 155));
        return bg;
    }

    private void showTrash(boolean show) {
        if (wm == null || trashView == null || trashLp == null) return;
        try {
            if (show && !trashShown) { wm.addView(trashView, trashLp); trashShown = true; }
            else if (!show && trashShown) { wm.removeView(trashView); trashShown = false; }
        } catch (Throwable ignored) {}
    }

    private boolean isOverTrash(float rawX, float rawY) {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        if (Build.VERSION.SDK_INT >= 17) wm.getDefaultDisplay().getRealMetrics(dm);
        else wm.getDefaultDisplay().getMetrics(dm);
        float d = getResources().getDisplayMetrics().density;
        return rawY >= dm.heightPixels - (180*d)
                && rawX >= dm.widthPixels/2f - (125*d)
                && rawX <= dm.widthPixels/2f + (125*d);
    }

    private void toggle() {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) { Toast.makeText(this,"Сессия Teleport недействительна",Toast.LENGTH_SHORT).show(); return; }
        if (!applied) {
            TeleportEngine.setPixelDownscaleFactor(scale);
            applied = true; button.setText("P✓");
            Toast.makeText(this,"Пиксели: "+scale+"%",Toast.LENGTH_SHORT).show();
        } else {
            TeleportEngine.resetResolutionToNative();
            applied = false; button.setText("P");
            Toast.makeText(this,"Исходное разрешение восстановлено",Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onDestroy() {
        showTrash(false);
        trashView = null;
        if (applied) { try { TeleportEngine.resetResolutionToNative(); } catch (Throwable ignored) {} }
        if (button != null && wm != null) { try { wm.removeView(button); } catch (Throwable ignored) {} }
        button = null; super.onDestroy();
    }
}
