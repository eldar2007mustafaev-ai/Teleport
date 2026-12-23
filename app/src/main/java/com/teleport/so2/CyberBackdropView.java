package com.teleport.so2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Transparent tech backdrop overlay: neon corner glows, fine grid and
 * diagonal light streaks. Sits above the animated theme background and below
 * all content, adding a cohesive sci-fi HUD layer without extra allocations.
 */
public class CyberBackdropView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float density = 3f;

    public CyberBackdropView(Context context) {
        super(context);
        init();
    }

    public CyberBackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        // Top-left cyan energy bloom.
        paint.setShader(new RadialGradient(w * 0.10f, h * 0.08f, Math.max(w, h) * 0.55f,
                new int[]{
                        Color.argb(46, 34, 211, 238),
                        Color.argb(16, 59, 130, 246),
                        Color.TRANSPARENT
                }, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, paint);

        // Bottom-right blue counter glow.
        paint.setShader(new RadialGradient(w * 0.96f, h * 0.92f, Math.max(w, h) * 0.56f,
                new int[]{
                        Color.argb(42, 59, 130, 246),
                        Color.argb(14, 34, 211, 238),
                        Color.TRANSPARENT
                }, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, paint);

        // Fine blueprint grid.
        float step = Math.max(28f, 42f * density);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Math.max(1f, 0.6f * density));
        linePaint.setColor(Color.argb(13, 103, 232, 249));
        for (float x = step * 0.5f; x < w; x += step) {
            canvas.drawLine(x, 0f, x, h, linePaint);
        }
        for (float y = step * 0.5f; y < h; y += step) {
            canvas.drawLine(0f, y, w, y, linePaint);
        }

        // Sparse bright cross nodes at major grid intersections.
        linePaint.setStrokeWidth(Math.max(1.2f, 0.9f * density));
        linePaint.setColor(Color.argb(30, 103, 232, 249));
        float major = step * 4f;
        for (float x = step * 0.5f; x < w; x += major) {
            for (float y = step * 0.5f; y < h; y += major) {
                canvas.drawLine(x - 5f * density, y, x + 5f * density, y, linePaint);
                canvas.drawLine(x, y - 5f * density, x, y + 5f * density, linePaint);
            }
        }

        // Sweeping diagonal light streak.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f * density);
        paint.setShader(new LinearGradient(0f, h * 0.12f, w, h * 0.34f,
                new int[]{
                        Color.TRANSPARENT,
                        Color.argb(34, 103, 232, 249),
                        Color.TRANSPARENT
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawLine(-w * 0.05f, h * 0.14f, w * 1.05f, h * 0.33f, paint);

        // Soft top and bottom neon hairlines for HUD framing.
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0f, 0f, w, 0f,
                new int[]{
                        Color.TRANSPARENT,
                        Color.argb(85, 34, 211, 238),
                        Color.argb(40, 59, 130, 246),
                        Color.TRANSPARENT
                }, new float[]{0f, 0.28f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, Math.max(1.5f, 1.2f * density), paint);
    }
}
