package com.teleport.so2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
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
        ShaderOption("silk_gleam", "1 · Блик Света"),
        ShaderOption("cyber_plasma", "2 · Кибер-Плазма"),
        ShaderOption("liquid_chrome", "3 · Жидкий Хром"),
        ShaderOption("solar_corona", "4 · Солнечная Корона"),
        ShaderOption("quantum_prism", "5 · Квантовая Призма"),
        ShaderOption("off", "Выкл")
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

    private val outlineCache = java.util.concurrent.ConcurrentHashMap<Int, ViewOutlineProvider>()

    @JvmStatic
    fun clearOutlineCache() {
        outlineCache.clear()
    }

    fun clipRounded(view: View, radiusPx: Float) {
        val key = radiusPx.toInt().coerceAtLeast(0)
        val provider = outlineCache.getOrPut(key) {
            val rFixed = radiusPx
            object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    if (v.width > 0 && v.height > 0) {
                        val r = rFixed.coerceAtMost(min(v.width, v.height) * 0.5f)
                        outline.setRoundRect(0, 0, v.width, v.height, r)
                    }
                }
            }
        }
        if (view.outlineProvider !== provider) {
            view.outlineProvider = provider
        }
        if (!view.clipToOutline) {
            view.clipToOutline = true
        }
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
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }

    private var lastW = 0f
    private var lastH = 0f
    private var lastAccent = 0
    private var lastSec = 0

    private fun rebuildShaders(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        if (w == lastW && h == lastH && theme.accent == lastAccent && theme.sec == lastSec) return
        lastW = w
        lastH = h
        lastAccent = theme.accent
        lastSec = theme.sec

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
                basePaint.color = Color.argb(62, 16, 21, 34)
                tintPaint.shader = LinearGradient(
                    0f, 0f, w * 0.55f, h,
                    intArrayOf(
                        Color.argb(44, 255, 255, 255),
                        Color.argb(14, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.11f),
                        Color.argb(32, 8, 12, 22)
                    ),
                    floatArrayOf(0f, 0.28f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.42f,
                    intArrayOf(Color.argb(34, 255, 255, 255), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(148, 255, 255, 255),
                        Color.argb(56, 255, 255, 255),
                        Color.argb(38, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.ACTIVE -> {
                basePaint.color = Color.argb(72, 16, 24, 42)
                tintPaint.shader = RadialGradient(
                    w * 0.24f, h * 0.12f, (w.coerceAtLeast(h) * 1.28f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(104, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.48f),
                        LiquidGlassCatalog.withAlpha(sec, 0.42f)
                    ),
                    floatArrayOf(0f, 0.46f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.48f,
                    intArrayOf(Color.argb(66, 255, 255, 255), Color.argb(14, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(225, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.72f),
                        Color.argb(85, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.BTN_DARK -> {
                basePaint.color = Color.argb(76, 15, 20, 34)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(48, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.12f),
                        Color.argb(52, 8, 12, 22)
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.44f,
                    intArrayOf(Color.argb(36, 255, 255, 255), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(140, 255, 255, 255), Color.argb(46, 255, 255, 255)),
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
        if (kind == GlassKind.SURFACE || kind == GlassKind.ACTIVE || kind == GlassKind.CARD || kind == GlassKind.BTN_DARK) {
            val rimInset = r.coerceAtLeast(strokePx * 2f)
            if (rect.width() > rimInset * 2.2f) {
                // Slightly brighter upper specular rim for a cleaner iOS-style glass edge.
                rimPaint.color = Color.argb(when (kind) { GlassKind.ACTIVE -> 104; GlassKind.SURFACE -> 66; else -> 50 }, 255, 255, 255)
                canvas.drawLine(rect.left + rimInset, rect.top + strokePx, rect.right - rimInset, rect.top + strokePx, rimPaint)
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
    private var orb1Shader: RadialGradient? = null
    private var orb2Shader: RadialGradient? = null
    private var orb3Shader: RadialGradient? = null
    private val m1 = Matrix()
    private val m2 = Matrix()
    private val m3 = Matrix()
    private var wCache = 0
    private var hCache = 0
    private var driftPhase = 0f
    private var driftAnim: ValueAnimator? = null

    init {
        startInfiniteDrift()
    }

    private fun startInfiniteDrift() {
        driftAnim?.cancel()
        driftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 22000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            var lastNs = 0L
            addUpdateListener {
                driftPhase = it.animatedValue as Float
                if (GleamSyncEngine.isScrollingNow()) return@addUpdateListener
                val now = System.nanoTime()
                if (now - lastNs >= 33_000_000L) {
                    lastNs = now
                    invalidate()
                }
            }
            start()
        }
    }

    fun pause() { driftAnim?.pause() }
    fun resume() { driftAnim?.resume() }
    fun release() { driftAnim?.cancel(); driftAnim = null }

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
        orb1Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.accent, 0.36f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.62f),
            Shader.TileMode.CLAMP
        )
        orb2Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.sec, 0.32f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.62f),
            Shader.TileMode.CLAMP
        )
        orb3Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.accentBright, 0.18f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.66f),
            Shader.TileMode.CLAMP
        )
        orb1Paint.shader = orb1Shader
        orb2Paint.shader = orb2Shader
        orb3Paint.shader = orb3Shader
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
        val r1 = (w.coerceAtLeast(h) * 0.68f).coerceAtLeast(1f)
        val r3 = (w.coerceAtLeast(h) * 0.58f).coerceAtLeast(1f)
        val tau = (Math.PI * 2.0).toFloat()
        val t = driftPhase * tau

        canvas.drawRect(0f, 0f, w, h, basePaint)

        m1.reset(); m1.setScale(r1, r1)
        m1.postTranslate(w * (0.18f + 0.16f * kotlin.math.sin(t)), h * (0.08f + 0.14f * kotlin.math.cos(t)))
        orb1Shader?.setLocalMatrix(m1)
        canvas.drawRect(0f, 0f, w, h, orb1Paint)

        m2.reset(); m2.setScale(r1, r1)
        m2.postTranslate(w * (0.82f - 0.18f * kotlin.math.cos(t)), h * (0.90f - 0.16f * kotlin.math.sin(t)))
        orb2Shader?.setLocalMatrix(m2)
        canvas.drawRect(0f, 0f, w, h, orb2Paint)

        m3.reset(); m3.setScale(r3, r3)
        m3.postTranslate(w * (0.52f + 0.22f * kotlin.math.sin(t + 1.57f)), h * (0.45f + 0.18f * kotlin.math.cos(t * 2f)))
        orb3Shader?.setLocalMatrix(m3)
        canvas.drawRect(0f, 0f, w, h, orb3Paint)
    }
}

/**
 * Exact #hdBgLayer (opacity 0.38 cover crop) + #hdTintLayer (radial accent tint)
 */
class HdBgView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var bitmap: Bitmap? = null
    private var tileShader: BitmapShader? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var tintW = 0
    private var tintH = 0
    private var flowPhase = 0f
    private var flowAnim: ValueAnimator? = null

    init {
        visibility = GONE
    }

    private fun startInfiniteFlow() {
        flowAnim?.cancel()
        flowAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 28000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            var lastNs = 0L
            addUpdateListener {
                flowPhase = it.animatedValue as Float
                if (visibility != VISIBLE || bitmap == null || GleamSyncEngine.isScrollingNow()) return@addUpdateListener
                val now = System.nanoTime()
                if (now - lastNs >= 33_000_000L) {
                    lastNs = now
                    invalidate()
                }
            }
            start()
        }
    }

    private val decodeRequestId = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var released = false

    companion object {
        private val assetDecodeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
            Thread(task).apply {
                priority = Thread.NORM_PRIORITY - 1
                isDaemon = true
            }
        }
    }

    fun pause() { flowAnim?.pause() }
    fun resume() { if (visibility == VISIBLE && bitmap != null) flowAnim?.resume() }

    fun release() {
        released = true
        decodeRequestId.incrementAndGet()
        flowAnim?.cancel()
        flowAnim = null
        val old = bitmap
        bitmap = null
        tileShader = null
        bmpPaint.shader = null
        visibility = GONE
        if (old != null && !old.isRecycled) {
            try { old.recycle() } catch (_: Throwable) {}
        }
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        tintW = 0
        invalidate()
    }

    fun setBgAsset(assetFile: String) {
        val requestId = decodeRequestId.incrementAndGet()
        if (assetFile.isEmpty()) {
            val old = bitmap
            bitmap = null
            tileShader = null
            bmpPaint.shader = null
            flowAnim?.cancel()
            flowAnim = null
            visibility = GONE
            if (old != null && !old.isRecycled) {
                try { old.recycle() } catch (_: Throwable) {}
            }
            invalidate()
            return
        }

        // BitmapFactory.decodeStream can take tens of milliseconds on large assets.
        // Decode on a single low-priority worker and publish the Bitmap on the UI thread.
        val appContext = context.applicationContext
        val metrics = resources.displayMetrics
        val maxW = metrics.widthPixels.coerceIn(540, 1080)
        val maxH = metrics.heightPixels.coerceIn(960, 1920)
        try {
            assetDecodeExecutor.execute {
                if (released || requestId != decodeRequestId.get()) return@execute
                var decoded: Bitmap? = null
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appContext.assets.open(assetFile).use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        var sample = 1
                        while ((bounds.outWidth / sample) > maxW * 2 || (bounds.outHeight / sample) > maxH * 2) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.RGB_565
                            inSampleSize = sample
                            inDither = false
                        }
                        decoded = appContext.assets.open(assetFile).use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }
                } catch (_: Throwable) {
                    decoded = null
                }

                val result = decoded
                val posted = post {
                    if (released || requestId != decodeRequestId.get()) {
                        if (result != null && !result.isRecycled) {
                            try { result.recycle() } catch (_: Throwable) {}
                        }
                        return@post
                    }

                    val previous = bitmap
                    bitmap = result
                    tileShader = result?.let {
                        BitmapShader(it, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
                    }
                    bmpPaint.shader = tileShader
                    if (previous != null && previous !== result && !previous.isRecycled) {
                        try { previous.recycle() } catch (_: Throwable) {}
                    }
                    if (result != null) {
                        visibility = VISIBLE
                        startInfiniteFlow()
                    } else {
                        visibility = GONE
                        flowAnim?.cancel()
                        flowAnim = null
                    }
                    invalidate()
                }
                if (!posted && result != null && !result.isRecycled) {
                    try { result.recycle() } catch (_: Throwable) {}
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            visibility = GONE
        }
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap ?: return
        val sh = tileShader ?: return
        if (width <= 0 || height <= 0 || bmp.width <= 0 || bmp.height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val scale = (w / bmp.width).coerceAtLeast(h / bmp.height) * 1.12f
        val tileW = bmp.width * scale
        val tileH = bmp.height * scale
        // TileMode.MIRROR repeats seamlessly every 2*tileW and 2*tileH -> infinite endless flow with ZERO seam!
        val tx = -(flowPhase * tileW * 2f)
        val ty = -(flowPhase * tileH * 2f)
        shaderMatrix.reset()
        shaderMatrix.setScale(scale, scale)
        shaderMatrix.postTranslate(tx, ty)
        sh.setLocalMatrix(shaderMatrix)
        bmpPaint.alpha = 112
        canvas.drawRect(0f, 0f, w, h, bmpPaint)

        if (tintW != width || tintH != height) {
            tintW = width
            tintH = height
            tintPaint.shader = RadialGradient(
                w * 0.25f, h * 0.20f, (w.coerceAtLeast(h) * 0.85f).coerceAtLeast(1f),
                intArrayOf(
                    LiquidGlassCatalog.withAlpha(theme.accent, 0.26f),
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
    fun create(src: String): Shader? = try { RuntimeShader(src) } catch (_: Throwable) { null }

    fun updateUniforms(shader: Shader, w: Float, h: Float, phase: Float, accent: Int, sec: Int) {
        val rs = shader as? RuntimeShader ?: return
        try {
        rs.setFloatUniform("uRes", w, h)
        rs.setFloatUniform("uTime", phase)
        rs.setFloatUniform("uColA", Color.red(accent) / 255f, Color.green(accent) / 255f, Color.blue(accent) / 255f)
        rs.setFloatUniform("uColB", Color.red(sec) / 255f, Color.green(sec) / 255f, Color.blue(sec) / 255f)
        } catch (_: Throwable) {}
    }
}

/**
 * Synchronized Global Light-Gleam & Background Animation Clock (v132):
 * Drives ALL 5 animated backgrounds AND the synchronized specular light-beam ("блик света")
 * gliding simultaneously across all config cards at native 60/90/120/144Hz!
 */
object GleamSyncEngine {
    @Volatile var shaderId: String = "silk_gleam"
    @Volatile var bgPhase: Float = 0f
    @Volatile var gleamPhase: Float = 0f
    @Volatile var accentColor: Int = Color.parseColor("#38BDF8")
    @Volatile var secColor: Int = Color.parseColor("#818CF8")
    @Volatile var brightColor: Int = Color.parseColor("#7DD3FC")

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<View>()

    fun registerCard(v: View) {
        if (!listeners.contains(v)) listeners.add(v)
    }

    fun unregisterCard(v: View) {
        listeners.remove(v)
    }

    fun clearCards() {
        listeners.clear()
    }

    private var lastNotifyNs: Long = 0L
    @Volatile private var scrollHoldUntilNs: Long = 0L
    private val locTmp = IntArray(2)

    fun notifyUserScrolling() {
        scrollHoldUntilNs = System.nanoTime() + 220_000_000L
    }

    fun isScrollingNow(): Boolean = System.nanoTime() < scrollHoldUntilNs

    fun notifyFrame() {
        if (shaderId == "off" || gleamPhase > 0.78f || isScrollingNow()) return
        val nowNs = System.nanoTime()
        if (nowNs - lastNotifyNs < 33_000_000L) return
        lastNotifyNs = nowNs
        val screenH = listeners.firstOrNull()?.resources?.displayMetrics?.heightPixels ?: 2400
        for (v in listeners) {
            if (v.isAttachedToWindow && v.visibility == View.VISIBLE && v.width > 0 && v.height > 0) {
                v.getLocationInWindow(locTmp)
                if (locTmp[1] + v.height >= -120 && locTmp[1] <= screenH + 120) {
                    v.postInvalidateOnAnimation()
                }
            }
        }
    }
}

/**
 * Config Card container with synchronized diagonal specular light-gleam sweep ("блик света").
 * Clipped cleanly to the card's rounded glass silhouette — zero touch interference!
 */
class GleamConfigCardLayout(context: Context) : android.widget.LinearLayout(context) {
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val beamMatrix = Matrix()
    private val rimRect = RectF()
    private val clipPath = Path()
    var cornerRadiusDp: Float = 24f
    private val d = context.resources.displayMetrics.density
    private val loc = IntArray(2)
    private var cachedShaderId = ""
    private var cachedAccent = 0
    private var cachedSec = 0
    private var cachedW = 0
    private var lastClipW = -1f
    private var lastClipH = -1f

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        GleamSyncEngine.registerCard(this)
    }

    override fun onDetachedFromWindow() {
        GleamSyncEngine.unregisterCard(this)
        super.onDetachedFromWindow()
    }

    private fun ensurePaints(w: Float) {
        val sid = GleamSyncEngine.shaderId
        val acc = GleamSyncEngine.accentColor
        val sec = GleamSyncEngine.secColor
        if (cachedShaderId == sid && cachedAccent == acc && cachedSec == sec && cachedW == w.toInt()) return
        cachedShaderId = sid
        cachedAccent = acc
        cachedSec = sec
        cachedW = w.toInt()

        val bandW = (w * 0.62f).coerceAtLeast(160f * d)
        val (wideColors, wideStops, coreColors) = when (sid) {
            "cyber_plasma" -> Triple(
                intArrayOf(
                    Color.TRANSPARENT,
                    LiquidGlassCatalog.withAlpha(Color.parseColor("#00F5FF"), 0.14f),
                    LiquidGlassCatalog.withAlpha(acc, 0.36f),
                    Color.argb(135, 225, 252, 255),
                    LiquidGlassCatalog.withAlpha(sec, 0.30f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.24f, 0.44f, 0.50f, 0.60f, 1f),
                intArrayOf(Color.TRANSPARENT, Color.argb(195, 235, 255, 255), Color.TRANSPARENT)
            )
            "liquid_chrome" -> Triple(
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(35, 220, 235, 255),
                    Color.argb(150, 255, 255, 255),
                    Color.argb(60, 185, 210, 255),
                    Color.argb(120, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.26f, 0.45f, 0.54f, 0.63f, 1f),
                intArrayOf(Color.TRANSPARENT, Color.argb(210, 255, 255, 255), Color.TRANSPARENT)
            )
            "solar_corona" -> Triple(
                intArrayOf(
                    Color.TRANSPARENT,
                    LiquidGlassCatalog.withAlpha(Color.parseColor("#FF9F0A"), 0.18f),
                    LiquidGlassCatalog.withAlpha(Color.parseColor("#FFD60A"), 0.36f),
                    Color.argb(145, 255, 250, 220),
                    LiquidGlassCatalog.withAlpha(acc, 0.24f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.24f, 0.44f, 0.50f, 0.64f, 1f),
                intArrayOf(Color.TRANSPARENT, Color.argb(195, 255, 248, 210), Color.TRANSPARENT)
            )
            "quantum_prism" -> Triple(
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(65, 56, 189, 248),
                    Color.argb(95, 168, 85, 247),
                    Color.argb(145, 255, 255, 255),
                    Color.argb(95, 244, 114, 182),
                    Color.argb(55, 52, 211, 153),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.22f, 0.38f, 0.50f, 0.62f, 0.78f, 1f),
                intArrayOf(Color.TRANSPARENT, Color.argb(185, 255, 255, 255), Color.TRANSPARENT)
            )
            else -> Triple( // "silk_gleam"
                intArrayOf(
                    Color.TRANSPARENT,
                    LiquidGlassCatalog.withAlpha(acc, 0.14f),
                    Color.argb(72, 255, 255, 255),
                    Color.argb(138, 255, 255, 255),
                    LiquidGlassCatalog.withAlpha(GleamSyncEngine.brightColor, 0.22f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.22f, 0.43f, 0.50f, 0.62f, 1f),
                intArrayOf(Color.TRANSPARENT, Color.argb(200, 255, 255, 255), Color.TRANSPARENT)
            )
        }
        beamPaint.shader = LinearGradient(
            -bandW * 0.5f, 0f, bandW * 0.5f, 0f,
            wideColors, wideStops, Shader.TileMode.CLAMP
        )
        val coreW = (20f * d).coerceAtLeast(18f)
        corePaint.shader = LinearGradient(
            -coreW * 0.5f, 0f, coreW * 0.5f, 0f,
            coreColors, floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val sid = GleamSyncEngine.shaderId
        if (sid == "off" || width <= 0 || height <= 0) return

        val p = GleamSyncEngine.gleamPhase
        if (p > 0.76f) return
        getLocationInWindow(loc)
        val screenH = resources.displayMetrics.heightPixels
        if (loc[1] + height < -120 || loc[1] > screenH + 120) return

        val w = width.toFloat()
        val h = height.toFloat()
        ensurePaints(w)

        val screenY = loc[1].toFloat()
        val u = (p / 0.76f).coerceIn(0f, 1f)
        // Cubic ease-in-out for luxurious Apple/VisionOS specular glide
        val eased = if (u < 0.5f) 4f * u * u * u else 1f - (-2f * u + 2f).let { it * it * it } / 2f
        val yParallax = (screenY * 0.14f)
        val sweepSpan = w * 1.90f + 260f * d
        val cx = -w * 0.45f - 90f * d + eased * sweepSpan - yParallax

        val rad = cornerRadiusDp * d
        beamMatrix.reset()
        beamMatrix.setRotate(24f, 0f, 0f)
        beamMatrix.postTranslate(cx, h * 0.5f)
        beamPaint.shader?.setLocalMatrix(beamMatrix)
        corePaint.shader?.setLocalMatrix(beamMatrix)
        rimRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rimRect, rad, rad, beamPaint)
        canvas.drawRoundRect(rimRect, rad, rad, corePaint)

        // Subtle synchronized glass rim specular glint as beam crosses the card
        val centerDist = kotlin.math.abs((cx - w * 0.5f) / (w * 0.65f).coerceAtLeast(1f))
        val rimGlow = (1f - centerDist).coerceIn(0f, 1f)
        if (rimGlow > 0.05f) {
            rimPaint.strokeWidth = 1.6f * d
            rimPaint.color = Color.argb((rimGlow * 145f).toInt(), 255, 255, 255)
            rimRect.set(1f * d, 1f * d, w - 1f * d, h - 1f * d)
            canvas.drawRoundRect(rimRect, rad, rad, rimPaint)
        }
    }
}

/**
 * Jubilee v132 5-Shader Animated Background + Synchronized Light-Gleam Engine:
 * 1) silk_gleam    — Flowing liquid-silk light ribbons + drifting luminous orbs + stardust
 * 2) cyber_plasma  — Twin electric plasma waves + neon energy arcs + horizon glow
 * 3) liquid_chrome — Morphing metallic liquid-mercury caustics + mirror specular curtains
 * 4) solar_corona  — Cosmic nebula vortex + rising ember bokeh particles + pulsing halo rings
 * 5) quantum_prism — Iridescent rainbow interference waves + floating harmonic rings
 */
class ShaderFxView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var shaderId: String = "silk_gleam"
    private var bgPhase: Float = 0f
    private var gleamPhase: Float = 0f
    private var bgAnimator: ValueAnimator? = null
    private var gleamAnimator: ValueAnimator? = null

    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val wavePath = Path()
    private val d = context.resources.displayMetrics.density

    private val orbShaderCache = java.util.HashMap<Long, RadialGradient>()
    private val orbMatrix = Matrix()
    private var chromeShader: LinearGradient? = null
    private var chromeW = -1f
    private var chromeH = -1f
    private var chromeAccent = 0
    private val chromeMatrix = Matrix()

    init {
        syncThemeToGleam()
    }

    private fun syncThemeToGleam() {
        GleamSyncEngine.accentColor = theme.accent
        GleamSyncEngine.secColor = theme.sec
        GleamSyncEngine.brightColor = theme.accentBright
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        syncThemeToGleam()
        invalidate()
        GleamSyncEngine.notifyFrame()
    }

    fun setShaderMode(id: String) {
        shaderId = if (LiquidGlassCatalog.SHADERS.any { it.id == id }) id else "silk_gleam"
        GleamSyncEngine.shaderId = shaderId
        bgAnimator?.cancel()
        gleamAnimator?.cancel()
        bgAnimator = null
        gleamAnimator = null

        if (shaderId == "off") {
            visibility = GONE
            GleamSyncEngine.notifyFrame()
            return
        }
        visibility = VISIBLE
        syncThemeToGleam()

        val bgDur = when (shaderId) {
            "cyber_plasma" -> 11000L
            "liquid_chrome" -> 13000L
            "solar_corona" -> 15000L
            "quantum_prism" -> 14000L
            else -> 16000L // silk_gleam
        }
        bgAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = bgDur
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            var lastBgDrawNs = 0L
            addUpdateListener {
                bgPhase = it.animatedValue as Float
                GleamSyncEngine.bgPhase = bgPhase
                if (GleamSyncEngine.isScrollingNow()) return@addUpdateListener
                val nowNs = System.nanoTime()
                if (nowNs - lastBgDrawNs >= 33_000_000L) {
                    lastBgDrawNs = nowNs
                    invalidate()
                }
            }
            start()
        }

        // Dedicated smooth synchronized light-gleam sweep cycle across ALL config cards!
        val gleamDur = when (shaderId) {
            "cyber_plasma" -> 2800L
            "liquid_chrome" -> 3200L
            "solar_corona" -> 3600L
            "quantum_prism" -> 3400L
            else -> 3200L
        }
        gleamAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = gleamDur
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                gleamPhase = it.animatedValue as Float
                GleamSyncEngine.gleamPhase = gleamPhase
                GleamSyncEngine.notifyFrame()
            }
            start()
        }
        invalidate()
    }

    fun pause() {
        bgAnimator?.pause()
        gleamAnimator?.pause()
    }

    fun resume() {
        if (shaderId != "off") {
            bgAnimator?.resume()
            gleamAnimator?.resume()
        }
    }

    fun release() {
        bgAnimator?.cancel()
        gleamAnimator?.cancel()
        bgAnimator = null
        gleamAnimator = null
    }

    private fun drawGlowingOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, alpha: Float) {
        if (radius <= 1f) return
        val aKey = (alpha * 100f).toInt().coerceIn(0, 100)
        val cacheKey = (color.toLong() shl 8) or (aKey.toLong() and 0xFFL)
        var rg = orbShaderCache[cacheKey]
        if (rg == null) {
            if (orbShaderCache.size > 24) orbShaderCache.clear()
            rg = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    LiquidGlassCatalog.withAlpha(color, alpha),
                    LiquidGlassCatalog.withAlpha(color, alpha * 0.35f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            orbShaderCache[cacheKey] = rg
        }
        orbMatrix.reset()
        orbMatrix.setScale(radius, radius)
        orbMatrix.postTranslate(cx, cy)
        rg.setLocalMatrix(orbMatrix)
        orbPaint.shader = rg
        canvas.drawCircle(cx, cy, radius, orbPaint)
    }

    override fun onDraw(canvas: Canvas) {
        if (shaderId == "off" || width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val tau = (Math.PI * 2.0).toFloat()
        val t = bgPhase * tau

        when (shaderId) {
            "silk_gleam" -> drawSilkGleamBg(canvas, w, h, t)
            "cyber_plasma" -> drawCyberPlasmaBg(canvas, w, h, t)
            "liquid_chrome" -> drawLiquidChromeBg(canvas, w, h, t)
            "solar_corona" -> drawSolarCoronaBg(canvas, w, h, t)
            "quantum_prism" -> drawQuantumPrismBg(canvas, w, h, t)
        }
    }

    // SHADER 1: Блик Света — Liquid Velvet Silk Waves + Drifting Luminous Orbs + Specular Stardust
    private fun drawSilkGleamBg(canvas: Canvas, w: Float, h: Float, t: Float) {
        val rBig = w.coerceAtLeast(h) * 0.55f
        drawGlowingOrb(canvas, w * (0.25f + 0.22f * kotlin.math.sin(t)), h * (0.18f + 0.14f * kotlin.math.cos(t)), rBig, theme.accent, 0.28f)
        drawGlowingOrb(canvas, w * (0.78f - 0.24f * kotlin.math.cos(t)), h * (0.76f - 0.18f * kotlin.math.sin(t)), rBig * 0.92f, theme.sec, 0.26f)
        drawGlowingOrb(canvas, w * (0.50f + 0.30f * kotlin.math.sin(t + 1.8f)), h * (0.48f + 0.20f * kotlin.math.cos(t + 0.7f)), rBig * 0.65f, theme.accentBright, 0.16f)

        // 3 silky flowing light ribbons
        for (k in 0..2) {
            wavePath.reset()
            val yBase = h * (0.24f + k * 0.26f)
            val amp = (28f + k * 14f) * d
            val freq = 2.2f + k * 0.7f
            val ph = t * (1 + k) + k * 1.4f
            var x = -20f * d
            var first = true
            while (x <= w + 24f * d) {
                val u = x / w
                val y = yBase + kotlin.math.sin(u * freq * 3.14159f + ph) * amp + kotlin.math.cos(u * 4.5f - t) * (amp * 0.4f)
                if (first) { wavePath.moveTo(x, y); first = false } else wavePath.lineTo(x, y)
                x += 22f * d
            }
            ribbonPaint.strokeWidth = (28f - k * 5f) * d
            ribbonPaint.color = LiquidGlassCatalog.withAlpha(if (k == 1) theme.sec else theme.accentBright, 0.10f)
            canvas.drawPath(wavePath, ribbonPaint)

            ribbonPaint.strokeWidth = (2.2f) * d
            ribbonPaint.color = Color.argb(65, 255, 255, 255)
            canvas.drawPath(wavePath, ribbonPaint)
        }

        // Delicate twinkling stardust
        for (i in 0 until 18) {
            val seed = i * 1.73205f
            val px = ((kotlin.math.sin(seed * 3.1f + t) * 0.5f + 0.5f) * w)
            val py = (((i / 18f) + bgPhase * (1 + (i % 2))) % 1.0f) * h
            val tw = (kotlin.math.sin(t * 2f + seed * 5f) * 0.5f + 0.5f)
            particlePaint.color = Color.argb((40 + tw * 135).toInt(), 255, 255, 255)
            canvas.drawCircle(px, py, (1.1f + tw * 1.6f) * d, particlePaint)
        }
    }

    // SHADER 2: Кибер-Плазма — Electric Plasma Waves + Neon Energy Arcs + Cyber Horizon
    private fun drawCyberPlasmaBg(canvas: Canvas, w: Float, h: Float, t: Float) {
        val cyan = 0xFF00F5FF.toInt()
        val mag = 0xFFD946EF.toInt()
        val r = w.coerceAtLeast(h) * 0.58f
        drawGlowingOrb(canvas, w * (0.20f + 0.35f * kotlin.math.sin(t)), h * (0.30f + 0.20f * kotlin.math.cos(t * 2f)), r, cyan, 0.25f)
        drawGlowingOrb(canvas, w * (0.80f - 0.32f * kotlin.math.sin(t)), h * (0.68f - 0.22f * kotlin.math.cos(t)), r * 0.95f, mag, 0.24f)
        drawGlowingOrb(canvas, w * 0.5f, h * (0.5f + 0.25f * kotlin.math.sin(t * 2f)), r * 0.60f, theme.accent, 0.20f)

        // 4 electric neon plasma arcs
        for (k in 0..3) {
            wavePath.reset()
            val yBase = h * (0.15f + k * 0.22f)
            val ph = t * (1 + (k % 2)) + k * 1.1f
            var x = 0f
            var first = true
            while (x <= w + 18f * d) {
                val u = x / w
                val y = yBase + kotlin.math.sin(u * 9.5f + ph) * (22f * d) * kotlin.math.cos(u * 3.14f + t)
                if (first) { wavePath.moveTo(x, y); first = false } else wavePath.lineTo(x, y)
                x += 16f * d
            }
            ribbonPaint.strokeWidth = 10f * d
            ribbonPaint.color = LiquidGlassCatalog.withAlpha(if (k % 2 == 0) cyan else theme.accentBright, 0.16f)
            canvas.drawPath(wavePath, ribbonPaint)

            ribbonPaint.strokeWidth = 1.6f * d
            ribbonPaint.color = Color.argb(120, 225, 255, 255)
            canvas.drawPath(wavePath, ribbonPaint)
        }
    }

    // SHADER 3: Жидкий Хром — Liquid-Mercury Metallic Curtains & Specular Mirror Waves
    private fun drawLiquidChromeBg(canvas: Canvas, w: Float, h: Float, t: Float) {
        val silver = 0xFFE2E8F0.toInt()
        val steel = 0xFF94A3B8.toInt()
        val sweep = kotlin.math.sin(t) * w * 0.35f
        if (chromeShader == null || chromeW != w || chromeH != h || chromeAccent != theme.accent) {
            chromeW = w
            chromeH = h
            chromeAccent = theme.accent
            chromeShader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.TRANSPARENT,
                    LiquidGlassCatalog.withAlpha(steel, 0.22f),
                    LiquidGlassCatalog.withAlpha(silver, 0.28f),
                    LiquidGlassCatalog.withAlpha(theme.accent, 0.20f),
                    LiquidGlassCatalog.withAlpha(silver, 0.24f),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.20f, 0.38f, 0.55f, 0.74f, 1f),
                Shader.TileMode.MIRROR
            )
        }
        chromeMatrix.reset()
        chromeMatrix.setTranslate(sweep, 0f)
        chromeShader?.setLocalMatrix(chromeMatrix)
        fillPaint.shader = chromeShader
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        // Morphing liquid-chrome caustic bands
        for (k in 0..2) {
            val cy = h * (0.22f + k * 0.28f) + kotlin.math.sin(t + k * 2.1f) * 40f * d
            val cx = w * (0.5f + 0.36f * kotlin.math.cos(t * (1 + (k % 2)) + k))
            drawGlowingOrb(canvas, cx, cy, w * 0.52f, if (k == 1) theme.accentBright else silver, 0.22f)
        }
    }

    // SHADER 4: Солнечная Корона — Radiant Nebula Vortex + Rising Glowing Ember Bokeh + Coronal Rings
    private fun drawSolarCoronaBg(canvas: Canvas, w: Float, h: Float, t: Float) {
        val gold = 0xFFFFD60A.toInt()
        val amber = 0xFFFF6B00.toInt()
        val cx = w * (0.50f + 0.16f * kotlin.math.sin(t))
        val cy = h * (0.34f + 0.10f * kotlin.math.cos(t))
        val r = w.coerceAtLeast(h) * 0.58f
        drawGlowingOrb(canvas, cx, cy, r, gold, 0.26f)
        drawGlowingOrb(canvas, w - cx, h * 0.78f, r * 0.85f, amber, 0.24f)
        drawGlowingOrb(canvas, w * 0.5f, h * 0.52f, r * 0.65f, theme.accent, 0.16f)

        // Pulsing coronal halo rings
        for (i in 0..2) {
            val p = (bgPhase + i * 0.333f) % 1.0f
            val rad = (45f + p * w * 0.75f) * 1f
            val al = ((1f - p) * 75f).toInt().coerceIn(0, 75)
            ringPaint.strokeWidth = (3f - p * 2f).coerceAtLeast(1f) * d
            ringPaint.color = Color.argb(al, 255, 224, 120)
            canvas.drawCircle(cx, cy, rad, ringPaint)
        }

        // Rising warm ember bokeh particles
        for (i in 0 until 22) {
            val seed = i * 2.39996f
            val prog = (bgPhase * (1 + (i % 2)) + i / 22f) % 1.0f
            val py = h * (1.05f - prog * 1.15f)
            val px = ((i * 0.173f) % 1.0f) * w + kotlin.math.sin(t * 2f + seed) * 26f * d
            val alpha = (kotlin.math.sin(prog * 3.14159f) * 165f).toInt().coerceIn(0, 165)
            particlePaint.color = if (i % 2 == 0) Color.argb(alpha, 255, 214, 70) else Color.argb(alpha, 255, 130, 50)
            canvas.drawCircle(px, py, (2.2f + (i % 4) * 1.3f) * d, particlePaint)
        }
    }

    // SHADER 5: Квантовая Призма — Iridescent Rainbow Interference + Floating Harmonic Rings
    private fun drawQuantumPrismBg(canvas: Canvas, w: Float, h: Float, t: Float) {
        val c1 = 0xFF38BDF8.toInt()
        val c2 = 0xFFA855F7.toInt()
        val c3 = 0xFFF472B6.toInt()
        val c4 = 0xFF34D399.toInt()
        val r = w.coerceAtLeast(h) * 0.52f
        drawGlowingOrb(canvas, w * (0.22f + 0.28f * kotlin.math.cos(t)), h * (0.22f + 0.18f * kotlin.math.sin(t)), r, c1, 0.25f)
        drawGlowingOrb(canvas, w * (0.78f - 0.25f * kotlin.math.sin(t)), h * (0.38f + 0.22f * kotlin.math.cos(t)), r, c2, 0.25f)
        drawGlowingOrb(canvas, w * (0.32f + 0.30f * kotlin.math.sin(t + 2f)), h * (0.76f - 0.16f * kotlin.math.cos(t)), r * 0.90f, c3, 0.23f)
        drawGlowingOrb(canvas, w * (0.74f - 0.22f * kotlin.math.cos(t + 1f)), h * (0.82f - 0.20f * kotlin.math.sin(t)), r * 0.80f, c4, 0.20f)

        // Floating iridescent harmonic rings
        for (i in 0..3) {
            val cx = w * (0.20f + i * 0.20f + 0.12f * kotlin.math.sin(t + i * 1.3f))
            val cy = h * (0.25f + (i % 3) * 0.25f + 0.10f * kotlin.math.cos(t + i))
            val rad = (48f + i * 24f + 12f * kotlin.math.sin(t * 2f + i)) * d
            ringPaint.strokeWidth = 2.0f * d
            ringPaint.color = LiquidGlassCatalog.withAlpha(when (i) { 0 -> c1; 1 -> c2; 2 -> c3; else -> c4 }, 0.32f)
            canvas.drawCircle(cx, cy, rad, ringPaint)
        }
    }
}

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

    fun setAvatarBitmap(bmp: Bitmap?, fallbackText: String) {
        labelText = fallbackText.ifEmpty { "P" }
        bitmap = bmp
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
