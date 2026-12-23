package com.teleport.so2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

public class CyberBackdropView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path gridPath = new Path();
    private final Path crossPath = new Path();
    private Shader topGlow, botGlow, diagStreak, topLine;
    private float density = 3f;
    private int cachedW = 0, cachedH = 0;

    public CyberBackdropView(Context context) { super(context); init(); }
    public CyberBackdropView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
    }

    private void rebuildCache(int iw, int ih) {
        cachedW = iw; cachedH = ih;
        float w = iw, h = ih, m = Math.max(w, h);
        topGlow = new RadialGradient(w * 0.10f, h * 0.08f, m * 0.55f,
                new int[]{Color.argb(46, 34, 211, 238), Color.argb(16, 59, 130, 246), Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        botGlow = new RadialGradient(w * 0.96f, h * 0.92f, m * 0.56f,
                new int[]{Color.argb(42, 59, 130, 246), Color.argb(14, 34, 211, 238), Color.TRANSPARENT},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
        diagStreak = new LinearGradient(0f, h * 0.12f, w, h * 0.34f,
                new int[]{Color.TRANSPARENT, Color.argb(34, 103, 232, 249), Color.TRANSPARENT},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        topLine = new LinearGradient(0f, 0f, w, 0f,
                new int[]{Color.TRANSPARENT, Color.argb(85, 34, 211, 238), Color.argb(40, 59, 130, 246), Color.TRANSPARENT},
                new float[]{0f, 0.28f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        gridPath.reset(); crossPath.reset();
        float step = Math.max(28f, 42f * density);
        for (float x = step * 0.5f; x < w; x += step) { gridPath.moveTo(x, 0f); gridPath.lineTo(x, h); }
        for (float y = step * 0.5f; y < h; y += step) { gridPath.moveTo(0f, y); gridPath.lineTo(w, y); }
        float major = step * 4f, arm = 5f * density;
        for (float x = step * 0.5f; x < w; x += major) {
            for (float y = step * 0.5f; y < h; y += major) {
                crossPath.moveTo(x - arm, y); crossPath.lineTo(x + arm, y);
                crossPath.moveTo(x, y - arm); crossPath.lineTo(x, y + arm);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int iw = getWidth(), ih = getHeight();
        if (iw <= 0 || ih <= 0) return;
        if (iw != cachedW || ih != cachedH) rebuildCache(iw, ih);
        float w = iw, h = ih;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(topGlow); canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(botGlow); canvas.drawRect(0f, 0f, w, h, paint);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Math.max(1f, 0.6f * density));
        linePaint.setColor(Color.argb(13, 103, 232, 249));
        canvas.drawPath(gridPath, linePaint);
        linePaint.setStrokeWidth(Math.max(1.2f, 0.9f * density));
        linePaint.setColor(Color.argb(30, 103, 232, 249));
        canvas.drawPath(crossPath, linePaint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f * density);
        paint.setShader(diagStreak);
        canvas.drawLine(-w * 0.05f, h * 0.14f, w * 1.05f, h * 0.33f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(topLine);
        canvas.drawRect(0f, 0f, w, Math.max(1.5f, 1.2f * density), paint);
    }
}
