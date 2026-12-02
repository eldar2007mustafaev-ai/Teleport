package com.teleport.so2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import java.io.File
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class LiquidTheme(
    val name: String,
    val bgBase: Int,
    val bgDeep1: Int,
    val bgDeep2: Int,
    val accent: Int,
    val accentBright: Int,
    val sec: Int,
    val dotStart: Int,
    val dotEnd: Int
)

data class HdBgOption(val id: String, val label: String, val assetFile: String)
data class ShaderOption(val id: String, val label: String)
data class FontOption(val id: String, val label: String, val assetPath: String)

object LiquidGlassCatalog {
    // Exact 7 IOS27_LIQUID_THEMES from index.html
    val THEMES = listOf(
        LiquidTheme(
            name = StrVault.d(33680, byteArrayOf(96,125,-99,-44,-71,-10,-16,-99,51,20,14,10,-105,57,49,68,107,-103,-33,49,-6,111,13,-62,10,-49,90,43,96,53,58,-47,81,-92,-13,70,83,37,-94,-63,-27,115,48,110,-22,70)),
            bgBase = Color.parseColor("#09090B"),
            bgDeep1 = Color.parseColor("#1C1C1E"),
            bgDeep2 = Color.parseColor("#2C2C2E"),
            accent = Color.parseColor("#D1D1D6"),
            accentBright = Color.parseColor("#F5F5F7"),
            sec = Color.parseColor("#8E8E93"),
            dotStart = Color.parseColor("#D1D1D6"),
            dotEnd = Color.parseColor("#2C2C2E")
        ),
        LiquidTheme(
            name = StrVault.d(33733, byteArrayOf(40,64,88,69,-113,-128,-100,-66,92,73,47,-16,-6,108,32,113,64,-42,89,54,62,14,-118,18,33,51,24,102,116,95,-51,73,13,-15,-46,-42,-38,-2)),
            bgBase = Color.parseColor("#070B16"),
            bgDeep1 = Color.parseColor("#0E172C"),
            bgDeep2 = Color.parseColor("#152342"),
            accent = Color.parseColor("#38BDF8"),
            accentBright = Color.parseColor("#9CD8F0"),
            sec = Color.parseColor("#2563EB"),
            dotStart = Color.parseColor("#E0F2FE"),
            dotEnd = Color.parseColor("#38BDF8")
        ),
        LiquidTheme(
            name = StrVault.d(33786, byteArrayOf(-106,60,107,-100,35,27,-10,-56,-70,-128,-49,-35,98,37,12,-125,-70,59,28,-32,16,-56,31,-59,-1,-117,122,3,47,-58,21,72,28,-12,126,79,-108,-8,-35,60,-63)),
            bgBase = Color.parseColor("#14070B"),
            bgDeep1 = Color.parseColor("#220B12"),
            bgDeep2 = Color.parseColor("#30101A"),
            accent = Color.parseColor("#FF453A"),
            accentBright = Color.parseColor("#FFA19B"),
            sec = Color.parseColor("#E11D48"),
            dotStart = Color.parseColor("#FF453A"),
            dotEnd = Color.parseColor("#E11D48")
        ),
        LiquidTheme(
            name = StrVault.d(33839, byteArrayOf(-31,115,-30,-128,-11,2,36,-119,29,50,-124,81,121,-41,20,80,-27,89,-20,39,15,113,-122,-125,81,-24,87,-103,-21,87,76,-114,-83,-56)),
            bgBase = Color.parseColor("#060D1A"),
            bgDeep1 = Color.parseColor("#0B172E"),
            bgDeep2 = Color.parseColor("#112344"),
            accent = Color.parseColor("#60A5FA"),
            accentBright = Color.parseColor("#BFDBFE"),
            sec = Color.parseColor("#1D4ED8"),
            dotStart = Color.parseColor("#60A5FA"),
            dotEnd = Color.parseColor("#1D4ED8")
        ),
        LiquidTheme(
            name = StrVault.d(33892, byteArrayOf(-35,-12,-11,-110,-54,-108,-112,35,-38,84,-120,79,18,69,58,124,-56,34,-23,105,-12,83,-34,-31,-78,51,-2,-5,112,117,-49,-119,52,-56,4,67,34,-22,21,68,107,-1,78,11,6)),
            bgBase = Color.parseColor("#05130F"),
            bgDeep1 = Color.parseColor("#0A211A"),
            bgDeep2 = Color.parseColor("#0F3026"),
            accent = Color.parseColor("#30D158"),
            accentBright = Color.parseColor("#86EFAC"),
            sec = Color.parseColor("#059669"),
            dotStart = Color.parseColor("#30D158"),
            dotEnd = Color.parseColor("#059669")
        ),
        LiquidTheme(
            name = StrVault.d(33945, byteArrayOf(-49,89,95,-23,-2,-15,-122,127,109,-62,-52,-7,87,-58,123,117,110,118,53,-117,-4,90,20,68,-88,98,-110,-85,14,34,90,-76,-36,-6,69,2,-80,69,-54,48,-85,-21,42,-28,35,61,84,-99,-68,11)),
            bgBase = Color.parseColor("#0F091C"),
            bgDeep1 = Color.parseColor("#1A1030"),
            bgDeep2 = Color.parseColor("#251745"),
            accent = Color.parseColor("#C084FC"),
            accentBright = Color.parseColor("#E9D5FF"),
            sec = Color.parseColor("#7C3AED"),
            dotStart = Color.parseColor("#C084FC"),
            dotEnd = Color.parseColor("#7C3AED")
        ),
        LiquidTheme(
            name = StrVault.d(33998, byteArrayOf(98,52,-15,14,-66,-89,-64,60,-51,-121,110,4,119,-76,-85,-30,-80,79,61,-59,-49,-40,-13,25,-126,110,37,13,-61,26,-28,84,56,-53,-69,-118,-95,-35,18,16,-127)),
            bgBase = Color.parseColor("#140E05"),
            bgDeep1 = Color.parseColor("#241909"),
            bgDeep2 = Color.parseColor("#33240D"),
            accent = Color.parseColor("#FBBF24"),
            accentBright = Color.parseColor("#FDE68A"),
            sec = Color.parseColor("#D97706"),
            dotStart = Color.parseColor("#FBBF24"),
            dotEnd = Color.parseColor("#D97706")
        )
    )

    val HD_BGS = listOf(
        HdBgOption("off", StrVault.d(34051, byteArrayOf(49,-65,-87,-65,-38,-108,63,-96)), ""),
        HdBgOption("carbon", StrVault.d(34104, byteArrayOf(34,99,110,-86,119,20,-84,-14,50,-103,-13,38)), "hd_bg/bg_carbon.png"),
        HdBgOption("grid", StrVault.d(34157, byteArrayOf(14,30,-50,99,83,31,-118,97,-3,29)), "hd_bg/bg_cyber_grid.png"),
        HdBgOption("aurora", StrVault.d(34210, byteArrayOf(-85,25,-35,-16,59,81,-17,34,-19,-117,-8,122)), "hd_bg/bg_liquid_aurora.png"),
        HdBgOption("hex", StrVault.d(34263, byteArrayOf(-8,-35,-114,-51,121,-42,3,11,78,94)), "hd_bg/bg_obsidian_hex.png"),
        HdBgOption("mesh", StrVault.d(34316, byteArrayOf(30,-36,-48,-79,120,79,65,105,-108,82)), "hd_bg/bg_titanium_mesh.png")
    )

    val SHADERS = listOf(
        ShaderOption("off", StrVault.d(34369, byteArrayOf(2,60,-43,-95,99,-30,-3,-14))),
        ShaderOption("aurora", StrVault.d(34422, byteArrayOf(88,-10,-114,-113,-46,107,111,-33,-86,-68,62,-43))),
        ShaderOption("scanline", StrVault.d(34475, byteArrayOf(27,-61,-98,-88,13,127,-52,84))),
        ShaderOption("prism", StrVault.d(34528, byteArrayOf(31,51,-28,-32,-123,83,77,101,116,-59,117,-109)))
    )

    val FONTS = listOf(
        FontOption("sans", "M3", "fonts/so2_sans.ttf"),
        FontOption("mono", "Mono", "fonts/so2_mono.ttf"),
        FontOption("display", "Bold", "fonts/so2_display.ttf")
    )

    fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun clipRounded(view: View, radiusPx: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (v.width > 0 && v.height > 0) {
                    val r = radiusPx.coerceAtMost(min(v.width, v.height) * 0.5f)
                    outline.setRoundRect(0, 0, v.width, v.height, r)
                }
            }
        }
        view.clipToOutline = true
    }
}

enum class GlassKind {
    SURFACE,    // .liquid-glass-surface
    CARD,       // .character-card, .pro-slider-row, .toggle-row, .preset-pill, .pixel-tile
    ACTIVE,     // .btn-main, .liquid-glass-btn, .character-card.active
    BTN_DARK,   // .btn-dark, .shizuku-status-pill, .acc-chevron
    DANGER,     // .btn-danger, .hub-action-pill.engine-on-stop
    SPHERE,     // .acc-icon, .header-avatar-holder, .icon-circle-action, .pro-slider-pill
    NAV_BAR,    // .bottom-nav-bar
    NAV_LENS,   // .nav-liquid-lens
    CHIP,       // .badge-chip, .tweak-mini-tag
    M3_CHIP,    // .m3-chip-btn
    PREVIEW_BOX // .preview-stage-box
}

/**
 * Exact 1-to-1 CSS Liquid Glass drawable matching index.html variables & borders.
 */
class LiquidGlassDrawable(
    private val theme: LiquidTheme,
    private val kind: GlassKind,
    private val radiusPx: Float,
    private val strokePx: Float = 2f
) : Drawable() {

    private val rect = RectF()
    private val borderRect = RectF()
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }

    private var lastW = 0f
    private var lastH = 0f

    private fun rebuildShaders(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        lastW = w
        lastH = h

        val accent = theme.accent
        val sec = theme.sec
        basePaint.shader = null
        tintPaint.shader = null
        sheenPaint.shader = null
        basePaint.color = Color.TRANSPARENT

        when (kind) {
            GlassKind.SURFACE -> {
                basePaint.color = Color.argb(48, 12, 16, 26)
                tintPaint.shader = LinearGradient(
                    0f, 0f, w * 0.72f, h,
                    intArrayOf(
                        Color.argb(34, 255, 255, 255),
                        Color.argb(10, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.10f),
                        Color.argb(48, 8, 12, 22)
                    ),
                    floatArrayOf(0f, 0.38f, 0.74f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, w * 0.56f, h * 0.56f,
                    intArrayOf(
                        Color.argb(46, 255, 255, 255),
                        Color.argb(10, 255, 255, 255),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.26f, 0.56f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(115, 255, 255, 255),
                        Color.argb(46, 255, 255, 255),
                        Color.argb(36, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.36f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.CARD -> {
                basePaint.color = Color.argb(36, 12, 16, 28)
                tintPaint.shader = LinearGradient(
                    0f, 0f, w * 0.75f, h,
                    intArrayOf(
                        Color.argb(26, 255, 255, 255),
                        Color.argb(7, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.08f)
                    ),
                    floatArrayOf(0f, 0.46f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(92, 255, 255, 255), Color.argb(32, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.ACTIVE -> {
                basePaint.color = Color.argb(54, 14, 20, 34)
                tintPaint.shader = RadialGradient(
                    w * 0.20f, h * 0.14f, (w.coerceAtLeast(h) * 1.25f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(82, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.38f),
                        LiquidGlassCatalog.withAlpha(sec, 0.34f)
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.46f,
                    intArrayOf(Color.argb(42, 255, 255, 255), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(176, 255, 255, 255), LiquidGlassCatalog.withAlpha(accent, 0.56f)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.BTN_DARK -> {
                basePaint.color = Color.argb(46, 10, 14, 26)
                tintPaint.shader = RadialGradient(
                    w * 0.22f, h * 0.16f, (w.coerceAtLeast(h) * 1.25f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(48, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.12f),
                        Color.argb(44, 10, 14, 26)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(96, 255, 255, 255), Color.argb(34, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.DANGER -> {
                basePaint.color = Color.argb(92, 118, 20, 28)
                tintPaint.shader = RadialGradient(
                    w * 0.22f, h * 0.15f, (w.coerceAtLeast(h) * 1.25f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(82, 255, 255, 255),
                        Color.argb(122, 255, 69, 58),
                        Color.argb(132, 190, 18, 60)
                    ),
                    floatArrayOf(0f, 0.54f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(198, 255, 130, 122), Color.argb(145, 255, 69, 58)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.SPHERE -> {
                basePaint.color = Color.argb(48, 16, 22, 34)
                tintPaint.shader = RadialGradient(
                    w * 0.28f, h * 0.20f, (w.coerceAtLeast(h) * 0.92f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(115, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.36f),
                        LiquidGlassCatalog.withAlpha(sec, 0.30f)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(176, 255, 255, 255), LiquidGlassCatalog.withAlpha(accent, 0.46f)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.NAV_BAR -> {
                basePaint.color = Color.argb(165, 14, 18, 28)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(38, 255, 255, 255),
                        Color.argb(48, 18, 24, 40),
                        LiquidGlassCatalog.withAlpha(sec, 0.14f)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(115, 255, 255, 255), Color.argb(38, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.NAV_LENS -> {
                basePaint.color = Color.argb(34, 255, 255, 255)
                tintPaint.shader = RadialGradient(
                    w * 0.50f, h * 0.12f, (w.coerceAtLeast(h) * 1.20f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(72, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.26f),
                        LiquidGlassCatalog.withAlpha(sec, 0.18f)
                    ),
                    floatArrayOf(0f, 0.54f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(188, 255, 255, 255), Color.argb(96, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.CHIP -> {
                basePaint.color = LiquidGlassCatalog.withAlpha(accent, 0.22f)
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(128, 255, 255, 255), Color.argb(92, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.M3_CHIP -> {
                basePaint.color = LiquidGlassCatalog.withAlpha(accent, 0.12f)
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(LiquidGlassCatalog.withAlpha(accent, 0.45f), LiquidGlassCatalog.withAlpha(accent, 0.28f)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.PREVIEW_BOX -> {
                basePaint.color = Color.argb(122, 8, 12, 24)
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(82, 255, 255, 255), Color.argb(60, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w != lastW || h != lastH) rebuildShaders(w, h)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        if (w != lastW || h != lastH) rebuildShaders(w, h)

        val r = radiusPx.coerceAtMost(min(w, h) * 0.5f)
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        if (basePaint.color != Color.TRANSPARENT) {
            canvas.drawRoundRect(rect, r, r, basePaint)
        }
        if (tintPaint.shader != null) {
            canvas.drawRoundRect(rect, r, r, tintPaint)
        }
        if (sheenPaint.shader != null) {
            canvas.drawRoundRect(rect, r, r, sheenPaint)
        }
        val half = strokePx * 0.5f
        borderRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half)
        canvas.drawRoundRect(borderRect, (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f), borderPaint)
        if (kind == GlassKind.SURFACE || kind == GlassKind.ACTIVE) {
            val rimInset = r.coerceAtLeast(strokePx * 2f)
            if (rect.width() > rimInset * 2.2f) {
                val prevCol = borderPaint.color
                val prevSh = borderPaint.shader
                borderPaint.shader = null
                borderPaint.color = Color.argb(if (kind == GlassKind.ACTIVE) 54 else 28, 255, 255, 255)
                canvas.drawLine(rect.left + rimInset, rect.top + strokePx, rect.right - rimInset, rect.top + strokePx, borderPaint)
                borderPaint.color = prevCol
                borderPaint.shader = prevSh
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Exact #animatedBgLayer: 135deg theme gradient + 3 radial glowing orbs (10%/-10%, 90%/110%, 60%/40%)
 */
class AnimatedBgView(context: Context, private var theme: LiquidTheme) : View(context) {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb1Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb2Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb3Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var wCache = 0
    private var hCache = 0

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        wCache = 0
        invalidate()
    }

    private fun buildShaders(w: Float, h: Float) {
        basePaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(theme.bgBase, theme.bgDeep1, theme.bgDeep2),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        val r1 = (w.coerceAtLeast(h) * 0.65f).coerceAtLeast(1f)
        orb1Paint.shader = RadialGradient(
            w * 0.10f, -h * 0.08f, r1,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.accent, 0.35f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f),
            Shader.TileMode.CLAMP
        )
        orb2Paint.shader = RadialGradient(
            w * 0.90f, h * 1.08f, r1,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.sec, 0.30f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f),
            Shader.TileMode.CLAMP
        )
        orb3Paint.shader = RadialGradient(
            w * 0.60f, h * 0.40f, (w.coerceAtLeast(h) * 0.58f).coerceAtLeast(1f),
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.accent, 0.15f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.62f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        if (width != wCache || height != hCache) {
            wCache = width
            hCache = height
            buildShaders(width.toFloat(), height.toFloat())
        }
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, basePaint)
        canvas.drawRect(0f, 0f, w, h, orb1Paint)
        canvas.drawRect(0f, 0f, w, h, orb2Paint)
        canvas.drawRect(0f, 0f, w, h, orb3Paint)
    }
}

/**
 * Exact #hdBgLayer (opacity 0.38 cover crop) + #hdTintLayer (radial accent tint)
 */
class HdBgView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var bitmap: Bitmap? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val drawMatrix = Matrix()
    private var tintW = 0
    private var tintH = 0

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        visibility = GONE
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        tintW = 0
        invalidate()
    }

    fun setBgAsset(assetFile: String) {
        if (assetFile.isEmpty()) {
            bitmap = null
            visibility = GONE
            invalidate()
            return
        }
        try {
            context.assets.open(assetFile).use { stream ->
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                bitmap = BitmapFactory.decodeStream(stream, null, opts)
            }
            visibility = VISIBLE
            invalidate()
        } catch (_: Throwable) {
            bitmap = null
            visibility = GONE
        }
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap ?: return
        if (width <= 0 || height <= 0 || bmp.width <= 0 || bmp.height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val scale = (w / bmp.width).coerceAtLeast(h / bmp.height)
        val dx = (w - bmp.width * scale) * 0.5f
        val dy = (h - bmp.height * scale) * 0.5f
        drawMatrix.reset()
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate(dx, dy)
        bmpPaint.alpha = 98 // Exact 0.38 opacity from #hdBgLayer.active
        canvas.drawBitmap(bmp, drawMatrix, bmpPaint)

        if (tintW != width || tintH != height) {
            tintW = width
            tintH = height
            tintPaint.shader = RadialGradient(
                w * 0.25f, h * 0.20f, (w.coerceAtLeast(h) * 0.85f).coerceAtLeast(1f),
                intArrayOf(
                    LiquidGlassCatalog.withAlpha(theme.accent, 0.28f),
                    LiquidGlassCatalog.withAlpha(theme.sec, 0.14f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.48f, 0.82f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, tintPaint)
    }
}

/**
 * Exact #shaderFxLayer GPU Shaders: aurora (18s conic spin), scanline (4dp lines), prism (8s drift)
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object AgslShaderBridge {
    fun create(src: String): Shader = RuntimeShader(src)

    fun updateUniforms(shader: Shader, w: Float, h: Float, phase: Float, accent: Int, sec: Int) {
        val rs = shader as? RuntimeShader ?: return
        rs.setFloatUniform("uRes", w, h)
        rs.setFloatUniform("uTime", phase)
        rs.setFloatUniform("uColA", Color.red(accent) / 255f, Color.green(accent) / 255f, Color.blue(accent) / 255f)
        rs.setFloatUniform("uColB", Color.red(sec) / 255f, Color.green(sec) / 255f, Color.blue(sec) / 255f)
    }
}

class ShaderFxView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var shaderId: String = "off"
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scanLinePaint = Paint()
    private val shaderMatrix = Matrix()
    private var cachedMode = ""
    private var cachedW = 0
    private var cachedH = 0
    private val density = context.resources.displayMetrics.density
    private var agslShader: Shader? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        visibility = GONE
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        cachedMode = ""
        agslShader = null
        invalidate()
    }

    fun setShaderMode(id: String) {
        shaderId = id
        cachedMode = ""
        agslShader = null
        animator?.cancel()
        animator = null

        if (id == "off") {
            visibility = GONE
            return
        }
        visibility = VISIBLE
        if (id == "scanline" && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            invalidate()
            return
        }
        val dur = when (id) {
            "aurora" -> 16000L
            "prism" -> 9000L
            else -> 12000L
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur
            repeatCount = ValueAnimator.INFINITE
            repeatMode = if (id == "prism") ValueAnimator.REVERSE else ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        invalidate()
    }

    fun pause() {
        animator?.pause()
    }

    fun resume() {
        if (shaderId != "off") animator?.resume()
    }

    fun release() {
        animator?.cancel()
        animator = null
        agslShader = null
    }

    private fun buildAgslIfSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            val src = when (shaderId) {
                "aurora" -> """
                    uniform float2 uRes;
                    uniform float uTime;
                    uniform float3 uColA;
                    uniform float3 uColB;
                    half4 main(float2 fragCoord) {
                        float2 uv = fragCoord / max(uRes, float2(1.0));
                        float t = uTime * 6.2831853;
                        float w1 = sin(uv.x * 4.2 + t + sin(uv.y * 3.1 - t * 0.7)) * 0.5 + 0.5;
                        float w2 = cos(uv.y * 5.0 - t * 0.85 + cos(uv.x * 2.8 + t * 0.5)) * 0.5 + 0.5;
                        float ribbon = pow(w1 * w2, 1.45);
                        float caustic = pow(max(0.0, sin((uv.x + uv.y) * 9.0 - t * 1.4)), 6.0) * 0.16;
                        float3 col = mix(uColA, uColB, w2) + float3(caustic);
                        float alpha = clamp(ribbon * 0.34 + caustic * 0.5, 0.0, 0.36);
                        return half4(col * alpha, alpha);
                    }
                """.trimIndent()
                "prism" -> """
                    uniform float2 uRes;
                    uniform float uTime;
                    uniform float3 uColA;
                    uniform float3 uColB;
                    half4 main(float2 fragCoord) {
                        float2 uv = fragCoord / max(uRes, float2(1.0));
                        float t = uTime * 3.1415926;
                        float diag = uv.x * 0.85 + uv.y * 0.55 - 0.55 + sin(t) * 0.24;
                        float band = exp(-diag * diag * 18.0);
                        float r = exp(-pow(diag - 0.028, 2.0) * 26.0);
                        float g = exp(-pow(diag, 2.0) * 26.0);
                        float b = exp(-pow(diag + 0.028, 2.0) * 26.0);
                        float3 disp = float3(r, g, b) * 0.55 + mix(uColA, uColB, uv.y) * band * 0.75;
                        float shimmer = pow(max(0.0, sin(uv.x * 16.0 - uv.y * 10.0 + t * 2.0)), 8.0) * 0.12;
                        float3 col = clamp(disp + float3(shimmer), 0.0, 1.0);
                        float alpha = clamp(band * 0.28 + shimmer * 0.45, 0.0, 0.32);
                        return half4(col * alpha, alpha);
                    }
                """.trimIndent()
                "scanline" -> """
                    uniform float2 uRes;
                    uniform float uTime;
                    uniform float3 uColA;
                    uniform float3 uColB;
                    half4 main(float2 fragCoord) {
                        float2 uv = fragCoord / max(uRes, float2(1.0));
                        float scan = step(0.55, fract(fragCoord.y * 0.24));
                        float sweepY = fract(uTime);
                        float beam = exp(-pow((uv.y - sweepY) * 9.0, 2.0));
                        float3 col = mix(uColA, uColB, beam);
                        float alpha = clamp(scan * 0.08 + beam * 0.16, 0.0, 0.22);
                        return half4(col * alpha, alpha);
                    }
                """.trimIndent()
                else -> return false
            }
            val rs = AgslShaderBridge.create(src)
            agslShader = rs
            paint.shader = rs
            true
        } catch (_: Throwable) {
            agslShader = null
            false
        }
    }

    private fun rebuildShader(w: Float, h: Float) {
        cachedMode = shaderId
        cachedW = width
        cachedH = height
        if (buildAgslIfSupported()) {
            return
        }
        when (shaderId) {
            "aurora" -> {
                paint.shader = SweepGradient(
                    w * 0.5f, h * 0.45f,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(theme.accent, 0.34f),
                        Color.TRANSPARENT,
                        LiquidGlassCatalog.withAlpha(theme.sec, 0.30f),
                        Color.TRANSPARENT,
                        LiquidGlassCatalog.withAlpha(theme.accent, 0.34f)
                    ),
                    floatArrayOf(0f, 0.30f, 0.50f, 0.70f, 1f)
                )
            }
            "prism" -> {
                paint.shader = LinearGradient(
                    -w * 0.2f, 0f, w * 1.2f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(theme.accent, 0.30f),
                        Color.TRANSPARENT,
                        LiquidGlassCatalog.withAlpha(theme.sec, 0.30f),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.40f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            "scanline" -> {
                paint.shader = null
                scanLinePaint.color = LiquidGlassCatalog.withAlpha(theme.accent, 0.14f)
                scanLinePaint.strokeWidth = (1f * density).coerceAtLeast(1f)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (shaderId == "off" || width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (cachedMode != shaderId || cachedW != width || cachedH != height) {
            rebuildShader(w, h)
        }
        val activeAgsl = agslShader
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activeAgsl != null) {
            AgslShaderBridge.updateUniforms(activeAgsl, w, h, phase, theme.accent, theme.sec)
            canvas.drawRect(0f, 0f, w, h, paint)
            return
        }
        when (shaderId) {
            "aurora" -> {
                shaderMatrix.reset()
                shaderMatrix.setRotate(phase * 360f, w * 0.5f, h * 0.45f)
                paint.shader?.setLocalMatrix(shaderMatrix)
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            "prism" -> {
                val dx = (phase - 0.5f) * w * 0.22f
                val dy = (phase - 0.5f) * h * 0.12f
                shaderMatrix.reset()
                shaderMatrix.setTranslate(dx, dy)
                paint.shader?.setLocalMatrix(shaderMatrix)
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            "scanline" -> {
                val step = (4f * density).coerceAtLeast(4f)
                var y = 0f
                while (y < h) {
                    canvas.drawLine(0f, y, w, y, scanLinePaint)
                    y += step
                }
            }
        }
    }
}

/**
 * Exact 1-to-1 Native Canvas replica of #gyroRadarWrap SVG radar in index.html
 */
class GyroRadarView(context: Context, private var theme: LiquidTheme) : View(context) {
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val spinRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val midRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private var spinDeg = 0f
    private var spinAnim: ValueAnimator? = null
    private var pitchDeg = 0f
    private var rollDeg = 0f
    private var cachedR = 0f

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        startSpin(16000L)
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        cachedR = 0f
        invalidate()
    }

    fun updateOrientation(pitch: Float, roll: Float) {
        pitchDeg = pitch
        rollDeg = roll
        invalidate()
    }

    fun triggerCalibrationBurst() {
        pitchDeg = 0f
        rollDeg = 0f
        startSpin(900L)
        postDelayed({ startSpin(16000L) }, 650L)
    }

    private fun startSpin(durMs: Long) {
        spinAnim?.cancel()
        spinAnim = ValueAnimator.ofFloat(spinDeg, spinDeg + 360f).apply {
            duration = durMs
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                spinDeg = (it.animatedValue as Float) % 360f
                if (isShown) invalidate()
            }
            start()
        }
    }

    fun pause() { spinAnim?.pause() }
    fun resume() { spinAnim?.resume() }
    fun release() { spinAnim?.cancel(); spinAnim = null }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val s = min(width, height).toFloat() / 200f
        val cx = width * 0.5f
        val cy = height * 0.5f

        if (cachedR != s) {
            cachedR = s
            glowPaint.shader = RadialGradient(
                cx, cy, (88f * s).coerceAtLeast(1f),
                intArrayOf(
                    LiquidGlassCatalog.withAlpha(theme.accent, 0.36f),
                    LiquidGlassCatalog.withAlpha(theme.sec, 0.10f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
            outerRingPaint.color = Color.argb(56, 255, 255, 255)
            outerRingPaint.strokeWidth = 1.5f * s

            spinRingPaint.color = LiquidGlassCatalog.withAlpha(theme.accentBright, 0.85f)
            spinRingPaint.strokeWidth = 1.8f * s
            spinRingPaint.pathEffect = DashPathEffect(floatArrayOf(22f * s, 14f * s, 6f * s, 14f * s), 0f)

            midRingPaint.color = Color.argb(46, 255, 255, 255)
            midRingPaint.strokeWidth = 1.2f * s
            midRingPaint.pathEffect = DashPathEffect(floatArrayOf(4f * s, 5f * s), 0f)

            innerRingPaint.color = LiquidGlassCatalog.withAlpha(theme.accent, 0.55f)
            innerRingPaint.strokeWidth = 1.4f * s

            axisPaint.color = Color.argb(52, 255, 255, 255)
            axisPaint.strokeWidth = 1.1f * s

            horizonPaint.color = theme.accentBright
            horizonPaint.strokeWidth = 2.4f * s

            dotHaloPaint.color = LiquidGlassCatalog.withAlpha(theme.accent, 0.32f)
            dotStrokePaint.color = Color.WHITE
            dotStrokePaint.strokeWidth = 1.8f * s
        }

        // Glow + concentric circles
        canvas.drawCircle(cx, cy, 88f * s, glowPaint)
        canvas.drawCircle(cx, cy, 84f * s, outerRingPaint)

        // Rotating dashed ring
        canvas.save()
        canvas.rotate(spinDeg, cx, cy)
        canvas.drawCircle(cx, cy, 72f * s, spinRingPaint)
        canvas.restore()

        canvas.drawCircle(cx, cy, 48f * s, midRingPaint)
        canvas.drawCircle(cx, cy, 22f * s, innerRingPaint)

        // Axes
        canvas.drawLine(cx - 84f * s, cy, cx + 84f * s, cy, axisPaint)
        canvas.drawLine(cx, cy - 84f * s, cx, cy + 84f * s, axisPaint)

        // Tilting horizon lines
        canvas.save()
        canvas.rotate(rollDeg.coerceIn(-45f, 45f), cx, cy)
        canvas.drawLine(cx - 58f * s, cy, cx - 22f * s, cy, horizonPaint)
        canvas.drawLine(cx + 22f * s, cy, cx + 58f * s, cy, horizonPaint)
        canvas.restore()

        // Moving reticle dot
        val dx = (rollDeg * 1.1f).coerceIn(-46f, 46f) * s
        val dy = (pitchDeg * 1.1f).coerceIn(-46f, 46f) * s
        canvas.drawCircle(cx + dx, cy + dy, 10f * s, dotHaloPaint)
        canvas.drawCircle(cx + dx, cy + dy, 10f * s, dotStrokePaint)
        canvas.drawCircle(cx + dx, cy + dy, 3.5f * s, dotCorePaint)
    }
}

/**
 * Exact 1-to-1 Native Canvas replica of #touchTestCanvas in index.html
 */
class TouchTestCanvasView(
    context: Context,
    private var accentBright: Int,
    private val onTouchCoords: (Int, Int) -> Unit
) : View(context) {
    private val trail = ArrayList<Pair<Float, Float>>(24)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val density = context.resources.displayMetrics.density

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun clearTrail() {
        trail.clear()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val x = event.x.coerceIn(0f, width.toFloat())
                val y = event.y.coerceIn(0f, height.toFloat())
                trail.add(x to y)
                if (trail.size > 20) trail.removeAt(0)
                onTouchCoords(x.toInt(), y.toInt())
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = trail.size
        for (i in 0 until n) {
            val (px, py) = trail[i]
            val frac = (i + 1).toFloat() / n.toFloat()
            dotPaint.color = LiquidGlassCatalog.withAlpha(accentBright, frac * 0.92f)
            val rad = (4f + frac * 4.5f) * density
            canvas.drawCircle(px, py, rad, dotPaint)
            if (i == n - 1) {
                ringPaint.color = Color.WHITE
                canvas.drawCircle(px, py, rad + 3f * density, ringPaint)
            }
        }
    }
}

/**
 * Exact 1-to-1 Native Canvas replica of .stretch-dashed-outer + .stretch-solid-inner
 */
class StretchPreviewBoxView(context: Context, private var theme: LiquidTheme) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(118, 255, 255, 255)
    }
    private val innerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val plusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val outerRect = RectF()
    private val innerRect = RectF()
    private var innerWidthDp = 162f
    private var anim: ValueAnimator? = null

    init {
        outerPaint.strokeWidth = 1.5f * density
        outerPaint.pathEffect = DashPathEffect(floatArrayOf(8f * density, 6f * density), 0f)
        innerStrokePaint.strokeWidth = 1.5f * density
        plusPaint.textSize = 20f * density
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        invalidate()
    }

    fun setRatio(ratio: String, animate: Boolean) {
        val target = when (ratio) {
            "1:1" -> 122f
            "5:4" -> 142f
            "PAD-WIDE" -> 136f
            "4:3" -> 162f
            "3:2" -> 178f
            "16:10" -> 190f
            "16:9" -> 204f
            "SHRINK-84" -> 182f
            "21:9" -> 214f
            else -> 168f
        }
        anim?.cancel()
        if (animate) {
            anim = ValueAnimator.ofFloat(innerWidthDp, target).apply {
                duration = 200L
                addUpdateListener {
                    innerWidthDp = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            innerWidthDp = target
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val cx = width * 0.5f
        val cy = height * 0.5f
        val ow = (220f * density).coerceAtMost(width - 24f * density)
        val oh = (114f * density).coerceAtMost(height - 20f * density)
        val iw = (innerWidthDp * density).coerceAtMost(ow)

        outerRect.set(cx - ow * 0.5f, cy - oh * 0.5f, cx + ow * 0.5f, cy + oh * 0.5f)
        canvas.drawRoundRect(outerRect, 12f * density, 12f * density, outerPaint)

        innerRect.set(cx - iw * 0.5f, cy - oh * 0.5f, cx + iw * 0.5f, cy + oh * 0.5f)
        innerFillPaint.shader = RadialGradient(
            innerRect.left + iw * 0.2f, innerRect.top + oh * 0.14f, iw.coerceAtLeast(oh) * 1.25f,
            intArrayOf(
                Color.argb(82, 255, 255, 255),
                LiquidGlassCatalog.withAlpha(theme.accent, 0.36f),
                LiquidGlassCatalog.withAlpha(theme.sec, 0.32f)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, 10f * density, 10f * density, innerFillPaint)
        canvas.drawRoundRect(innerRect, 10f * density, 10f * density, innerStrokePaint)

        val fm = plusPaint.fontMetrics
        val ty = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText("+", cx, ty, plusPaint)
    }
}

/**
 * Circular Avatar View: draws saved gallery photo OR emoji / letter inside the glossy sphere
 */
class CircularAvatarView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var bitmap: Bitmap? = null
    private var labelText: String = "P"
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val drawMatrix = Matrix()

    init {
        setAvatarSphereBackground()
    }

    private fun setAvatarSphereBackground() {
        val stroke = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1.1f, resources.displayMetrics)
        background = LiquidGlassDrawable(theme, GlassKind.SPHERE, 999f, stroke)
        LiquidGlassCatalog.clipRounded(this, 999f)
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        setAvatarSphereBackground()
        invalidate()
    }

    fun setAvatar(imageFile: File?, fallbackText: String) {
        labelText = fallbackText.ifEmpty { "P" }
        bitmap = if (imageFile != null && imageFile.exists() && imageFile.length() > 64) {
            try {
                BitmapFactory.decodeFile(imageFile.absolutePath)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap
        if (bmp != null && width > 0 && height > 0 && bmp.width > 0 && bmp.height > 0) {
            val scale = (width.toFloat() / bmp.width).coerceAtLeast(height.toFloat() / bmp.height)
            val dx = (width - bmp.width * scale) * 0.5f
            val dy = (height - bmp.height * scale) * 0.5f
            drawMatrix.reset()
            drawMatrix.setScale(scale, scale)
            drawMatrix.postTranslate(dx, dy)
            canvas.drawBitmap(bmp, drawMatrix, bmpPaint)
            return
        }
        textPaint.textSize = (min(width, height) * 0.42f).coerceAtLeast(24f)
        val fm = textPaint.fontMetrics
        val ty = height * 0.5f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(labelText, width * 0.5f, ty, textPaint)
    }
}

/**
 * Exact Vector Icons matching every SVG in index.html:
 * 0..4 = Bottom Nav (Главное, Экран «T», Бустер, Гироскоп, Профиль)
 * 5 = Image (Фон), 6 = Star (Шейдер), 7 = Font (Шрифт)
 */
class VectorNavIconView(context: Context, private val iconIdx: Int) : View(context) {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val r = RectF()
    private val path = Path()

    var iconColor: Int = Color.argb(215, 255, 255, 255)
        set(value) {
            if (field != value) {
                field = value
                strokePaint.color = value
                fillPaint.color = value
                invalidate()
            }
        }

    init {
        strokePaint.color = iconColor
        fillPaint.color = iconColor
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val s = min(width, height).toFloat() / 24f
        strokePaint.strokeWidth = (2.0f * s).coerceAtLeast(2.0f)
        val ox = (width - 24f * s) * 0.5f
        val oy = (height - 24f * s) * 0.5f
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(s, s)

        when (iconIdx) {
            0 -> { // Главное: 2x2 rounded grid
                r.set(3f, 3f, 10f, 10f); canvas.drawRoundRect(r, 1.5f, 1.5f, strokePaint)
                r.set(14f, 3f, 21f, 10f); canvas.drawRoundRect(r, 1.5f, 1.5f, strokePaint)
                r.set(3f, 14f, 10f, 21f); canvas.drawRoundRect(r, 1.5f, 1.5f, strokePaint)
                r.set(14f, 14f, 21f, 21f); canvas.drawRoundRect(r, 1.5f, 1.5f, strokePaint)
            }
            1 -> { // Экран «T»
                r.set(3f, 5f, 21f, 19f); canvas.drawRoundRect(r, 2f, 2f, strokePaint)
                canvas.drawLine(8f, 9f, 16f, 9f, strokePaint)
                canvas.drawLine(8f, 15f, 16f, 15f, strokePaint)
            }
            2 -> { // Бустер: gear
                canvas.drawCircle(12f, 12f, 3.1f, strokePaint)
                canvas.drawCircle(12f, 12f, 6.8f, strokePaint)
                for (a in 0 until 8) {
                    val rad = Math.toRadians(a * 45.0)
                    val x1 = (12.0 + cos(rad) * 6.8).toFloat()
                    val y1 = (12.0 + sin(rad) * 6.8).toFloat()
                    val x2 = (12.0 + cos(rad) * 9.5).toFloat()
                    val y2 = (12.0 + sin(rad) * 9.5).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
            }
            3 -> { // Гироскоп: orbital sphere + tilted ring + dot
                canvas.drawCircle(12f, 12f, 8f, strokePaint)
                canvas.save()
                canvas.rotate(-30f, 12f, 12f)
                r.set(4f, 8.8f, 20f, 15.2f)
                canvas.drawOval(r, strokePaint)
                canvas.restore()
                canvas.drawCircle(12f, 12f, 1.8f, fillPaint)
            }
            4 -> { // Профиль: user silhouette
                canvas.drawCircle(12f, 8f, 4f, strokePaint)
                path.reset()
                path.moveTo(4f, 20f)
                path.cubicTo(4f, 16f, 8f, 14f, 12f, 14f)
                path.cubicTo(16f, 14f, 20f, 16f, 20f, 20f)
                canvas.drawPath(path, strokePaint)
            }
            5 -> { // M3 Chip: Image icon
                r.set(3f, 3f, 21f, 21f); canvas.drawRoundRect(r, 2.2f, 2.2f, strokePaint)
                canvas.drawCircle(8.5f, 8.5f, 1.5f, fillPaint)
                path.reset()
                path.moveTo(4f, 18f); path.lineTo(9.5f, 12.5f); path.lineTo(13.5f, 16.5f)
                path.lineTo(16.5f, 13.5f); path.lineTo(20f, 18f)
                canvas.drawPath(path, strokePaint)
            }
            6 -> { // M3 Chip: Star shader icon
                path.reset()
                path.moveTo(12f, 2.5f); path.lineTo(14.8f, 8.8f); path.lineTo(21.5f, 9.5f)
                path.lineTo(16.4f, 14f); path.lineTo(17.9f, 20.8f); path.lineTo(12f, 17.3f)
                path.lineTo(6.1f, 20.8f); path.lineTo(7.6f, 14f); path.lineTo(2.5f, 9.5f)
                path.lineTo(9.2f, 8.8f); path.close()
                canvas.drawPath(path, fillPaint)
            }
            else -> { // M3 Chip: Font "A" icon
                r.set(3f, 3f, 21f, 21f); canvas.drawRoundRect(r, 2.2f, 2.2f, strokePaint)
                path.reset()
                path.moveTo(7.5f, 17.5f); path.lineTo(12f, 6.5f); path.lineTo(16.5f, 17.5f)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(9.2f, 14f, 14.8f, 14f, strokePaint)
            }
        }
        canvas.restore()
    }
}
