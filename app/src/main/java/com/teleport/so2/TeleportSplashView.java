package com.teleport.so2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Full-screen boot splash for Teleport PRO.
 *
 * Visual language: deep navy tech background, neon cyan glow, segmented
 * telemetry ring with lightning emblem, TELEPORT PRO branding, animated
 * progress bar with percentage, sequential boot checklist and PRO/DARE
 * footer credits. Uses a two-column layout on wide/landscape screens.
 */
public class TeleportSplashView extends View {
    private static final long MIN_VISIBLE_MS = 2300L;
    private static final String[] STAGE_LABELS = new String[]{
            "Инициализация Teleport Engine...",
            "Проверка Shizuku [ВЫКЛ]",
            "Адаптация профилей наводки и бустера...",
            "Синхронизация с сервером..."
    };
    private static final float[] STAGE_TARGETS = new float[]{10f, 36f, 66f, 90f, 100f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF barRect = new RectF();
    private final RectF barFillRect = new RectF();
    private final RectF errRect = new RectF();

    private float density = 3f;
    private Shader bgShader;
    private Shader glowShader;
    private int cachedW = 0;
    private int cachedH = 0;

    private int stage = 0; // 0..3 boot stages, 4 = complete
    private int overrideStage = -1;
    private String stageOverride = null;
    private float progress = 0f;
    private float ringAngle = -90f;
    private float pulse = 0f;
    private float timeSec = 0f;
    private float shimmer = 0f;

    private boolean errorShown = false;
    private String errorText = "";
    private boolean completeRequested = false;
    private boolean completeDispatched = false;
    private Runnable completeCallback = null;

    private long startedAtMs = 0L;
    private long lastTickMs = 0L;
    private boolean ticking = false;
    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!ticking) return;
            tick();
            if (ticking && isAttachedToWindow()) {
                postOnAnimation(this);
            }
        }
    };

    public TeleportSplashView(Context context) {
        super(context);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        setContentDescription("Загрузка Teleport PRO");
        setBackgroundColor(CyberBrand.DEEP);
        startedAtMs = SystemClock.uptimeMillis();
        lastTickMs = startedAtMs;
    }

    public void setStage(int newStage, String overrideLabel) {
        if (errorShown) return;
        int maxStage = STAGE_LABELS.length;
        int clamped = Math.max(0, Math.min(maxStage, newStage));
        if (clamped > stage) stage = clamped;
        if (overrideLabel != null && !overrideLabel.isEmpty() && clamped < maxStage) {
            stageOverride = overrideLabel;
            overrideStage = clamped;
        }
        invalidate();
    }

    public void showError(String message) {
        errorShown = true;
        errorText = message == null ? "" : message;
        invalidate();
    }

    public boolean isErrorShown() {
        return errorShown;
    }

    public void complete(Runnable onReady) {
        completeRequested = true;
        completeCallback = onReady;
        if (stage < STAGE_LABELS.length) stage = STAGE_LABELS.length;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (startedAtMs <= 0L) startedAtMs = SystemClock.uptimeMillis();
        lastTickMs = SystemClock.uptimeMillis();
        startTicking();
    }

    @Override
    protected void onDetachedFromWindow() {
        ticking = false;
        removeCallbacks(tickRunnable);
        super.onDetachedFromWindow();
    }

    private void startTicking() {
        if (ticking) return;
        ticking = true;
        lastTickMs = SystemClock.uptimeMillis();
        postOnAnimation(tickRunnable);
    }

    private void tick() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, Math.max(0f, (now - lastTickMs) / 1000f));
        lastTickMs = now;
        timeSec += dt;
        ringAngle += dt * 42f;
        if (ringAngle > 360f) ringAngle -= 360f;
        pulse = (float) (0.5f + 0.5f * Math.sin(timeSec * 1.9f));
        shimmer = (shimmer + dt * 0.42f) % 1f;

        if (!errorShown) {
            if (completeRequested) {
                progress = Math.min(100f, progress + dt * 105f);
                if (progress >= 100f && !completeDispatched && now - startedAtMs >= MIN_VISIBLE_MS) {
                    progress = 100f;
                    completeDispatched = true;
                    final Runnable cb = completeCallback;
                    completeCallback = null;
                    if (cb != null) post(cb);
                }
            } else {
                float goal = STAGE_TARGETS[Math.max(0, Math.min(STAGE_TARGETS.length - 1, stage))];
                float ease = Math.min(1f, dt * 2.9f);
                progress += (goal - progress) * ease;
                if (goal - progress < 0.04f) progress = goal;
            }
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cachedW = w;
        cachedH = h;
        if (w <= 0 || h <= 0) return;
        bgShader = new LinearGradient(0f, 0f, w, h,
                new int[]{
                        Color.parseColor("#02050D"),
                        Color.parseColor("#061326"),
                        Color.parseColor("#071B33"),
                        Color.parseColor("#030812")
                }, new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(w * 0.5f, h * 0.30f, Math.max(w, h) * 0.60f,
                new int[]{
                        Color.argb(70, 34, 211, 238),
                        Color.argb(34, 37, 99, 235),
                        Color.TRANSPARENT
                }, new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        if (w != cachedW || h != cachedH) {
            onSizeChanged((int) w, (int) h, cachedW, cachedH);
        }
        final float dp = density;
        final float cx = w * 0.5f;
        final float hDp = h / dp;
        final boolean landscape = w > h * 1.15f;

        // ---- Layout metrics -------------------------------------------------
        final float emblemCx, emblemCy, emblemR, brandCx;
        final float titleY, subY, tagY, titleSize;
        float barTop;
        final float barLeft, barW, barH;
        final float listTop, rowStep;
        final float statusSize, pctSize, itemSize;
        final float foot1Y, foot2Y, footSize;

        if (landscape) {
            emblemCx = w * 0.27f;
            emblemCy = h * 0.34f;
            emblemR = Math.min(w * 0.095f, h * 0.15f);
            brandCx = emblemCx;
            titleSize = Math.min(w * 0.048f, 34f * dp);
            titleY = emblemCy + emblemR * 1.58f + 12f * dp;
            subY = titleY + 21f * dp;
            tagY = subY + 16f * dp;
            float rightCx = w * 0.72f;
            barW = Math.min(w * 0.46f, 380f * dp);
            barLeft = rightCx - barW * 0.5f;
            barH = 6f * dp;
            barTop = h * 0.44f;
            listTop = barTop + barH + 20f * dp;
            rowStep = Math.max(13f * dp, Math.min(19f * dp, h * 0.047f));
            statusSize = 10.5f * dp;
            pctSize = 13.5f * dp;
            itemSize = 9.6f * dp;
            foot1Y = h - 24f * dp;
            foot2Y = h - 10f * dp;
            footSize = 8.2f * dp;
        } else {
            float compact = hDp < 620f ? Math.max(0.78f, hDp / 620f) : 1f;
            emblemCx = cx;
            emblemCy = h * (compact < 1f ? 0.255f : 0.295f);
            emblemR = Math.min(w * 0.172f, h * (compact < 1f ? 0.072f : 0.082f));
            brandCx = cx;
            titleSize = Math.min(w * 0.118f, 46f * dp);
            titleY = emblemCy + emblemR * 1.58f + 30f * dp * compact;
            subY = titleY + 30f * dp * compact;
            tagY = subY + 23f * dp * compact;
            barW = Math.min(w - 64f * dp, 356f * dp);
            barLeft = cx - barW * 0.5f;
            barH = 7f * dp;
            barTop = Math.max(tagY + 58f * dp * compact, h * (compact < 1f ? 0.56f : 0.605f));
            if (barTop > h * 0.70f) barTop = h * 0.64f;
            listTop = barTop + barH + (compact < 1f ? 26f : 31f) * dp * compact;
            rowStep = 21f * dp * Math.max(0.82f, compact);
            statusSize = 11.5f * dp * Math.max(0.90f, compact);
            pctSize = 15f * dp * Math.max(0.90f, compact);
            itemSize = 10.4f * dp * Math.max(0.88f, compact);
            foot1Y = h - 47f * dp;
            foot2Y = h - 27f * dp;
            footSize = 9.2f * dp;
        }

        // ---- 1. Deep navy gradient base + central cyan bloom ----------------
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(bgShader);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(glowShader);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        // Fine blueprint grid.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 0.55f * dp));
        paint.setColor(Color.argb(12, 103, 232, 249));
        float gridStep = 40f * dp;
        for (float x = cx % gridStep; x < w; x += gridStep) {
            canvas.drawLine(x, 0f, x, h, paint);
        }
        for (float y = 0f; y < h; y += gridStep) {
            canvas.drawLine(0f, y, w, y, paint);
        }

        // Floating telemetry particles.
        paint.setStyle(Paint.Style.FILL);
        int particleCount = landscape ? 18 : 26;
        for (int i = 0; i < particleCount; i++) {
            float seed = i * 12.9898f;
            float px = ((float) Math.sin(seed) * 0.5f + 0.5f) * w;
            float drift = (timeSec * (0.006f + (i % 5) * 0.0022f) + i * 0.137f) % 1f;
            float py = (1f - drift) * h;
            float twinkle = 0.25f + 0.55f * (float) Math.abs(Math.sin(timeSec * (0.7f + (i % 4) * 0.23f) + i));
            float size = (1.1f + (i % 3) * 0.65f) * dp;
            paint.setColor(Color.argb((int) (72 * twinkle), 103, 232, 249));
            canvas.drawCircle(px, py, size, paint);
        }

        // Subtle horizontal scan glow behind the emblem.
        paint.setShader(new LinearGradient(0f, emblemCy - 1.2f * dp, 0f, emblemCy + 1.2f * dp,
                new int[]{Color.TRANSPARENT, Color.argb(48, 103, 232, 249), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, emblemCy - 2.2f * dp, w, emblemCy + 2.2f * dp, paint);
        paint.setShader(null);

        // ---- 2. Hero emblem --------------------------------------------------
        CyberBrand.drawEmblem(canvas, emblemCx, emblemCy, emblemR, ringAngle, pulse, 1f);

        // ---- 3. Brand title: TELEPORT PRO (white + cyan) --------------------
        Typeface titleTf = Typeface.create("sans-serif-condensed", Typeface.BOLD);
        textPaint.setTypeface(titleTf);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setLetterSpacing(0.13f);
        textPaint.setTextSize(titleSize);
        String partA = "TELEPORT ";
        String partB = "PRO";
        float wA = textPaint.measureText(partA);
        float wB = textPaint.measureText(partB);
        float totalW = wA + wB;
        float titleStartX = brandCx - totalW * 0.5f;
        textPaint.setColor(Color.WHITE);
        canvas.drawText(partA, titleStartX, titleY, textPaint);
        textPaint.setColor(CyberBrand.CYAN);
        canvas.drawText(partB, titleStartX + wA, titleY, textPaint);

        // ---- 4. Subtitles ----------------------------------------------------
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        textPaint.setLetterSpacing(0.34f);
        textPaint.setTextSize((landscape ? 11.4f : 13f) * dp);
        textPaint.setColor(CyberBrand.CYAN_SOFT);
        canvas.drawText("TELEPORT ENGINE", brandCx, subY, textPaint);

        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        textPaint.setLetterSpacing(0.11f);
        textPaint.setTextSize((landscape ? 8.4f : 9.6f) * dp);
        textPaint.setColor(Color.parseColor("#8FA9C7"));
        canvas.drawText("MOBILE GAMING UTILITY  •  OPTIMIZER", brandCx, tagY, textPaint);

        // ---- 5. Progress block -----------------------------------------------
        barRect.set(barLeft, barTop, barLeft + barW, barTop + barH);
        float radius = barH * 0.5f;

        String currentStatus;
        if (errorShown) {
            currentStatus = "Ошибка запуска";
        } else if (completeRequested || stage >= STAGE_LABELS.length) {
            currentStatus = "Готово. Запуск Teleport PRO";
        } else if (stage == overrideStage && stageOverride != null) {
            currentStatus = stageOverride;
        } else {
            currentStatus = STAGE_LABELS[Math.max(0, Math.min(STAGE_LABELS.length - 1, stage))];
        }

        String pctStr = Math.round(progress) + "%";
        textPaint.setTextSize(pctSize);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        float pctW = textPaint.measureText(pctStr);
        float statusY = barTop - 12f * dp;

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setLetterSpacing(0.02f);
        textPaint.setTextSize(statusSize);
        textPaint.setColor(errorShown ? Color.parseColor("#FCA5A5") : Color.parseColor("#D9F4FF"));
        drawEllipsized(canvas, currentStatus, barLeft, statusY, barW - pctW - 12f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setTextSize(pctSize);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        textPaint.setColor(errorShown ? Color.parseColor("#FCA5A5") : CyberBrand.CYAN);
        canvas.drawText(pctStr, barLeft + barW, statusY, textPaint);

        // Track.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(155, 8, 23, 40));
        canvas.drawRoundRect(barRect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1f * dp));
        paint.setColor(Color.argb(95, 34, 130, 170));
        canvas.drawRoundRect(barRect, radius, radius, paint);

        // Filled portion with cyan-to-blue gradient and clipped shimmer.
        float pct = Math.max(0f, Math.min(100f, progress)) / 100f;
        if (pct > 0.001f) {
            float fillRight = barLeft + barW * pct;
            barFillRect.set(barLeft, barTop, fillRight, barTop + barH);
            // Halo around the bar end.
            float endX = fillRight;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(endX, barTop + barH * 0.5f, 20f * dp,
                    new int[]{Color.argb(125, 34, 211, 238), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(endX, barTop + barH * 0.5f, 20f * dp, paint);
            paint.setShader(null);

            barPaint.setShader(new LinearGradient(barLeft, 0f, barLeft + barW, 0f,
                    new int[]{
                            Color.parseColor("#22D3EE"),
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#3B82F6")
                    }, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(barFillRect, radius, radius, Path.Direction.CW);
            canvas.clipPath(clipPath);
            canvas.drawRect(barFillRect, barPaint);
            // Moving shimmer beam.
            float beamX = barLeft - 48f * dp + (barW + 96f * dp) * shimmer;
            paint.setShader(new LinearGradient(beamX - 34f * dp, 0f, beamX + 34f * dp, 0f,
                    new int[]{Color.TRANSPARENT, Color.argb(135, 255, 255, 255), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(barFillRect, paint);
            canvas.restore();
            paint.setShader(null);
        }

        // ---- 6. Sequential boot checklist / error panel ----------------------
        if (errorShown) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            float errTop = listTop - 8f * dp;
            float errBottom = Math.min(h - 64f * dp, errTop + 76f * dp);
            errRect.set(barLeft, errTop, barLeft + barW, errBottom);
            paint.setColor(Color.argb(150, 60, 12, 20));
            canvas.drawRoundRect(errRect, 14f * dp, 14f * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * dp);
            paint.setColor(Color.argb(140, 248, 113, 113));
            canvas.drawRoundRect(errRect, 14f * dp, 14f * dp, paint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            textPaint.setLetterSpacing(0.01f);
            textPaint.setTextSize(Math.max(9f, 10.5f * dp * (landscape ? 0.9f : 1f)));
            textPaint.setColor(Color.parseColor("#FECACA"));
            drawMultiline(canvas, errorText, barLeft + 14f * dp, errTop + 20f * dp, barW - 28f * dp, 15f * dp, 3);
        } else {
            float dotX = barLeft + 5.5f * dp;
            float textX = barLeft + 21f * dp;
            for (int i = 0; i < STAGE_LABELS.length; i++) {
                float rowY = listTop + i * rowStep;
                boolean done = i < stage;
                boolean active = i == stage && stage < STAGE_LABELS.length;
                String label = (i == overrideStage && stageOverride != null) ? stageOverride : STAGE_LABELS[i];

                // Status indicator.
                float dotY = rowY - 3.6f * dp;
                if (done) {
                    linePaint.setStyle(Paint.Style.STROKE);
                    linePaint.setStrokeCap(Paint.Cap.ROUND);
                    linePaint.setStrokeWidth(1.5f * dp);
                    linePaint.setColor(CyberBrand.CYAN_SOFT);
                    canvas.drawLine(dotX - 3.2f * dp, dotY, dotX - 0.6f * dp, dotY + 2.8f * dp, linePaint);
                    canvas.drawLine(dotX - 0.6f * dp, dotY + 2.8f * dp, dotX + 4.0f * dp, dotY - 3.0f * dp, linePaint);
                } else if (active) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb((int) (70 + 60 * pulse), 34, 211, 238));
                    canvas.drawCircle(dotX, dotY, 5.6f * dp, paint);
                    paint.setColor(CyberBrand.CYAN_SOFT);
                    canvas.drawCircle(dotX, dotY, 2.4f * dp, paint);
                } else {
                    linePaint.setStyle(Paint.Style.STROKE);
                    linePaint.setStrokeWidth(1.2f * dp);
                    linePaint.setColor(Color.argb(95, 110, 145, 175));
                    canvas.drawCircle(dotX, dotY, 3.1f * dp, linePaint);
                }

                textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setTypeface(Typeface.create("sans-serif", active ? Typeface.BOLD : Typeface.NORMAL));
                textPaint.setLetterSpacing(0.02f);
                textPaint.setTextSize(itemSize * (active ? 1.06f : 1f));
                if (active) textPaint.setColor(CyberBrand.ICE);
                else if (done) textPaint.setColor(Color.parseColor("#7DD3FC"));
                else textPaint.setColor(Color.parseColor("#557290"));
                drawEllipsized(canvas, label, textX, rowY, barLeft + barW - textX, textPaint);
            }
        }

        // ---- 7. Footer credits ------------------------------------------------
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        textPaint.setLetterSpacing(0.14f);
        textPaint.setTextSize(footSize);
        String left = "ВЕРСИЯ PRO  •  РАЗРАБОТКА: ";
        String madeBy = "DARE";
        float lw = textPaint.measureText(left);
        float dw = textPaint.measureText(madeBy);
        float fx = cx - (lw + dw) * 0.5f;
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.parseColor("#6C88A7"));
        canvas.drawText(left, fx, foot1Y, textPaint);
        textPaint.setColor(CyberBrand.CYAN_SOFT);
        canvas.drawText(madeBy, fx + lw, foot1Y, textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        textPaint.setLetterSpacing(0.20f);
        textPaint.setTextSize(footSize * 0.93f);
        textPaint.setColor(Color.parseColor("#526B87"));
        canvas.drawText("POWERED BY TELEPORT ENGINE", cx, foot2Y, textPaint);
    }

    private void drawEllipsized(Canvas canvas, String text, float x, float baseline, float maxWidth, Paint paint) {
        if (text == null) return;
        if (maxWidth <= 0f) return;
        String out = text;
        if (paint.measureText(out) > maxWidth) {
            int len = out.length();
            float ellipsisW = paint.measureText("…");
            while (len > 1 && paint.measureText(out, 0, len) + ellipsisW > maxWidth) {
                len--;
            }
            out = out.substring(0, Math.max(1, len)) + "…";
        }
        canvas.drawText(out, x, baseline, paint);
    }

    private void drawMultiline(Canvas canvas, String text, float x, float baseline, float maxWidth, float lineH, int maxLines) {
        if (text == null || text.isEmpty()) return;
        String normalized = text.replace('\n', ' ').trim();
        int start = 0;
        int line = 0;
        float y = baseline;
        while (start < normalized.length() && line < maxLines) {
            int end = normalized.length();
            boolean truncated = false;
            while (end > start && textPaint.measureText(normalized, start, end) > maxWidth) {
                end--;
                truncated = true;
            }
            if (end <= start) break;
            String part = normalized.substring(start, end).trim();
            if (line == maxLines - 1 && (end < normalized.length() || truncated)) {
                while (part.length() > 1 && textPaint.measureText(part + "…") > maxWidth) {
                    part = part.substring(0, part.length() - 1);
                }
                part = part + "…";
            }
            canvas.drawText(part, x, y, textPaint);
            start = end;
            while (start < normalized.length() && normalized.charAt(start) == ' ') start++;
            line++;
            y += lineH;
        }
    }
}
