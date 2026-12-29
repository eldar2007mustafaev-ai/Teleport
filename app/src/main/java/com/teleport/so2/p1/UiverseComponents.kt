package com.teleport.so2.p1

import com.teleport.so2.p2.LiquidTheme
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.*



class UiverseInsetFieldDrawable(
    private val dp: Float,
    private val accentColor: Int = Color.parseColor("#E4E4E7")
) : Drawable() {
    private val rect = RectF(); private val clipPath = Path(); private val radius = 24f * dp
    private var isFocusedState = false
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(66, 20, 24, 34); style = Paint.Style.FILL }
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
            intArrayOf(Color.argb(95, 4, 6, 12), Color.argb(30, 4, 6, 12), Color.TRANSPARENT),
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
        val base = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(topCol, botCol)).apply {
            cornerRadius = rDp * dp; setStroke((1.1f * dp).toInt().coerceAtLeast(1), strokeCol)
        }
        val spec = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(72, 255, 255, 255), Color.TRANSPARENT)).apply {
            cornerRadius = rDp * dp
        }
        return LayerDrawable(arrayOf(base, spec)).apply { setLayerInset(1, (1f * dp).toInt(), (1f * dp).toInt(), (1f * dp).toInt(), (20f * dp).toInt()) }
    }


    fun subtleLiquidPill(dp: Float, accent: Int) = StateListDrawable().apply {
        val n = glassLayer(dp, 18f, Color.argb(46, 255, 255, 255), Color.argb(62, 18, 22, 32), Color.argb(95, 255, 255, 255))
        val p = glassLayer(dp, 18f, Color.argb(92, Color.red(accent) / 2 + 125, Color.green(accent) / 2 + 125, Color.blue(accent) / 2 + 125), Color.argb(84, 28, 34, 46), Color.argb(165, 255, 255, 255))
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


class LiquidGlassRimDrawable(
    private val radiusPx: Float,
    private val accentColor: Int,
    private val strong: Boolean = false
) : android.graphics.drawable.Drawable() {
    private val rect = android.graphics.RectF()
    private val glowRect = android.graphics.RectF()
    private val rimPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private val glowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private val topHairPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private var rEff = radiusPx

    fun matches(r: Float, acc: Int, st: Boolean) = radiusPx == r && accentColor == acc && strong == st

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 2f || h <= 2f) return
        val sw = if (strong) 1.75f else 1.15f
        rimPaint.strokeWidth = sw
        glowPaint.strokeWidth = if (strong) 5.5f else 2.6f
        topHairPaint.strokeWidth = 1.2f
        val half = sw * 0.55f
        rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)
        glowRect.set(b.left + 2.5f, b.top + 2.5f, b.right - 2.5f, b.bottom - 2.5f)
        rEff = radiusPx.coerceAtMost(kotlin.math.min(w, h) * 0.5f)

        val ar = android.graphics.Color.red(accentColor)
        val ag = android.graphics.Color.green(accentColor)
        val ab = android.graphics.Color.blue(accentColor)
        val hi = android.graphics.Color.argb(if (strong) 215 else 118, (255 * 0.8f + ar * 0.2f).toInt(), (255 * 0.8f + ag * 0.2f).toInt(), (255 * 0.8f + ab * 0.2f).toInt())
        val mid = android.graphics.Color.argb(if (strong) 55 else 26, 255, 255, 255)
        val lo = android.graphics.Color.argb(if (strong) 140 else 72, ar, ag, ab)

        rimPaint.shader = android.graphics.LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(hi, mid, android.graphics.Color.argb(18, 255, 255, 255), lo),
            floatArrayOf(0f, 0.36f, 0.72f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
        glowPaint.color = android.graphics.Color.argb(if (strong) 34 else 12, ar, ag, ab)
        topHairPaint.shader = android.graphics.LinearGradient(
            rect.left + rEff, rect.top, rect.right - rEff, rect.top,
            intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.argb(if (strong) 145 else 75, 255, 255, 255), android.graphics.Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
    }

    override fun draw(c: android.graphics.Canvas) {
        if (rect.width() <= 1f || rect.height() <= 1f) return
        if (strong) c.drawRoundRect(glowRect, (rEff - 2f).coerceAtLeast(0f), (rEff - 2f).coerceAtLeast(0f), glowPaint)
        c.drawRoundRect(rect, rEff, rEff, rimPaint)
        if (rect.width() > rEff * 2.4f) {
            c.drawLine(rect.left + rEff, rect.top + 0.8f, rect.right - rEff, rect.top + 0.8f, topHairPaint)
        }
    }
    override fun setAlpha(a: Int) { rimPaint.alpha = a; glowPaint.alpha = a }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { rimPaint.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
