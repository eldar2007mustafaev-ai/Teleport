package com.teleport.so2.p1

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

class HoneycombLoaderView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val hexPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.8f * dp; color = Color.argb(55, 255, 255, 255)
    }
    private val offsetsDp = arrayOf(
        floatArrayOf(-28f, 0f), floatArrayOf(-14f, 22f), floatArrayOf(14f, 22f),
        floatArrayOf(28f, 0f), floatArrayOf(14f, -22f), floatArrayOf(-14f, -22f), floatArrayOf(0f, 0f)
    )
    private val delaysMs = longArrayOf(0L, 100L, 200L, 300L, 400L, 500L, 600L)
    private val cycleMs = 2100L
    private var startMs = 0L
    private var animator: ValueAnimator? = null
    var onFrameTick: ((Long) -> Unit)? = null

    init {
        val hw = 12f * dp; val hh = 6f * dp; val top = 12f * dp
        hexPath.moveTo(0f, -top); hexPath.lineTo(hw, -hh); hexPath.lineTo(hw, hh)
        hexPath.lineTo(0f, top); hexPath.lineTo(-hw, hh); hexPath.lineTo(-hw, -hh); hexPath.close()
        fillPaint.shader = LinearGradient(
            0f, -top, 0f, top,
            intArrayOf(Color.parseColor("#F5F5F7"), Color.parseColor("#A1A1AA")), null, Shader.TileMode.CLAMP
        )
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
    override fun onVisibilityChanged(v: View, vis: Int) {
        super.onVisibilityChanged(v, vis); if (vis == VISIBLE && isAttachedToWindow) startLoop() else stopLoop()
    }
    private fun ease(t: Float) = (0.5f - 0.5f * cos(t.coerceIn(0f, 1f) * PI)).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width * 0.5f; val cy = height * 0.5f; val elapsed = SystemClock.uptimeMillis() - startMs
        for (i in offsetsDp.indices) {
            val local = elapsed - delaysMs[i]; if (local < 0L) continue
            val p = (local % cycleMs).toFloat() / cycleMs.toFloat()
            val v = when {
                p < 0.20f -> 0f; p < 0.30f -> ease((p - 0.20f) / 0.10f)
                p <= 0.70f -> 1f; p < 0.80f -> 1f - ease((p - 0.70f) / 0.10f); else -> 0f
            }
            if (v <= 0.01f) continue
            fillPaint.alpha = (v * 255f).toInt().coerceIn(0, 255)
            edgePaint.alpha = (v * 65f).toInt().coerceIn(0, 255)
            canvas.save(); canvas.translate(cx + offsetsDp[i][0] * dp, cy + offsetsDp[i][1] * dp)
            canvas.scale(v, v); canvas.drawPath(hexPath, fillPaint); canvas.drawPath(hexPath, edgePaint); canvas.restore()
        }
    }
}

object UiverseSplashHost {
    @JvmStatic
    fun attach(context: Context, root: FrameLayout, splash: View) {
        val dp = context.resources.displayMetrics.density
        val overlay = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#0B0C0F")); isClickable = true; isFocusable = true
        }
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val loader = HoneycombLoaderView(context)
        box.addView(loader, LinearLayout.LayoutParams((116f * dp).toInt(), (116f * dp).toInt()))
        box.addView(TextView(context).apply {
            text = "TELEPORT PRO"; setTextColor(Color.parseColor("#F4F4F5")); textSize = 13.5f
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

/**
 * Authentic iOS 26 Liquid Glass refractive specular rim + top meniscus sheen overlay.
 * Neutral crystal-silver on default theme; gently reflects theme accent when colored.
 */
class LiquidGlassRimDrawable(
    private val radiusPx: Float,
    private val accentColor: Int,
    private val strong: Boolean = false
) : Drawable() {
    private val rect = RectF(); private val sheenRect = RectF()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var rEff = radiusPx

    fun matches(r: Float, acc: Int, st: Boolean) = radiusPx == r && accentColor == acc && strong == st

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        if (w <= 2f || h <= 2f) return
        val sw = if (strong) 2.2f else 1.55f
        rimPaint.strokeWidth = sw
        innerGlowPaint.strokeWidth = sw * 2.2f
        val half = sw * 0.55f
        rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half)
        rEff = radiusPx.coerceAtMost(min(w, h) * 0.5f)
        sheenRect.set(bounds.left + sw, bounds.top + sw, bounds.right - sw, bounds.top + (h * 0.44f).coerceAtLeast(18f))

        val ar = Color.red(accentColor); val ag = Color.green(accentColor); val ab = Color.blue(accentColor)
        val topSpec = Color.argb(if (strong) 185 else 135, (255 * 0.84f + ar * 0.16f).toInt(), (255 * 0.84f + ag * 0.16f).toInt(), (255 * 0.84f + ab * 0.16f).toInt())
        val midEdge = Color.argb(if (strong) 34 else 22, 255, 255, 255)
        val botSpec = Color.argb(if (strong) 120 else 86, (255 * 0.72f + ar * 0.28f).toInt(), (255 * 0.72f + ag * 0.28f).toInt(), (255 * 0.72f + ab * 0.28f).toInt())

        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(topSpec, midEdge, Color.argb(14, 255, 255, 255), botSpec),
            floatArrayOf(0f, 0.34f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        innerGlowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(Color.argb(if (strong) 44 else 28, 255, 255, 255), Color.TRANSPARENT, Color.argb(18, 0, 0, 0)),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom,
            intArrayOf(Color.argb(if (strong) 40 else 26, 255, 255, 255), Color.argb(6, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 1f || rect.height() <= 1f) return
        canvas.drawRoundRect(sheenRect, rEff, rEff, sheenPaint)
        canvas.drawRoundRect(rect, rEff, rEff, innerGlowPaint)
        canvas.drawRoundRect(rect, rEff, rEff, rimPaint)
    }
    override fun setAlpha(a: Int) { rimPaint.alpha = a; sheenPaint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { rimPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class UiverseInsetFieldDrawable(private val dp: Float) : Drawable() {
    private val rect = RectF(); private val clipPath = Path(); private val radius = 24f * dp
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 14, 15, 19); style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.1f * dp }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds); rect.set(bounds)
        clipPath.reset(); clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        shadowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + rect.width() * 0.1f, rect.top + 15f * dp,
            intArrayOf(Color.argb(185, 0, 0, 0), Color.argb(45, 0, 0, 0), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.argb(95, 255, 255, 255), Color.argb(26, 255, 255, 255), Color.argb(72, 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }
    override fun draw(canvas: Canvas) {
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, radius, radius, bgPaint); canvas.drawRect(rect, shadowPaint)
        canvas.restore()
        canvas.drawRoundRect(RectF(rect.left + 0.6f * dp, rect.top + 0.6f * dp, rect.right - 0.6f * dp, rect.bottom - 0.6f * dp), radius, radius, rimPaint)
    }
    override fun setAlpha(a: Int) { bgPaint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { bgPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object UiverseAuthStyles {
    fun cardBackground(dp: Float) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.argb(176, 36, 38, 44), Color.argb(198, 20, 21, 26))
    ).apply { cornerRadius = 28f * dp; setStroke((1.1f * dp).toInt().coerceAtLeast(1), Color.argb(75, 255, 255, 255)) }

    fun darkButton(dp: Float, dangerPress: Boolean = false) = StateListDrawable().apply {
        val n = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(150, 56, 59, 68), Color.argb(165, 34, 36, 42))
        ).apply { cornerRadius = 16f * dp; setStroke((1f * dp).toInt().coerceAtLeast(1), Color.argb(72, 255, 255, 255)) }
        val p = GradientDrawable().apply {
            setColor(if (dangerPress) Color.argb(215, 220, 38, 38) else Color.argb(200, 82, 86, 98))
            cornerRadius = 16f * dp; setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.argb(145, 255, 255, 255))
        }
        addState(intArrayOf(android.R.attr.state_pressed), p); addState(intArrayOf(), n)
    }
    fun subtlePill(dp: Float) = darkButton(dp, false)
}

class UiverseFieldIconView(context: Context, private val isLock: Boolean) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 244, 244, 245); style = Paint.Style.STROKE; strokeWidth = 1.65f * dp
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 244, 244, 245); style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 244, 244, 245); textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 15.5f * dp
    }
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val s = (20f * dp).toInt(); setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec))
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas); val cx = width * 0.5f; val cy = height * 0.5f
        if (!isLock) {
            val fm = textPaint.fontMetrics; canvas.drawText("@", cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
        } else {
            val sh = RectF(cx - 3.6f * dp, cy - 6.8f * dp, cx + 3.6f * dp, cy + 0.6f * dp)
            canvas.drawArc(sh, 180f, 180f, false, paint)
            canvas.drawLine(sh.left, cy - 3.1f * dp, sh.left, cy - 0.8f * dp, paint)
            canvas.drawLine(sh.right, cy - 3.1f * dp, sh.right, cy - 0.8f * dp, paint)
            canvas.drawRoundRect(RectF(cx - 5.6f * dp, cy - 1.0f * dp, cx + 5.6f * dp, cy + 6.6f * dp), 2.2f * dp, 2.2f * dp, fillPaint)
        }
    }
}

class Uiverse3dGlassLinearLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val outerR = 28f * dp; private val innerR = 23f * dp
    private val outerRect = RectF(); private val glassRect = RectF(); private val clipPath = Path()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.25f * dp }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f * dp }
    var tintColor: Int = Color.parseColor("#E4E4E7")
        set(value) { field = value; rebuildShaders(); invalidate() }
    var badgeGlyph: String = ""
        set(value) { field = value; invalidate() }
    private var lift = 0f
    private var anim: ValueAnimator? = null

    init {
        setWillNotDraw(false); clipChildren = true; clipToPadding = false
        elevation = 10f * dp; cameraDistance = 9500f * dp
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, outerR) }
        }
        clipToOutline = true
    }

    private fun rebuildShaders() {
        val w = outerRect.width(); val h = outerRect.height(); if (w <= 2f || h <= 2f) return
        val r = Color.red(tintColor); val g = Color.green(tintColor); val b = Color.blue(tintColor)
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.argb(156, (28 + r * 0.14f).toInt(), (30 + g * 0.14f).toInt(), (35 + b * 0.14f).toInt()),
                Color.argb(182, 16, 17, 21)), null, Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.55f,
            intArrayOf(Color.argb(46, 255, 255, 255), Color.argb(8, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.argb(165, 255, 255, 255), Color.argb(26, 255, 255, 255), Color.argb(105, (255 * 0.7f + r * 0.3f).toInt(), (255 * 0.7f + g * 0.3f).toInt(), (255 * 0.7f + b * 0.3f).toInt())),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        outerRect.set(0f, 0f, w.toFloat(), h.toFloat())
        val pad = 5f * dp; glassRect.set(pad, pad, w - pad, h - pad)
        clipPath.reset(); clipPath.addRoundRect(outerRect, outerR, outerR, Path.Direction.CW)
        rebuildShaders()
    }

    private fun tiltTo(t: Float, rx: Float, ry: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(lift, t).apply {
            duration = 260L; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { lift = it.animatedValue as Float; invalidate() }; start()
        }
        animate().rotationX(rx).rotationY(ry).scaleX(if (t > 0f) 0.992f else 1f).scaleY(if (t > 0f) 0.992f else 1f)
            .setDuration(200L).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> tiltTo(1f, -(((ev.y / height.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)) * 5.5f, (((ev.x / width.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)) * 7f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tiltTo(0f, 0f, 0f)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(outerRect, outerR, outerR, bgPaint)
        canvas.drawRoundRect(glassRect, innerR, innerR, sheenPaint)
        val r0 = Color.red(tintColor); val g0 = Color.green(tintColor); val b0 = Color.blue(tintColor)
        val diams = floatArrayOf(148f, 114f, 82f, 52f)
        val ins = floatArrayOf(6f, 10f, 16f, 22f)
        val als = intArrayOf(12, 16, 22, 30)
        for (i in diams.indices) {
            val rad = diams[i] * 0.5f * dp; val sh = lift * (i + 1) * 2.0f * dp
            val cx = width - ins[i] * dp - rad * 0.7f - sh; val cy = ins[i] * dp + rad * 0.7f + sh * 0.4f
            ringPaint.color = Color.argb(als[i], r0, g0, b0); ringEdge.color = Color.argb(als[i] + 18, 255, 255, 255)
            canvas.drawCircle(cx, cy, rad, ringPaint); canvas.drawCircle(cx, cy, rad, ringEdge)
        }
        canvas.drawRoundRect(RectF(outerRect.left + dp, outerRect.top + dp, outerRect.right - dp, outerRect.bottom - dp), outerR, outerR, borderPaint)
        canvas.restore(); super.onDraw(canvas)
    }
}
