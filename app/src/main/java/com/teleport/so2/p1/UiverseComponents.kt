package com.teleport.so2.p1

import com.teleport.so2.p2.LiquidTheme
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.util.AttributeSet
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos

class HoneycombLoaderView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val hexPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.8f * dp; color = Color.argb(45, 255, 255, 255)
    }
    private val offsetsDp = arrayOf(
        floatArrayOf(-28f, 0f), floatArrayOf(-14f, 22f), floatArrayOf(14f, 22f),
        floatArrayOf(28f, 0f), floatArrayOf(14f, -22f), floatArrayOf(-14f, -22f), floatArrayOf(0f, 0f)
    )
    private val delaysMs = longArrayOf(0L, 100L, 200L, 300L, 400L, 500L, 600L)
    private val cycleMs = 2100L; private var startMs = 0L; private var animator: ValueAnimator? = null
    var onFrameTick: ((Long) -> Unit)? = null

    init {
        val hw = 12f * dp; val hh = 6f * dp; val top = 12f * dp
        hexPath.moveTo(0f, -top); hexPath.lineTo(hw, -hh); hexPath.lineTo(hw, hh)
        hexPath.lineTo(0f, top); hexPath.lineTo(-hw, hh); hexPath.lineTo(-hw, -hh); hexPath.close()
        fillPaint.shader = LinearGradient(0f, -top, 0f, top, intArrayOf(Color.parseColor("#F4F4F5"), Color.parseColor("#A1A1AA")), null, Shader.TileMode.CLAMP)
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val s = (112f * dp).toInt(); setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec))
    }
    private fun startLoop() {
        if (animator?.isRunning == true) return
        startMs = SystemClock.uptimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = cycleMs; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { onFrameTick?.invoke(SystemClock.uptimeMillis() - startMs); invalidate() }; start()
        }
    }
    fun stopLoop() { animator?.cancel(); animator = null }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (visibility == VISIBLE) startLoop() }
    override fun onDetachedFromWindow() { stopLoop(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE && isAttachedToWindow) startLoop() else stopLoop() }
    private fun ease(t: Float) = (0.5f - 0.5f * cos(t.coerceIn(0f, 1f) * PI)).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas); val cx = width * 0.5f; val cy = height * 0.5f; val elapsed = SystemClock.uptimeMillis() - startMs
        for (i in offsetsDp.indices) {
            val local = elapsed - delaysMs[i]; if (local < 0L) continue
            val p = (local % cycleMs).toFloat() / cycleMs.toFloat()
            val v = when { p < 0.20f -> 0f; p < 0.30f -> ease((p - 0.20f) / 0.10f); p <= 0.70f -> 1f; p < 0.80f -> 1f - ease((p - 0.70f) / 0.10f); else -> 0f }
            if (v <= 0.01f) continue
            fillPaint.alpha = (v * 255f).toInt().coerceIn(0, 255); edgePaint.alpha = (v * 55f).toInt().coerceIn(0, 255)
            canvas.save(); canvas.translate(cx + offsetsDp[i][0] * dp, cy + offsetsDp[i][1] * dp)
            canvas.scale(v, v); canvas.drawPath(hexPath, fillPaint); canvas.drawPath(hexPath, edgePaint); canvas.restore()
        }
    }
}

object UiverseSplashHost {
    @JvmStatic
    fun attach(context: Context, root: FrameLayout, splash: View) {
        val dp = context.resources.displayMetrics.density
        val overlay = FrameLayout(context).apply { setBackgroundColor(Color.parseColor("#0A0A0D")); isClickable = true; isFocusable = true }
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val loader = HoneycombLoaderView(context)
        box.addView(loader, LinearLayout.LayoutParams((116f * dp).toInt(), (116f * dp).toInt()))
        box.addView(TextView(context).apply {
            text = "TELEPORT PRO"; setTextColor(Color.parseColor("#E4E4E7")); textSize = 13.5f
            letterSpacing = 0.20f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (14f * dp).toInt() })
        overlay.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        var removed = false
        fun detach() {
            if (removed) return; removed = true
            loader.onFrameTick = null; loader.stopLoop(); overlay.visibility = View.GONE
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        splash.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { detach() }
        })
        loader.onFrameTick = { elapsed ->
            if (splash.parent == null || splash.visibility != View.VISIBLE || (elapsed > 450L && splash.alpha <= 0.02f)) detach()
            else overlay.alpha = splash.alpha
        }
    }
}

class UiverseInsetFieldDrawable(
    private val dp: Float,
    private val accentColor: Int = Color.parseColor("#E4E4E7")
) : Drawable() {
    private val rect = RectF(); private val clipPath = Path(); private val radius = 24f * dp
    private var isFocusedState = false
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(145, 16, 16, 20); style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.15f * dp }
    private val topEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.2f * dp; color = Color.argb(165, 4, 4, 7)
    }

    fun setFocusedState(focused: Boolean) {
        if (isFocusedState != focused) { isFocusedState = focused; invalidateSelf() }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds); rect.set(bounds)
        clipPath.reset(); clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        shadowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + rect.width() * 0.14f, rect.top + 15f * dp,
            intArrayOf(Color.argb(190, 4, 4, 7), Color.argb(65, 4, 4, 7), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        glossPaint.shader = LinearGradient(
            rect.left, rect.bottom - 14f * dp, rect.left, rect.bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(24, 255, 255, 255)), null, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRect(rect, shadowPaint)
        canvas.drawRect(rect, glossPaint)
        canvas.drawRoundRect(RectF(rect.left + dp, rect.top + 1.4f * dp, rect.right, rect.bottom), radius, radius, topEdgePaint)
        canvas.restore()
        rimPaint.strokeWidth = (if (isFocusedState) 1.55f else 1.05f) * dp
        rimPaint.color = if (isFocusedState) Color.argb(175, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        else Color.argb(58, 255, 255, 255)
        canvas.drawRoundRect(RectF(rect.left + 0.6f * dp, rect.top + 0.6f * dp, rect.right - 0.6f * dp, rect.bottom - 0.6f * dp), radius, radius, rimPaint)
    }
    override fun setAlpha(a: Int) { bgPaint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { bgPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object UiverseAuthStyles {
    private fun glassLayer(dp: Float, rDp: Float, topCol: Int, botCol: Int, strokeCol: Int): Drawable {
        val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topCol, botCol)).apply {
            cornerRadius = rDp * dp; setStroke((1.05f * dp).toInt().coerceAtLeast(1), strokeCol)
        }
        val spec = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(54, 255, 255, 255), Color.TRANSPARENT)).apply {
            cornerRadius = rDp * dp
        }
        return LayerDrawable(arrayOf(base, spec)).apply { setLayerInset(1, (1f * dp).toInt(), (1f * dp).toInt(), (1f * dp).toInt(), (22f * dp).toInt()) }
    }

    fun liquidGlassButton(dp: Float, accent: Int, primary: Boolean = false, dangerPress: Boolean = false) = StateListDrawable().apply {
        val ar = Color.red(accent); val ag = Color.green(accent); val ab = Color.blue(accent)
        val normal = if (primary) glassLayer(dp, 14f, Color.argb(175, (ar * 0.35f + 36).toInt(), (ag * 0.35f + 36).toInt(), (ab * 0.35f + 42).toInt()), Color.argb(185, 24, 24, 30), Color.argb(110, 255, 255, 255))
        else glassLayer(dp, 14f, Color.argb(145, 42, 42, 48), Color.argb(165, 20, 20, 24), Color.argb(72, 255, 255, 255))
        val pressed = if (dangerPress) glassLayer(dp, 14f, Color.argb(215, 220, 38, 38), Color.argb(225, 140, 20, 24), Color.argb(160, 254, 202, 202))
        else glassLayer(dp, 14f, Color.argb(210, (ar * 0.45f + 50).toInt(), (ag * 0.45f + 50).toInt(), (ab * 0.45f + 56).toInt()), Color.argb(220, 12, 12, 16), Color.argb(165, 255, 255, 255))
        addState(intArrayOf(android.R.attr.state_pressed), pressed); addState(intArrayOf(), normal)
    }

    fun subtleLiquidPill(dp: Float, accent: Int) = StateListDrawable().apply {
        val n = glassLayer(dp, 16f, Color.argb(125, 34, 34, 40), Color.argb(145, 16, 16, 20), Color.argb(58, 255, 255, 255))
        val p = glassLayer(dp, 16f, Color.argb(165, Color.red(accent) / 3 + 38, Color.green(accent) / 3 + 38, Color.blue(accent) / 3 + 42), Color.argb(180, 22, 22, 28), Color.argb(125, 255, 255, 255))
        addState(intArrayOf(android.R.attr.state_pressed), p); addState(intArrayOf(), n)
    }
}

class UiverseFieldIconView(context: Context, private val isLock: Boolean) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.65f * dp; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 15.5f * dp }
    override fun onMeasure(wSpec: Int, hSpec: Int) { val s = (20f * dp).toInt(); setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec)) }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas); val cx = width * 0.5f; val cy = height * 0.5f
        if (!isLock) { val fm = textPaint.fontMetrics; canvas.drawText("@", cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint) }
        else {
            val sh = RectF(cx - 3.6f * dp, cy - 6.8f * dp, cx + 3.6f * dp, cy + 0.6f * dp)
            canvas.drawArc(sh, 180f, 180f, false, paint); canvas.drawLine(sh.left, cy - 3.1f * dp, sh.left, cy - 0.8f * dp, paint); canvas.drawLine(sh.right, cy - 3.1f * dp, sh.right, cy - 0.8f * dp, paint)
            canvas.drawRoundRect(RectF(cx - 5.6f * dp, cy - 1.0f * dp, cx + 5.6f * dp, cy + 6.6f * dp), 2.2f * dp, 2.2f * dp, fillPaint)
        }
    }
}

class Uiverse3dGlassLinearLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var tintColor: Int = android.graphics.Color.parseColor("#E4E4E7")
    private val dp = resources.displayMetrics.density
    private val outerR = 28f * dp; private val innerR = 22f * dp
    private val outerRect = RectF(); private val glassRect = RectF(); private val clipPath = Path()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.25f * dp }
    private val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.0f * dp; color = Color.argb(72, 255, 255, 255) }
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val circleBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.85f * dp }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val touchGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 11f * dp
    }

    private var themeAccent = Color.parseColor("#A1A1AA")
    private var themeBright = Color.parseColor("#F4F4F5")
    private var themeBgBase = Color.parseColor("#141418")
    var badgeGlyph: String = "TP"
        set(value) { field = value; invalidate() }

    private var liftProgress = 0f; private var sheenPhase = 0f; private var touchX = -1f; private var touchY = -1f
    private var liftAnim: ValueAnimator? = null; private var sheenAnim: ValueAnimator? = null

    init {
        setWillNotDraw(false); clipChildren = true; clipToPadding = false
        elevation = 10f * dp; cameraDistance = 9500f * dp
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, outerR) }
        }
        clipToOutline = true
    }

    fun applyTheme(theme: LiquidTheme) {
        themeAccent = theme.accent; themeBright = theme.accentBright; themeBgBase = theme.bgDeep1
        if (width > 0 && height > 0) rebuildShaders(width.toFloat(), height.toFloat())
        invalidate()
    }

    private fun startSheen() {
        if (sheenAnim?.isRunning == true) return
        sheenAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 5600L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { sheenPhase = it.animatedValue as Float; invalidate() }; start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (visibility == VISIBLE) startSheen() }
    override fun onDetachedFromWindow() { sheenAnim?.cancel(); sheenAnim = null; super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE && isAttachedToWindow) startSheen() else { sheenAnim?.cancel(); sheenAnim = null } }

    private fun blend(a: Int, b: Int, t: Float, alpha: Int): Int = Color.argb(
        alpha,
        (Color.red(a) * (1f - t) + Color.red(b) * t).toInt().coerceIn(0, 255),
        (Color.green(a) * (1f - t) + Color.green(b) * t).toInt().coerceIn(0, 255),
        (Color.blue(a) * (1f - t) + Color.blue(b) * t).toInt().coerceIn(0, 255)
    )

    private fun rebuildShaders(w: Float, h: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(blend(themeBgBase, themeAccent, 0.22f, 198), blend(Color.rgb(20, 20, 25), themeAccent, 0.12f, 186), Color.argb(198, 12, 12, 16)),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        glassFillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.argb(52, 255, 255, 255), Color.argb(12, 255, 255, 255), Color.argb(26, Color.red(themeBright), Color.green(themeBright), Color.blue(themeBright))),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        outerBorderPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.argb(150, 255, 255, 255), Color.argb(42, 255, 255, 255), Color.argb(105, Color.red(themeBright), Color.green(themeBright), Color.blue(themeBright))),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        outerRect.set(0f, 0f, w.toFloat(), h.toFloat())
        val pad = 6f * dp; glassRect.set(pad, pad, w - pad, h - pad)
        clipPath.reset(); clipPath.addRoundRect(outerRect, outerR, outerR, Path.Direction.CW)
        rebuildShaders(w.toFloat(), h.toFloat())
    }

    private fun animateLift(target: Float, tiltX: Float, tiltY: Float) {
        liftAnim?.cancel()
        liftAnim = ValueAnimator.ofFloat(liftProgress, target).apply {
            duration = 280L; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { liftProgress = it.animatedValue as Float; invalidate() }; start()
        }
        animate().rotationX(tiltX).rotationY(tiltY)
            .scaleX(if (target > 0f) 0.992f else 1f).scaleY(if (target > 0f) 0.992f else 1f)
            .setDuration(220L).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touchX = ev.x; touchY = ev.y
                val nx = ((ev.x / width.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)
                val ny = ((ev.y / height.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) animateLift(1f, -ny * 6.5f, nx * 8.5f) else invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animateLift(0f, 0f, 0f)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(outerRect, outerR, outerR, bgPaint)
        canvas.drawRoundRect(glassRect, innerR, innerR, glassFillPaint)
        canvas.drawRoundRect(glassRect, innerR, innerR, glassBorderPaint)

        // Subtle animated liquid glass sheen sweep
        val sx = -w * 0.4f + sheenPhase * (w * 1.8f)
        sheenPaint.shader = LinearGradient(sx - w * 0.28f, 0f, sx + w * 0.28f, h * 0.55f, intArrayOf(Color.TRANSPARENT, Color.argb(34, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(outerRect, sheenPaint)

        // Interactive radial touch refraction
        if (liftProgress > 0.02f && touchX >= 0f) {
            val tr = (w * 0.45f).coerceAtLeast(1f)
            touchGlowPaint.shader = RadialGradient(touchX, touchY, tr, intArrayOf(Color.argb((liftProgress * 64f).toInt(), 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(touchX, touchY, tr, touchGlowPaint)
        }

        // 5 concentric translucent glass rings anchored top-right
        val br = Color.red(themeBright); val bg = Color.green(themeBright); val bb = Color.blue(themeBright)
        val diameters = floatArrayOf(152f, 122f, 94f, 68f, 42f); val insets = floatArrayOf(5f, 8f, 13f, 19f, 25f); val alphas = intArrayOf(18, 24, 32, 44, 66)
        circleBorderPaint.color = Color.argb(62, br, bg, bb)
        for (i in diameters.indices) {
            val r = (diameters[i] * 0.5f) * dp; val shift = liftProgress * (i + 1) * 2.2f * dp
            val cx = w - insets[i] * dp - r * 0.72f - shift; val cy = insets[i] * dp + r * 0.72f + shift * 0.45f
            circlePaint.color = Color.argb(alphas[i], br, bg, bb)
            canvas.drawCircle(cx, cy, r, circlePaint); canvas.drawCircle(cx, cy, r, circleBorderPaint)
            if (i == diameters.lastIndex && badgeGlyph.isNotEmpty()) {
                val fm = badgeTextPaint.fontMetrics; canvas.drawText(badgeGlyph, cx, cy - (fm.ascent + fm.descent) * 0.5f, badgeTextPaint)
            }
        }
        canvas.drawRoundRect(RectF(outerRect.left + 0.7f * dp, outerRect.top + 0.7f * dp, outerRect.right - 0.7f * dp, outerRect.bottom - 0.7f * dp), outerR, outerR, outerBorderPaint)
        canvas.restore(); super.onDraw(canvas)
    }
}

class LiquidGlassRimDrawable(
    private val radiusPx: Float,
    private val accentColor: Int,
    private val strong: Boolean = false
) : android.graphics.drawable.Drawable() {
    private val rect = android.graphics.RectF()
    private val sheenRect = android.graphics.RectF()
    private val rimPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private val sheenPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
    private val innerGlowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private var rEff = radiusPx

    fun matches(r: Float, acc: Int, st: Boolean) = radiusPx == r && accentColor == acc && strong == st

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 2f || h <= 2f) return
        val sw = if (strong) 2.2f else 1.55f
        rimPaint.strokeWidth = sw; innerGlowPaint.strokeWidth = sw * 2.2f
        val half = sw * 0.55f
        rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)
        rEff = radiusPx.coerceAtMost(kotlin.math.min(w, h) * 0.5f)
        sheenRect.set(b.left + sw, b.top + sw, b.right - sw, b.top + (h * 0.44f).coerceAtLeast(18f))

        val ar = android.graphics.Color.red(accentColor); val ag = android.graphics.Color.green(accentColor); val ab = android.graphics.Color.blue(accentColor)
        val topSpec = android.graphics.Color.argb(if (strong) 185 else 135, (255 * 0.84f + ar * 0.16f).toInt(), (255 * 0.84f + ag * 0.16f).toInt(), (255 * 0.84f + ab * 0.16f).toInt())
        val botSpec = android.graphics.Color.argb(if (strong) 120 else 86, (255 * 0.72f + ar * 0.28f).toInt(), (255 * 0.72f + ag * 0.28f).toInt(), (255 * 0.72f + ab * 0.28f).toInt())

        rimPaint.shader = android.graphics.LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(topSpec, android.graphics.Color.argb(if (strong) 34 else 22, 255, 255, 255), android.graphics.Color.argb(14, 255, 255, 255), botSpec),
            floatArrayOf(0f, 0.34f, 0.68f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
        innerGlowPaint.shader = android.graphics.LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(android.graphics.Color.argb(if (strong) 44 else 28, 255, 255, 255), android.graphics.Color.TRANSPARENT, android.graphics.Color.argb(18, 0, 0, 0)),
            floatArrayOf(0f, 0.35f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
        sheenPaint.shader = android.graphics.LinearGradient(
            sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom,
            intArrayOf(android.graphics.Color.argb(if (strong) 40 else 26, 255, 255, 255), android.graphics.Color.argb(6, 255, 255, 255), android.graphics.Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
    }

    override fun draw(c: android.graphics.Canvas) {
        if (rect.width() <= 1f || rect.height() <= 1f) return
        c.drawRoundRect(sheenRect, rEff, rEff, sheenPaint)
        c.drawRoundRect(rect, rEff, rEff, innerGlowPaint)
        c.drawRoundRect(rect, rEff, rEff, rimPaint)
    }
    override fun setAlpha(a: Int) { rimPaint.alpha = a; sheenPaint.alpha = a }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { rimPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
