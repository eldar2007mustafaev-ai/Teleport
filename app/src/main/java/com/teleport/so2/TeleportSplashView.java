package com.teleport.so2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * iOS 26 style boot splash for Teleport PRO: liquid dark wallpaper,
 * glass monogram, clean typography and a single progress card.
 */
public class TeleportSplashView extends View {
    private static final long MIN_VISIBLE_MS = 2300L;
    private static final String[] STAGE_LABELS = new String[]{
            "Подготовка движка…",
            "Проверка Shizuku…",
            "Загрузка профилей…",
            "Подключение к серверу…"
    };
    private static final float[] STAGE_TARGETS = new float[]{10f, 36f, 66f, 90f, 100f};
    private static final int ACCENT = Color.parseColor("#0A84FF");
    private static final int ACCENT_BRIGHT = Color.parseColor("#64D2FF");
    private static final int ACCENT_VIOLET = Color.parseColor("#5E5CE6");

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF barRect = new RectF();
    private final RectF barFillRect = new RectF();
    private final RectF errRect = new RectF();
    private final RectF emblemRect = new RectF();
    private final Matrix blobMatrix = new Matrix();

    private float density = 3f;
    private Typeface uiRegular = Typeface.SANS_SERIF;
    private Typeface uiBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    private Shader bgShader;
    private Shader blobShader1;
    private Shader blobShader2;
    private Shader blobShader3;
    private int cachedW = 0;
    private int cachedH = 0;

    private int stage = 0;
    private int overrideStage = -1;
    private String stageOverride = null;
    private float progress = 0f;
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
        setBackgroundColor(Color.parseColor("#05070D"));
        try {
            uiRegular = Typeface.createFromAsset(getContext().getAssets(), "fonts/so2_sans.ttf");
            try {
                uiBold = Typeface.createFromAsset(getContext().getAssets(), "fonts/so2_sans_bold.ttf");
            } catch (Throwable ignored) {
                uiBold = Typeface.create(uiRegular, Typeface.BOLD);
            }
        } catch (Throwable ignored) {}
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
        pulse = (float) (0.5f + 0.5f * Math.sin(timeSec * 1.8f));
        shimmer = (shimmer + dt * 0.38f) % 1f;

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
                        Color.parseColor("#05070D"),
                        Color.parseColor("#0A1326"),
                        Color.parseColor("#111F3D"),
                        Color.parseColor("#05070D")
                }, new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        float maxDim = Math.max(w, h);
        blobShader1 = new RadialGradient(0f, 0f, maxDim * 0.72f,
                new int[]{Color.argb(185, 10, 132, 255), Color.argb(70, 10, 132, 255), Color.TRANSPARENT},
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
        blobShader2 = new RadialGradient(0f, 0f, maxDim * 0.66f,
                new int[]{Color.argb(165, 94, 92, 230), Color.argb(60, 94, 92, 230), Color.TRANSPARENT},
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
        blobShader3 = new RadialGradient(0f, 0f, maxDim * 0.58f,
                new int[]{Color.argb(120, 100, 210, 255), Color.argb(40, 100, 210, 255), Color.TRANSPARENT},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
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

        // ---- Layout metrics ------------------------------------------------
        final float contentCx;
        final float emblemCy, emblemSize, titleY, subY, tagY, titleSize;
        final float barLeft, barW, barH, statusY, listTop, rowStep, itemSize, footY;
        float barTop;

        if (landscape) {
            contentCx = w * 0.5f;
            emblemCy = h * 0.29f;
            emblemSize = Math.min(w * 0.12f, h * 0.18f);
            titleSize = Math.min(w * 0.048f, 34f * dp);
            titleY = emblemCy + emblemSize * 0.5f + 34f * dp;
            subY = titleY + 22f * dp;
            tagY = subY + 17f * dp;
            barW = Math.min(w * 0.52f, 400f * dp);
            barLeft = contentCx - barW * 0.5f;
            barH = 6f * dp;
            barTop = Math.max(tagY + 26f * dp, h * 0.60f);
            statusY = barTop - 12f * dp;
            listTop = barTop + barH + 24f * dp;
            rowStep = Math.max(14f * dp, Math.min(20f * dp, h * 0.048f));
            itemSize = 10.4f * dp;
            footY = h - 22f * dp;
        } else {
            float compact = hDp < 640f ? Math.max(0.80f, hDp / 640f) : 1f;
            contentCx = cx;
            emblemCy = h * (compact < 1f ? 0.235f : 0.27f);
            emblemSize = Math.min(w * 0.25f, dp * (compact < 1f ? 88f : 100f));
            titleSize = Math.min(w * 0.105f, 38f * dp);
            titleY = emblemCy + emblemSize * 0.5f + 42f * dp * compact;
            subY = titleY + 23f * dp * compact;
            tagY = subY + 18f * dp * compact;
            barW = Math.min(w - 56f * dp, 356f * dp);
            barLeft = cx - barW * 0.5f;
            barH = 6f * dp;
            barTop = Math.max(tagY + 26f * dp * compact, h * (compact < 1f ? 0.58f : 0.61f));
            if (barTop > h * 0.70f) barTop = h * 0.65f;
            statusY = barTop - 12f * dp;
            listTop = barTop + barH + (compact < 1f ? 26f : 32f) * dp * compact;
            rowStep = 21f * dp * Math.max(0.84f, compact);
            itemSize = 10.8f * dp * Math.max(0.90f, compact);
            footY = h - 30f * dp;
        }

        // ---- 1. Liquid wallpaper background --------------------------------
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(bgShader);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        float t = timeSec * 0.24f;
        drawBlob(canvas, blobShader1, w * (0.20f + 0.10f * (float) Math.sin(t)), h * (0.18f + 0.05f * (float) Math.cos(t)), w, h);
        drawBlob(canvas, blobShader2, w * (0.86f - 0.09f * (float) Math.cos(t * 0.9f)), h * (0.62f + 0.06f * (float) Math.sin(t * 0.8f)), w, h);
        drawBlob(canvas, blobShader3, w * (0.28f + 0.12f * (float) Math.sin(t * 1.1f + 1.4f)), h * (0.88f + 0.04f * (float) Math.cos(t + 0.6f)), w, h);

        // Soft top highlight + bottom vignette for depth.
        paint.setShader(new LinearGradient(0f, 0f, 0f, h * 0.45f,
                new int[]{Color.argb(22, 255, 255, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h * 0.45f, paint);
        paint.setShader(new RadialGradient(cx, h * 0.44f, Math.max(w, h) * 0.78f,
                new int[]{Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(120, 0, 2, 8)},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        // ---- 2. Glass monogram ---------------------------------------------
        float es = emblemSize * (1f + 0.018f * pulse);
        emblemRect.set(contentCx - es * 0.5f, emblemCy - es * 0.5f, contentCx + es * 0.5f, emblemCy + es * 0.5f);
        float er = es * 0.29f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(contentCx, emblemCy, es * 1.05f,
                new int[]{Color.argb((int) (92 + 26 * pulse), 100, 210, 255), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        canvas.drawCircle(contentCx, emblemCy, es * 1.05f, paint);
        paint.setShader(new LinearGradient(emblemRect.left, emblemRect.top, emblemRect.right, emblemRect.bottom,
                new int[]{Color.parseColor("#1B8DFF"), Color.parseColor("#0A6BE8"), Color.parseColor("#5E5CE6")},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(emblemRect, er, er, paint);
        paint.setShader(new LinearGradient(0f, emblemRect.top, 0f, emblemRect.top + es * 0.5f,
                new int[]{Color.argb(110, 255, 255, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(emblemRect, er, er, Path.Direction.CW);
        canvas.clipPath(clipPath);
        canvas.drawRect(emblemRect.left, emblemRect.top, emblemRect.right, emblemRect.top + es * 0.5f, paint);
        canvas.restore();
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1.1f * dp));
        paint.setColor(Color.argb(118, 255, 255, 255));
        RectF insetRect = new RectF(emblemRect.left + dp, emblemRect.top + dp, emblemRect.right - dp, emblemRect.bottom - dp);
        canvas.drawRoundRect(insetRect, er - dp, er - dp, paint);
        paint.setStyle(Paint.Style.FILL);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(uiBold);
        textPaint.setLetterSpacing(-0.02f);
        textPaint.setTextSize(es * 0.36f);
        textPaint.setColor(Color.WHITE);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float tpY = emblemCy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText("TP", contentCx, tpY, textPaint);

        // ---- 3. Brand title ------------------------------------------------
        String partA = "Teleport ";
        String partB = "PRO";
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTypeface(uiBold);
        textPaint.setLetterSpacing(-0.015f);
        textPaint.setTextSize(titleSize);
        float wA = textPaint.measureText(partA);
        float wB = textPaint.measureText(partB);
        float titleStartX = contentCx - (wA + wB) * 0.5f;
        textPaint.setColor(Color.WHITE);
        canvas.drawText(partA, titleStartX, titleY, textPaint);
        textPaint.setColor(ACCENT_BRIGHT);
        canvas.drawText(partB, titleStartX + wA, titleY, textPaint);

        // ---- 4. Subtitles --------------------------------------------------
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(uiBold);
        textPaint.setLetterSpacing(0.005f);
        textPaint.setTextSize((landscape ? 13f : 14.5f) * dp);
        textPaint.setColor(Color.argb(210, 232, 243, 255));
        canvas.drawText("Игровой движок для Standoff 2", contentCx, subY, textPaint);

        textPaint.setTypeface(uiRegular);
        textPaint.setLetterSpacing(0.005f);
        textPaint.setTextSize((landscape ? 11f : 12f) * dp);
        textPaint.setColor(Color.argb(150, 190, 220, 250));
        canvas.drawText("Работает через Shizuku · без Root", contentCx, tagY, textPaint);

        // ---- 5. Progress bar -----------------------------------------------
        barRect.set(barLeft, barTop, barLeft + barW, barTop + barH);
        float radius = barH * 0.5f;

        String currentStatus;
        if (errorShown) {
            currentStatus = "Ошибка запуска";
        } else if (completeRequested || stage >= STAGE_LABELS.length) {
            currentStatus = "Готово";
        } else if (stage == overrideStage && stageOverride != null) {
            currentStatus = stageOverride;
        } else {
            currentStatus = STAGE_LABELS[Math.max(0, Math.min(STAGE_LABELS.length - 1, stage))];
        }

        String pctStr = Math.round(progress) + "%";
        float pctSize = 13f * dp;
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setTypeface(uiBold);
        textPaint.setLetterSpacing(0f);
        textPaint.setTextSize(pctSize);
        float pctW = textPaint.measureText(pctStr);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTypeface(uiRegular);
        textPaint.setTextSize(12f * dp);
        textPaint.setColor(errorShown ? Color.parseColor("#FFB4AB") : Color.argb(205, 232, 243, 255));
        drawEllipsized(canvas, currentStatus, barLeft + dp, statusY, barW - pctW - 16f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setTypeface(uiBold);
        textPaint.setTextSize(pctSize);
        textPaint.setColor(errorShown ? Color.parseColor("#FFB4AB") : Color.argb(225, 232, 243, 255));
        canvas.drawText(pctStr, barLeft + barW - dp, statusY, textPaint);

        // Glass track.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(120, 255, 255, 255));
        canvas.drawRoundRect(new RectF(barLeft, barTop, barLeft + barW, barTop + barH + 0f), radius, radius, paint);
        paint.setColor(Color.argb(70, 8, 14, 26));
        canvas.drawRoundRect(barRect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 0.8f * dp));
        paint.setColor(Color.argb(46, 255, 255, 255));
        canvas.drawRoundRect(barRect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        // Filled part.
        float pct = Math.max(0f, Math.min(100f, progress)) / 100f;
        if (pct > 0.001f) {
            float fillRight = barLeft + barW * pct;
            barFillRect.set(barLeft, barTop, fillRight, barTop + barH);
            barPaint.setShader(new LinearGradient(barLeft, 0f, barLeft + barW, 0f,
                    new int[]{ACCENT, Color.parseColor("#38BDF8"), ACCENT_BRIGHT},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(barFillRect, radius, radius, Path.Direction.CW);
            canvas.clipPath(clipPath);
            canvas.drawRect(barFillRect, barPaint);
            float beamX = barLeft - 48f * dp + (barW + 96f * dp) * shimmer;
            paint.setShader(new LinearGradient(beamX - 34f * dp, 0f, beamX + 34f * dp, 0f,
                    new int[]{Color.TRANSPARENT, Color.argb(110, 255, 255, 255), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(barFillRect, paint);
            canvas.restore();
            paint.setShader(null);
        }

        // ---- 6. Boot checklist / error panel -------------------------------
        if (errorShown) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            float errTop = listTop - 6f * dp;
            float errBottom = Math.min(h - 64f * dp, errTop + 78f * dp);
            errRect.set(barLeft, errTop, barLeft + barW, errBottom);
            paint.setColor(Color.argb(130, 255, 69, 58));
            canvas.drawRoundRect(errRect, 18f * dp, 18f * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * dp);
            paint.setColor(Color.argb(150, 255, 180, 175));
            canvas.drawRoundRect(errRect, 18f * dp, 18f * dp, paint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTypeface(uiRegular);
            textPaint.setLetterSpacing(0.01f);
            textPaint.setTextSize(Math.max(9f, 11f * dp));
            textPaint.setColor(Color.parseColor("#FFE1DE"));
            drawMultiline(canvas, errorText, barLeft + 16f * dp, errTop + 22f * dp, barW - 32f * dp, 16f * dp, 3);
        } else {
            float dotX = barLeft + 7f * dp;
            float textX = barLeft + 26f * dp;
            for (int i = 0; i < STAGE_LABELS.length; i++) {
                float rowY = listTop + i * rowStep;
                boolean done = i < stage;
                boolean active = i == stage && stage < STAGE_LABELS.length;
                String label = (i == overrideStage && stageOverride != null) ? stageOverride : STAGE_LABELS[i];

                float dotY = rowY - 3.8f * dp;
                if (done) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb(56, 100, 210, 255));
                    canvas.drawCircle(dotX, dotY, 7f * dp, paint);
                    linePaint.setStyle(Paint.Style.STROKE);
                    linePaint.setStrokeCap(Paint.Cap.ROUND);
                    linePaint.setStrokeWidth(1.6f * dp);
                    linePaint.setColor(Color.parseColor("#64D2FF"));
                    canvas.drawLine(dotX - 3.2f * dp, dotY, dotX - 0.7f * dp, dotY + 2.6f * dp, linePaint);
                    canvas.drawLine(dotX - 0.7f * dp, dotY + 2.6f * dp, dotX + 3.8f * dp, dotY - 2.8f * dp, linePaint);
                } else if (active) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb((int) (70 + 50 * pulse), 10, 132, 255));
                    canvas.drawCircle(dotX, dotY, 7f * dp, paint);
                    paint.setColor(ACCENT_BRIGHT);
                    canvas.drawCircle(dotX, dotY, 2.7f * dp, paint);
                } else {
                    linePaint.setStyle(Paint.Style.STROKE);
                    linePaint.setStrokeWidth(1.2f * dp);
                    linePaint.setColor(Color.argb(90, 170, 195, 225));
                    canvas.drawCircle(dotX, dotY, 3.4f * dp, linePaint);
                }

                textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setTypeface(active ? uiBold : uiRegular);
                textPaint.setLetterSpacing(0.005f);
                textPaint.setTextSize(itemSize * (active ? 1.04f : 1f));
                if (active) textPaint.setColor(Color.WHITE);
                else if (done) textPaint.setColor(Color.argb(205, 180, 225, 255));
                else textPaint.setColor(Color.argb(125, 170, 198, 230));
                drawEllipsized(canvas, label, textX, rowY, barLeft + barW - textX, textPaint);
            }
        }

        // ---- 7. Footer -----------------------------------------------------
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(uiRegular);
        textPaint.setLetterSpacing(0.02f);
        textPaint.setTextSize(10.5f * dp);
        textPaint.setColor(Color.argb(105, 190, 215, 245));
        canvas.drawText("Teleport Engine", cx, footY, textPaint);
    }

    private void drawBlob(Canvas canvas, Shader shader, float cx, float cy, float w, float h) {
        if (shader == null) return;
        blobMatrix.reset();
        blobMatrix.setTranslate(cx, cy);
        shader.setLocalMatrix(blobMatrix);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(shader);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);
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
            while (end > start + 1 && textPaint.measureText(normalized, start, end) > maxWidth) {
                end--;
            }
            String part = normalized.substring(start, end).trim();
            canvas.drawText(part, x, y, textPaint);
            start = end;
            while (start < normalized.length() && normalized.charAt(start) == ' ') start++;
            y += lineH;
            line++;
        }
    }
}
