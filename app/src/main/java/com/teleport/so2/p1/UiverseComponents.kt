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
            intArrayOf(Color.parseColor("#F5F5F5"), Color.parseColor("#B8B8B8")), null, Shader.TileMode.CLAMP
        )
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val s = (112f * dp).toInt()
        setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec))
    }

    private fun startLoop() {
        if (animator?.isRunning == true) return
        startMs = SystemClock.uptimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = cycleMs; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { onFrameTick?.invoke(SystemClock.uptimeMillis() - startMs); invalidate() }
            start()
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
            edgePaint.alpha = (v * 55f).toInt().coerceIn(0, 255)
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
            setBackgroundColor(Color.parseColor("#0E0E10")); isClickable = true; isFocusable = true
        }
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val loader = HoneycombLoaderView(context)
        box.addView(loader, LinearLayout.LayoutParams((116f * dp).toInt(), (116f * dp).toInt()))
        box.addView(TextView(context).apply {
            text = "TELEPORT PRO"; setTextColor(Color.parseColor("#EAEAEA")); textSize = 13.5f
            letterSpacing = 0.20f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (14f * dp).toInt()
        })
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

class UiverseInsetFieldDrawable(private val dp: Float) : Drawable() {
    private val rect = RectF(); private val clipPath = Path(); private val radius = 25f * dp
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#171717"); style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * dp; color = Color.argb(26, 255, 255, 255)
    }
    private val topEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.4f * dp; color = Color.argb(185, 5, 5, 5)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds); rect.set(bounds)
        clipPath.reset(); clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        shadowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + rect.width() * 0.12f, rect.top + 16f * dp,
            intArrayOf(Color.argb(220, 5, 5, 5), Color.argb(75, 5, 5, 5), Color.TRANSPARENT),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, radius, radius, bgPaint); canvas.drawRect(rect, shadowPaint)
        canvas.drawRoundRect(RectF(rect.left + dp, rect.top + 1.5f * dp, rect.right, rect.bottom), radius, radius, topEdgePaint)
        canvas.restore()
        canvas.drawRoundRect(RectF(rect.left + 0.5f * dp, rect.top + 0.5f * dp, rect.right - 0.5f * dp, rect.bottom - 0.5f * dp), radius, radius, rimPaint)
    }
    override fun setAlpha(a: Int) { bgPaint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { bgPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object UiverseAuthStyles {
    fun cardBackground(dp: Float) = GradientDrawable().apply {
        setColor(Color.parseColor("#171717")); cornerRadius = 25f * dp
        setStroke((1f * dp).toInt().coerceAtLeast(1), Color.parseColor("#242424"))
    }
    fun darkButton(dp: Float, dangerPress: Boolean = false) = StateListDrawable().apply {
        val n = GradientDrawable().apply { setColor(Color.parseColor("#252525")); cornerRadius = 6f * dp }
        val p = GradientDrawable().apply { setColor(if (dangerPress) Color.parseColor("#DC2626") else Color.parseColor("#000000")); cornerRadius = 6f * dp }
        addState(intArrayOf(android.R.attr.state_pressed), p); addState(intArrayOf(), n)
    }
    fun subtlePill(dp: Float) = StateListDrawable().apply {
        val n = GradientDrawable().apply { setColor(Color.parseColor("#171717")); cornerRadius = 14f * dp; setStroke((1f * dp).toInt().coerceAtLeast(1), Color.parseColor("#262626")) }
        val p = GradientDrawable().apply { setColor(Color.parseColor("#252525")); cornerRadius = 14f * dp; setStroke((1f * dp).toInt().coerceAtLeast(1), Color.parseColor("#3A3A3A")) }
        addState(intArrayOf(android.R.attr.state_pressed), p); addState(intArrayOf(), n)
    }
}

class UiverseFieldIconView(context: Context, private val isLock: Boolean) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.65f * dp
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 15.5f * dp
    }
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val s = (20f * dp).toInt(); setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec))
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas); val cx = width * 0.5f; val cy = height * 0.5f
        if (!isLock) {
            val fm = textPaint.fontMetrics
            canvas.drawText("@", cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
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
    private val outerR = 30f * dp; private val innerR = 24f * dp
    private val outerRect = RectF(); private val glassRect = RectF(); private val clipPath = Path()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.15f * dp; color = Color.argb(105, 255, 255, 255)
    }
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val circleBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.85f * dp; color = Color.argb(72, 0, 249, 203)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 11f * dp
    }
    var badgeGlyph: String = "TP"
        set(value) { field = value; invalidate() }
    private var liftProgress = 0f
    private var liftAnim: ValueAnimator? = null

    init {
        setWillNotDraw(false); clipChildren = true; clipToPadding = false
        elevation = 12f * dp; cameraDistance = 9500f * dp
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) { outline.setRoundRect(0, 0, view.width, view.height, outerR) }
        }
        clipToOutline = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        outerRect.set(0f, 0f, w.toFloat(), h.toFloat())
        val pad = 6.5f * dp; glassRect.set(pad, pad, w - pad, h - pad)
        clipPath.reset(); clipPath.addRoundRect(outerRect, outerR, outerR, Path.Direction.CW)
        bgPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(Color.parseColor("#0B6E57"), Color.parseColor("#064436"), Color.parseColor("#05221B")),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        glassFillPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.argb(74, 0, 249, 203), Color.argb(16, 255, 255, 255)), null, Shader.TileMode.CLAMP
        )
    }

    private fun animateLift(target: Float, tiltX: Float, tiltY: Float) {
        liftAnim?.cancel()
        liftAnim = ValueAnimator.ofFloat(liftProgress, target).apply {
            duration = 260L; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { liftProgress = it.animatedValue as Float; invalidate() }; start()
        }
        animate().rotationX(tiltX).rotationY(tiltY)
            .scaleX(if (target > 0f) 0.992f else 1f).scaleY(if (target > 0f) 0.992f else 1f)
            .setDuration(200L).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val nx = ((ev.x / width.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)
                val ny = ((ev.y / height.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f)
                animateLift(1f, -ny * 6.5f, nx * 8.5f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animateLift(0f, 0f, 0f)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save(); canvas.clipPath(clipPath)
        canvas.drawRoundRect(outerRect, outerR, outerR, bgPaint)
        canvas.drawRoundRect(glassRect, innerR, innerR, glassFillPaint)
        canvas.drawRoundRect(glassRect, innerR, innerR, glassBorderPaint)
        val diameters = floatArrayOf(152f, 122f, 94f, 68f, 42f)
        val insets = floatArrayOf(5f, 8f, 13f, 19f, 25f)
        val alphas = intArrayOf(34, 44, 56, 72, 102)
        val w = width.toFloat()
        for (i in diameters.indices) {
            val r = (diameters[i] * 0.5f) * dp; val shift = liftProgress * (i + 1) * 2.2f * dp
            val cx = w - insets[i] * dp - r * 0.72f - shift; val cy = insets[i] * dp + r * 0.72f + shift * 0.45f
            circlePaint.color = Color.argb(alphas[i], 0, 249, 203)
            canvas.drawCircle(cx, cy, r, circlePaint); canvas.drawCircle(cx, cy, r, circleBorderPaint)
            if (i == diameters.lastIndex && badgeGlyph.isNotEmpty()) {
                val fm = badgeTextPaint.fontMetrics
                canvas.drawText(badgeGlyph, cx, cy - (fm.ascent + fm.descent) * 0.5f, badgeTextPaint)
            }
        }
        canvas.restore(); super.onDraw(canvas)
    }
}
