package com.teleport.so2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Shared visual language for the Teleport PRO splash screen, auth screen and
 * in-app cyber accents: deep space navy, neon cyan/blue glow and a lightning
 * bolt emblem inside a segmented telemetry ring.
 */
public final class CyberBrand {
    public static final int CYAN = Color.parseColor("#22D3EE");
    public static final int CYAN_SOFT = Color.parseColor("#67E8F9");
    public static final int BLUE = Color.parseColor("#3B82F6");
    public static final int ICE = Color.parseColor("#E6FAFF");
    public static final int DEEP = Color.parseColor("#030711");
    public static final int PANEL = Color.parseColor("#081426");

    private CyberBrand() {}

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(color), Color.green(color), Color.blue(color));
    }

    public static void drawEmblem(Canvas canvas, float cx, float cy, float radius,
                                  float ringAngleDeg, float pulse, float alphaMul) {
        if (canvas == null || radius <= 0f) return;
        float am = Math.max(0f, Math.min(1f, alphaMul));
        if (am <= 0.001f) return;

        // Soft outer energy halo.
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(cx, cy, radius * 1.58f,
                new int[]{
                        withAlpha(CYAN, (int) (118 * am)),
                        withAlpha(BLUE, (int) (48 * am)),
                        Color.TRANSPARENT
                },
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius * 1.58f, glow);

        // Outer telemetry ticks.
        Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeWidth(Math.max(1.4f, radius * 0.020f));
        tick.setColor(withAlpha(CYAN_SOFT, (int) (115 * am)));
        for (int i = 0; i < 48; i++) {
            double ang = Math.toRadians(i * 7.5);
            float r1 = radius * 0.885f;
            float r2 = radius * ((i % 4 == 0) ? 0.975f : 0.93f);
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            canvas.drawLine(cx + cos * r1, cy + sin * r1, cx + cos * r2, cy + sin * r2, tick);
        }

        // Rotating segmented ring arcs.
        RectF arcBounds = new RectF(cx - radius * 0.82f, cy - radius * 0.82f,
                cx + radius * 0.82f, cy + radius * 0.82f);
        Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(Math.max(2.2f, radius * 0.055f));
        arc.setColor(withAlpha(CYAN, (int) (215 * am)));
        canvas.drawArc(arcBounds, ringAngleDeg, 84f, false, arc);
        canvas.drawArc(arcBounds, ringAngleDeg + 120f, 84f, false, arc);
        canvas.drawArc(arcBounds, ringAngleDeg + 240f, 84f, false, arc);

        Paint arcThin = new Paint(Paint.ANTI_ALIAS_FLAG);
        arcThin.setStyle(Paint.Style.STROKE);
        arcThin.setStrokeCap(Paint.Cap.ROUND);
        arcThin.setStrokeWidth(Math.max(1.2f, radius * 0.018f));
        arcThin.setColor(withAlpha(ICE, (int) (120 * am)));
        canvas.drawArc(arcBounds, ringAngleDeg + 24f, 34f, false, arcThin);
        canvas.drawArc(arcBounds, ringAngleDeg + 144f, 34f, false, arcThin);
        canvas.drawArc(arcBounds, ringAngleDeg + 264f, 34f, false, arcThin);

        // Inner calibration ring.
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Math.max(1.4f, radius * 0.028f));
        ring.setColor(withAlpha(CYAN_SOFT, (int) (130 * am)));
        canvas.drawCircle(cx, cy, radius * 0.63f, ring);

        // Hexagonal core plate.
        float hr = radius * 0.55f;
        Path hex = new Path();
        for (int i = 0; i < 6; i++) {
            double ang = Math.toRadians(60 * i - 90);
            float x = cx + (float) Math.cos(ang) * hr;
            float y = cy + (float) Math.sin(ang) * hr;
            if (i == 0) hex.moveTo(x, y); else hex.lineTo(x, y);
        }
        hex.close();
        Paint hexFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        hexFill.setShader(new LinearGradient(cx, cy - hr, cx, cy + hr,
                new int[]{
                        withAlpha(Color.parseColor("#0D304D"), (int) (238 * am)),
                        withAlpha(Color.parseColor("#051220"), (int) (246 * am))
                }, null, Shader.TileMode.CLAMP));
        canvas.drawPath(hex, hexFill);
        Paint hexStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        hexStroke.setStyle(Paint.Style.STROKE);
        hexStroke.setStrokeWidth(Math.max(1.4f, radius * 0.03f));
        hexStroke.setColor(withAlpha(CYAN, (int) (195 * am)));
        canvas.drawPath(hex, hexStroke);

        // Lightning bolt glyph.
        float s = radius;
        Path bolt = new Path();
        bolt.moveTo(cx + 0.12f * s, cy - 0.39f * s);
        bolt.lineTo(cx - 0.25f * s, cy + 0.04f * s);
        bolt.lineTo(cx - 0.02f * s, cy + 0.04f * s);
        bolt.lineTo(cx - 0.12f * s, cy + 0.41f * s);
        bolt.lineTo(cx + 0.27f * s, cy - 0.06f * s);
        bolt.lineTo(cx + 0.03f * s, cy - 0.06f * s);
        bolt.close();
        Paint boltGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        boltGlow.setStyle(Paint.Style.STROKE);
        boltGlow.setStrokeJoin(Paint.Join.ROUND);
        boltGlow.setStrokeWidth(Math.max(4f, radius * 0.085f));
        boltGlow.setColor(withAlpha(CYAN, (int) (105 * am)));
        canvas.drawPath(bolt, boltGlow);
        Paint boltFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        boltFill.setShader(new LinearGradient(cx - 0.2f * s, cy - 0.42f * s,
                cx + 0.22f * s, cy + 0.42f * s,
                new int[]{
                        withAlpha(ICE, (int) (255 * am)),
                        withAlpha(CYAN_SOFT, (int) (255 * am)),
                        withAlpha(CYAN, (int) (255 * am))
                }, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(bolt, boltFill);

        // Pulsing outer glint.
        Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
        glint.setStyle(Paint.Style.STROKE);
        glint.setStrokeWidth(Math.max(1f, radius * 0.014f));
        glint.setColor(withAlpha(ICE, (int) ((0.28f + 0.34f * pulse) * 112 * am)));
        canvas.drawCircle(cx, cy, radius * (0.995f + 0.035f * pulse), glint);
    }
}
