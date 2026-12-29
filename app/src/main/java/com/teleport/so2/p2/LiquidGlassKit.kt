package com.teleport.so2.p2

import com.teleport.so2.p4.*

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.annotation.TargetApi
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.ScrollView
import java.io.File
import java.lang.ref.WeakReference
import android.widget.FrameLayout
import kotlin.math.cos
import kotlin.math.roundToInt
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
) { override fun toString(): String = "" }

data class HdBgOption(val id: String, val label: String, val assetFile: String) { override fun toString(): String = "" }
data class ShaderOption(val id: String, val label: String) { override fun toString(): String = "" }
data class FontOption(val id: String, val label: String, val assetPath: String) { override fun toString(): String = "" }

enum class UiStyleMode(val id: String, val label: String) {
    IOS(StrVault.m(651099695, byteArrayOf(-80,88,52)), StrVault.m(1691263483, byteArrayOf(-1,53,30))),
    MATERIAL3(StrVault.d(55395, byteArrayOf(53,-112)), StrVault.m(125335836, byteArrayOf(4,-60)))
}

/**
 * Authentic Material Design 3 (MDUI 2) dynamic dark-theme tonal palette & motion curves
 * derived from the active theme accent (preserving AMOLED pure #000000 canvas + colored outlines).
 */
data class M3ColorScheme(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val surface: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val errorContainer: Int,
    val onErrorContainer: Int
) { override fun toString(): String = "" }

object M3DesignSystem {
    // Exact MDUI 2 cubic-bezier curves from packages/mdui/src/styles/motion.less
    fun standardEasing(): PathInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    fun emphasizedDecelerate(): PathInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    fun emphasizedAccelerate(): PathInterpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    private fun blendRgb(base: Int, tint: Int, ratio: Float, alpha: Int = 255): Int {
        val t = ratio.coerceIn(0f, 1f)
        val r = (Color.red(base) * (1f - t) + Color.red(tint) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * (1f - t) + Color.green(tint) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * (1f - t) + Color.blue(tint) * t).toInt().coerceIn(0, 255)
        return Color.argb(alpha.coerceIn(0, 255), r, g, b)
    }

    private fun relativeLuma(c: Int): Float =
        (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

    /** Maps iOS rounded radii to exact MDUI 2 shape-corner tokens (--mdui-shape-corner-*). */
    fun mapRadiusDp(kind: GlassKind, requestedDp: Int): Int {
        if (requestedDp >= 500) return 999
        return when (kind) {
            GlassKind.SURFACE -> 16       // --mdui-shape-corner-large (16dp)
            GlassKind.CARD -> 12          // --mdui-shape-corner-medium (12dp, mdui-card)
            GlassKind.M3_CHIP, GlassKind.CHIP -> 8  // --mdui-shape-corner-small (8dp, mdui-chip)
            GlassKind.PREVIEW_BOX -> 12   // --mdui-shape-corner-medium
            GlassKind.ACTIVE, GlassKind.BTN_DARK, GlassKind.DANGER, GlassKind.SPHERE ->
                if (requestedDp >= 26) 16 else 12  // v286 Fix: never turn 18..26dp cards (like Booster Master Opt) into round 999dp pills!
            GlassKind.NAV_BAR -> 20
            GlassKind.NAV_LENS -> 999
        }
    }

    fun schemeFor(theme: LiquidTheme): M3ColorScheme {
        val acc = theme.accent
        val bright = theme.accentBright
        val darkInk = if (relativeLuma(acc) >= 0.52f) Color.rgb(18, 17, 22) else Color.WHITE
        // v285: 100% OPAQUE (alpha=255) Material 3 tonal surfaces with a clean mini-tint of the chosen color,
        // and ultra-subtle neutral hairline borders (NOT bright accent-colored outlines!).
        return M3ColorScheme(
            primary = acc,
            onPrimary = darkInk,
            primaryContainer = blendRgb(Color.rgb(24, 24, 29), acc, 0.28f, 255),
            onPrimaryContainer = bright,
            secondaryContainer = blendRgb(Color.rgb(25, 25, 30), acc, 0.22f, 255),
            onSecondaryContainer = bright,
            surface = blendRgb(Color.rgb(18, 18, 21), acc, 0.08f, 255),
            surfaceContainerLowest = blendRgb(Color.rgb(12, 12, 15), acc, 0.06f, 255),
            surfaceContainerLow = blendRgb(Color.rgb(21, 21, 25), acc, 0.11f, 255),
            surfaceContainer = blendRgb(Color.rgb(27, 27, 32), acc, 0.14f, 255),
            surfaceContainerHigh = blendRgb(Color.rgb(33, 33, 39), acc, 0.16f, 255),
            surfaceContainerHighest = blendRgb(Color.rgb(43, 43, 50), acc, 0.18f, 255),
            onSurface = Color.rgb(232, 229, 234),
            onSurfaceVariant = Color.rgb(198, 194, 204),
            outline = Color.argb(46, 255, 255, 255),
            outlineVariant = Color.argb(26, 255, 255, 255),
            error = Color.rgb(242, 184, 181),
            errorContainer = Color.rgb(112, 24, 22),
            onErrorContainer = Color.rgb(249, 222, 220)
        )
    }
}

object LiquidGlassCatalog {
    // v309: winter decoration removed everywhere; kept as a hard-off flag for legacy code paths.
    @Volatile var winterThemeEnabled: Boolean = false
    // v283 Global UI style switch: iOS (Liquid Glass) vs Material 3 (AMOLED black + theme-colored outlines & lines)
    @Volatile var uiStyleMode: UiStyleMode = UiStyleMode.IOS

    // Exact 7 IOS27_LIQUID_THEMES from index.html
    val THEMES = listOf(
        LiquidTheme(
            name = "iOS 26",
            bgBase = Color.parseColor("#04060D"),
            bgDeep1 = Color.parseColor("#0A1730"),
            bgDeep2 = Color.parseColor("#16305C"),
            accent = Color.parseColor("#0A84FF"),
            accentBright = Color.parseColor("#64D2FF"),
            sec = Color.parseColor("#5E5CE6"),
            dotStart = Color.parseColor("#0A84FF"),
            dotEnd = Color.parseColor("#64D2FF")
        ),
        LiquidTheme(
            name = "Графитовый Титан",
            bgBase = Color.parseColor("#09090B"),
            bgDeep1 = Color.parseColor("#1C1C1E"),
            bgDeep2 = Color.parseColor("#27272A"),
            accent = Color.parseColor("#D1D1D6"),
            accentBright = Color.parseColor("#F5F5F7"),
            sec = Color.parseColor("#71717A"),
            dotStart = Color.parseColor("#D1D1D6"),
            dotEnd = Color.parseColor("#2C2C2E")
        ),
        LiquidTheme(
            name = "Кибер Синий",
            bgBase = Color.parseColor("#060D1A"),
            bgDeep1 = Color.parseColor("#0E172C"),
            bgDeep2 = Color.parseColor("#152342"),
            accent = Color.parseColor("#38BDF8"),
            accentBright = Color.parseColor("#9CD8F0"),
            sec = Color.parseColor("#2563EB"),
            dotStart = Color.parseColor("#38BDF8"),
            dotEnd = Color.parseColor("#1D4ED8")
        ),
        LiquidTheme(
            name = "Красный Рубин",
            bgBase = Color.parseColor("#14070B"),
            bgDeep1 = Color.parseColor("#240B14"),
            bgDeep2 = Color.parseColor("#30101A"),
            accent = Color.parseColor("#FF453A"),
            accentBright = Color.parseColor("#FCA5A5"),
            sec = Color.parseColor("#E11D48"),
            dotStart = Color.parseColor("#FF453A"),
            dotEnd = Color.parseColor("#BE123C")
        )
    )

    val HD_BGS = listOf(
        HdBgOption(StrVault.x(25615, byteArrayOf(15,-113,-108,16,20), byteArrayOf(-126,117,32,53,-91,20)), StrVault.m(309737129, byteArrayOf(114,26,-21,-86,96,126,-12,-46,113,21,55,60,-64,-112,2,84,-39,43,30,-10,23,-86,-52,-75,19)), StrVault.k(1902232600, 1512118423, byteArrayOf(75,-93,12,-104,-52,2,-74,20,-4,-82,11,127,-75,96))),
        HdBgOption(StrVault.x(30701, byteArrayOf(-9,71,-72,34), byteArrayOf(96,-45,-121,-97)), StrVault.m(1392683532, byteArrayOf(-108,-15,-93,-48,-116,-108,29,-41,44,78,-107,71,-51,-87,-44,-76)), StrVault.k(768671873, 412284138, byteArrayOf(84,87,14,48,-86,35,53,-56,-105,2,90))),
        HdBgOption(StrVault.x(33832, byteArrayOf(-77,-66,73,-75,-67,-96), byteArrayOf(79,-46,-101,-114,-94,-6)), StrVault.m(1612187107, byteArrayOf(-43,-10,-78,-22,79,-96,67,-126,123,-125,52,-80,-114,35,-1,-12,-64,112,-94,97)), StrVault.k(290228899, 725207080, byteArrayOf(51,-37,105,-114,-95,95,13,-99,84,53,-52,-5,113,84,-44))),
        HdBgOption(StrVault.m(1420905169, byteArrayOf(30,58,23)), StrVault.m(1653587578, byteArrayOf(14,97,19,-97,10,103,93,-8)), "")
    )

    // v283 Non-winter default backgrounds (colored in theme accent ONLY in Material 3; neutral monochrome in iOS!)
    val DEFAULT_BGS = listOf(
        HdBgOption(StrVault.m(2056135852, byteArrayOf(-68,-12,-118)), StrVault.m(1873500450, byteArrayOf(47,-43,-6,126,46,66,-81,26)), ""),
        HdBgOption(StrVault.m(2047460677, byteArrayOf(-27,95,-52,49,-104,-125,94,-60)), StrVault.d(49689, byteArrayOf(7,-52,43,-41,62,-14,-3,-122,21,57)), StrVault.x(14930, byteArrayOf(-107,67,-19,33,-108,25,-53,53,-7,-74,2,55,106), byteArrayOf(-72,94,14,-98,55,-31,-63,-78,81,107,4,-109,4))),
        HdBgOption(StrVault.x(40554, byteArrayOf(48,-100), byteArrayOf(-44,-68)), StrVault.k(60686260, 1276081770, byteArrayOf(18,-4,-75,55,-9,-55,19,1,-32,-102)), StrVault.x(57402, byteArrayOf(-52,47,31,12,19,-52,-98,87,74,90,-16), byteArrayOf(-124,89,-11,115,121,-122,38,32,-128,-116,87,-70))),
        HdBgOption(StrVault.d(25681, byteArrayOf(125,-35,-53)), StrVault.x(11129, byteArrayOf(-92,-104,54,-114,97), byteArrayOf(-91,-27,-81,-83,62)), StrVault.x(36660, byteArrayOf(124,3,33,91,-103,-121,-28,-70,-25,96,22,25), byteArrayOf(49,57,2,-104,-40,-53,86,-10,-7,89,56,32,-55))),
        HdBgOption(StrVault.m(358435300, byteArrayOf(35,-11,-37,65,24,-64)), StrVault.d(3770, byteArrayOf(32,-121,-97,127,112,-98,-5,-26,-92,-22,62,80)), StrVault.d(41215, byteArrayOf(-13,-26,-30,16,22,-8,126,-55,-33,-93,124,119,-52,-98,-2,41,-126,-125,-20)))
    )

    fun activeBgOptions(winterOn: Boolean): List<HdBgOption> = if (winterOn) HD_BGS else DEFAULT_BGS

    val SHADERS = listOf(
        ShaderOption(StrVault.k(29627135, 2130462994, byteArrayOf(65,50,60,-38,34,14,51,49,102,102,-41,51,-109)), StrVault.x(42135, byteArrayOf(20,42,-99,-4), byteArrayOf(-21,102,-64,102))),
        ShaderOption(StrVault.m(1050642530, byteArrayOf(116,-12,109)), StrVault.k(1698089681, 797402883, byteArrayOf(-63,101,-107,88,112,-110,92,36)))
    )

    // iOS 26 animated wallpaper moods (used by AnimatedBgView in IOS mode).
    val IOS_WALLPAPERS = listOf("Океан", "Индиго", "Аврора", "Закат", "Графит")

    val FONTS = listOf(
        FontOption("sans", "Интер", "fonts/so2_sans.ttf"),
        FontOption("mono", "Моно", "fonts/so2_mono.ttf"),
        FontOption("display", "Заголовки", "fonts/so2_display.ttf")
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

// =========================================================================
// PRE-RENDERED NEW YEAR SPRITE ATLAS (Zero Per-Frame Vector Redraw Lag!)
// =========================================================================
object NewYearSpriteAtlas {
    private var cachedDensity = -1f
    @Volatile var flakeSimple: Bitmap? = null
    @Volatile var flakeDetailed: Bitmap? = null
    @Volatile var pretzelBmp: Bitmap? = null
    @Volatile var cookieBmp: Bitmap? = null
    @Volatile var candyCaneBmp: Bitmap? = null
    @Volatile var pineLeftBmp: Bitmap? = null
    @Volatile var pineRightBmp: Bitmap? = null
    @Volatile var santaHatBmp: Bitmap? = null

    fun ensure(density: Float) {
        val d = density.coerceIn(1f, 4.5f)
        if (cachedDensity == d && flakeSimple != null && pretzelBmp != null && pineLeftBmp != null && santaHatBmp != null) return
        synchronized(this) {
            if (cachedDensity == d && flakeSimple != null && pretzelBmp != null && pineLeftBmp != null && santaHatBmp != null) return
            cachedDensity = d
            flakeSimple = buildSnowflakeSprite((22f * d).toInt().coerceIn(22, 72), d, detailed = false)
            flakeDetailed = buildSnowflakeSprite((36f * d).toInt().coerceIn(36, 112), d, detailed = true)
            pretzelBmp = buildPretzelSprite((36f * d).toInt().coerceIn(36, 108), d)
            cookieBmp = buildGingerbreadCookieSprite((34f * d).toInt().coerceIn(34, 102), d)
            candyCaneBmp = buildCandyCaneSprite((34f * d).toInt().coerceIn(34, 102), d)
            val pLeft = buildPineSprigSprite((68f * d).toInt().coerceIn(68, 200), (44f * d).toInt().coerceIn(44, 130), d)
            pineLeftBmp = pLeft
            pineRightBmp = mirrorHorizontal(pLeft)
            santaHatBmp = buildSantaHatSprite((34f * d).toInt().coerceIn(34, 108), d)
        }
    }

    private fun mirrorHorizontal(src: Bitmap): Bitmap {
        val m = Matrix().apply { preScale(-1f, 1f) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun buildSnowflakeSprite(size: Int, d: Float, detailed: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size * 0.5f
        val cy = size * 0.5f
        val r = size * 0.41f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(245, 240, 248, 255)
            strokeWidth = (if (detailed) 1.35f else 1.1f) * d
        }
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 205, 232, 255)
        }
        if (detailed) c.drawCircle(cx, cy, r * 0.92f, glow)
        for (a in 0 until 3) {
            val rad = (a * 60.0) * Math.PI / 180.0
            val dx = cos(rad).toFloat() * r
            val dy = sin(rad).toFloat() * r
            c.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, p)
            if (detailed) {
                val bx = dx * 0.60f
                val by = dy * 0.60f
                val br = r * 0.31f
                val a1 = rad + 0.68
                val a2 = rad - 0.68
                val b1x = cos(a1).toFloat() * br; val b1y = sin(a1).toFloat() * br
                val b2x = cos(a2).toFloat() * br; val b2y = sin(a2).toFloat() * br
                c.drawLine(cx + bx, cy + by, cx + bx + b1x, cy + by + b1y, p)
                c.drawLine(cx + bx, cy + by, cx + bx + b2x, cy + by + b2y, p)
                c.drawLine(cx - bx, cy - by, cx - bx - b1x, cy - by - b1y, p)
                c.drawLine(cx - bx, cy - by, cx - bx - b2x, cy - by - b2y, p)
            }
        }
        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        c.drawCircle(cx, cy, (if (detailed) 1.5f else 1.0f) * d, core)
        return bmp
    }

    private fun buildPretzelSprite(size: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size / 48f
        c.save()
        c.scale(s, s)
        val crustShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 6.2f
            color = Color.argb(230, 140, 82, 34)
        }
        val crust = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 4.6f
            color = Color.argb(245, 198, 128, 62)
        }
        val glaze = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.6f
            color = Color.argb(140, 238, 190, 128)
        }
        val path = Path().apply {
            // Classic Bavarian pretzel knot loop
            moveTo(15f, 36f)
            cubicTo(4f, 30f, 4f, 10f, 18f, 10f)
            cubicTo(28f, 10f, 30f, 22f, 24f, 27f)
            cubicTo(18f, 32f, 12f, 37f, 14f, 39f)
            moveTo(33f, 36f)
            cubicTo(44f, 30f, 44f, 10f, 30f, 10f)
            cubicTo(20f, 10f, 18f, 22f, 24f, 27f)
            cubicTo(30f, 32f, 36f, 37f, 34f, 39f)
            moveTo(12f, 32f)
            quadTo(24f, 42f, 36f, 32f)
        }
        c.drawPath(path, crustShadow)
        c.drawPath(path, crust)
        c.drawPath(path, glaze)
        // Tiny white sugar/salt crystals on pretzel
        val salt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 255, 250, 242) }
        val pts = floatArrayOf(12f, 16f, 35f, 16f, 24f, 26f, 16f, 35f, 32f, 35f, 24f, 37f)
        var i = 0
        while (i < pts.size) {
            c.drawCircle(pts[i], pts[i + 1], 1.15f, salt)
            i += 2
        }
        c.restore()
        return bmp
    }

    private fun buildGingerbreadCookieSprite(size: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size * 0.5f
        val cy = size * 0.5f
        val rOut = size * 0.42f
        val rIn = size * 0.21f
        val star = Path()
        for (i in 0 until 10) {
            val ang = Math.toRadians((i * 36.0) - 90.0)
            val rad = if ((i and 1) == 0) rOut else rIn
            val x = cx + cos(ang).toFloat() * rad
            val y = cy + sin(ang).toFloat() * rad
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()

        val dough = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 186, 118, 58)
            style = Paint.Style.FILL
        }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 132, 74, 30)
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * d
            strokeJoin = Paint.Join.ROUND
        }
        val icing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 252, 246)
            style = Paint.Style.STROKE
            strokeWidth = 1.25f * d
            strokeJoin = Paint.Join.ROUND
        }
        c.drawPath(star, dough)
        c.drawPath(star, edge)
        c.save()
        c.scale(0.76f, 0.76f, cx, cy)
        c.drawPath(star, icing)
        c.restore()
        // Festive red icing center dot
        val berry = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 232, 68, 68) }
        c.drawCircle(cx, cy, 2.2f * d, berry)
        return bmp
    }

    private fun buildCandyCaneSprite(size: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size / 48f
        c.save()
        c.scale(s, s)
        val canePath = Path().apply {
            moveTo(22f, 42f)
            lineTo(22f, 16f)
            cubicTo(22f, 6f, 36f, 6f, 36f, 15f)
            cubicTo(36f, 18f, 34f, 20f, 32f, 20f)
        }
        val whiteBase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 6.2f
            color = Color.argb(245, 250, 252, 255)
        }
        val redStripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeWidth = 6.0f
            color = Color.argb(238, 224, 52, 58)
            pathEffect = DashPathEffect(floatArrayOf(5.2f, 5.2f), 0f)
        }
        c.drawPath(canePath, whiteBase)
        c.drawPath(canePath, redStripe)
        c.restore()
        return bmp
    }

    private fun buildPineSprigSprite(w: Int, h: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = w / 96f
        c.save()
        c.scale(s, s)

        // Lush layered evergreen boughs matching 1000129593.jpg!
        val deepNeedle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 3.0f
            color = Color.argb(242, 16, 62, 34)
        }
        val midNeedle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.2f
            color = Color.argb(240, 34, 108, 56)
        }
        val brightNeedle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.5f
            color = Color.argb(220, 68, 154, 86)
        }
        val frostTip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.25f
            color = Color.argb(185, 224, 245, 238)
        }

        // Branch 1: sweeping top edge bough
        for (i in 0..17) {
            val bx = 3f + i * 5.0f
            val by = 2.5f + i * 0.42f
            val len = (17f - i * 0.62f).coerceAtLeast(6.0f)
            c.drawLine(bx, by, bx + len * 0.58f, by + len * 0.84f, deepNeedle)
            c.drawLine(bx, by, bx - len * 0.24f, by + len * 0.94f, midNeedle)
            if (i % 2 == 0) c.drawLine(bx + 1f, by + 1f, bx + len * 0.35f, by + len * 0.78f, brightNeedle)
            if (i % 3 == 0) c.drawLine(bx + len * 0.30f, by + len * 0.48f, bx + len * 0.60f, by + len * 0.88f, frostTip)
        }
        // Branch 2: diagonal corner bough
        for (i in 0..12) {
            val bx = 2.5f + i * 1.15f
            val by = 3.5f + i * 3.9f
            val len = (15.5f - i * 0.72f).coerceAtLeast(5.5f)
            c.drawLine(bx, by, bx + len * 0.92f, by + len * 0.36f, deepNeedle)
            c.drawLine(bx, by, bx + len * 0.74f, by - len * 0.24f, midNeedle)
            if (i % 2 == 1) c.drawLine(bx + 1f, by, bx + len * 0.68f, by + len * 0.16f, brightNeedle)
            if (i % 3 == 1) c.drawLine(bx + len * 0.56f, by + len * 0.22f, bx + len * 0.94f, by + len * 0.38f, frostTip)
        }

        // Sculpted brown pinecone with frosted scale highlights
        val coneFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(112, 66, 34) }
        val coneScale = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(168, 114, 68)
            style = Paint.Style.STROKE
            strokeWidth = 1.25f
        }
        val coneSnow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 240, 248, 255) }
        c.save()
        c.rotate(24f, 25f, 12f)
        c.drawOval(RectF(18f, 6.5f, 32f, 17.5f), coneFill)
        c.drawLine(20f, 9.5f, 30f, 9.5f, coneScale)
        c.drawLine(19f, 12.5f, 31f, 12.5f, coneScale)
        c.drawLine(21f, 15.2f, 29f, 15.2f, coneScale)
        c.drawCircle(22f, 8.5f, 1.3f, coneSnow)
        c.restore()

        // Glossy Christmas ornament bauble tucked into corner needles (gold + crimson highlight!)
        val baubleCx = 12.5f
        val baubleCy = 26.5f
        val baubleR = 6.2f
        val baublePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                baubleCx - 2.0f, baubleCy - 2.2f, baubleR * 1.35f,
                intArrayOf(Color.rgb(255, 224, 130), Color.rgb(228, 52, 54), Color.rgb(138, 16, 22)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(baubleCx, baubleCy, baubleR, baublePaint)
        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 194, 92) }
        c.drawRect(baubleCx - 2.0f, baubleCy - baubleR - 1.5f, baubleCx + 2.0f, baubleCy - baubleR + 1.0f, capPaint)
        val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 255, 255, 245) }
        c.drawCircle(baubleCx - 2.1f, baubleCy - 2.1f, 1.6f, specPaint)

        // Glossy red holly berries with highlights
        val berryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 34, 46) }
        val berryHi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 255, 228, 228) }
        val berries = floatArrayOf(11f, 11.5f, 16.5f, 15.5f, 40f, 9.5f, 45f, 12.2f, 42f, 15.5f)
        var bi = 0
        while (bi < berries.size) {
            val bx = berries[bi]; val by = berries[bi + 1]
            c.drawCircle(bx, by, 3.1f, berryPaint)
            c.drawCircle(bx - 0.95f, by - 0.95f, 1.0f, berryHi)
            bi += 2
        }

        c.restore()
        return bmp
    }

    private fun buildSantaHatSprite(size: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size / 48f
        c.save()
        c.scale(s, s)

        // Red velvet Santa hat cone leaning cleanly right
        val hatPath = Path().apply {
            moveTo(6f, 28f)
            cubicTo(11f, 8f, 28f, 4f, 40f, 16f)
            cubicTo(42f, 19f, 42f, 25f, 39f, 28f)
            cubicTo(34f, 22f, 29f, 24f, 31f, 31f)
            lineTo(6f, 28f)
            close()
        }
        val hatFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                6f, 6f, 38f, 30f,
                intArrayOf(Color.rgb(236, 46, 54), Color.rgb(184, 20, 30)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        c.drawPath(hatPath, hatFill)

        // Soft white fur trim along brim
        val furShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(80, 130, 148, 175) }
        val furFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 251, 255) }
        c.save()
        c.rotate(14f, 20f, 30f)
        val brim = RectF(4f, 24f, 34f, 34f)
        c.drawRoundRect(RectF(4f, 25.5f, 34f, 35.5f), 5f, 5f, furShadow)
        c.drawRoundRect(brim, 5f, 5f, furFill)
        c.restore()

        // Fluffy white pom-pom at hat tip
        c.drawCircle(41f, 27.5f, 5.2f, furShadow)
        c.drawCircle(40.5f, 26.8f, 5.0f, furFill)

        c.restore()
        return bmp
    }
}

// =========================================================================
// FAST SHARED FROSTED BLUR ENGINE (Blurs All Translucent Glass With Zero Lag!)
// =========================================================================
object FrostedGlassBlurEngine {
    @Volatile private var blurredBg: Bitmap? = null
    @Volatile private var screenW: Int = 0
    @Volatile private var screenH: Int = 0
    @Volatile private var cacheKey: String = ""
    @Volatile var isFastCapturePass: Boolean = false

    // Reusable zero-GC scratch arrays for one-time & API 26-30 software blur
    private var pixScratch = IntArray(0)
    private var tmpScratch = IntArray(0)

    fun getBitmap(): Bitmap? {
        val b = blurredBg
        return if (b != null && !b.isRecycled) b else null
    }

    fun getScale(): Float {
        val b = blurredBg ?: return 0.10f
        if (screenW <= 0) return 0.10f
        return b.width.toFloat() / screenW.toFloat()
    }

    /**
     * Builds the softly blurred theme backdrop ONCE per theme/orientation change (<0.5ms).
     * Never runs per-frame CPU blur during scrolling or snowfall -> keeps UI at silky 60-120 FPS!
     */
    fun ensureThemeBackdrop(theme: LiquidTheme, fullW: Int, fullH: Int, chromeOn: Boolean) {
        if (fullW <= 0 || fullH <= 0) return
        val key = (((theme.bgBase).toString()) + "_" + ((theme.accent).toString()) + "_" + ((theme.sec).toString()) + "_" + ((fullW).toString()) + "x" + ((fullH).toString()) + "_" + ((chromeOn).toString()))
        if (key == cacheKey && blurredBg != null && !blurredBg!!.isRecycled) return
        cacheKey = key
        screenW = fullW
        screenH = fullH

        val bw = (fullW / 12).coerceIn(64, 112)
        val bh = (fullH / 12).coerceIn(120, 224)
        try {
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val base = Paint(Paint.ANTI_ALIAS_FLAG)
            base.shader = LinearGradient(
                0f, 0f, bw.toFloat(), bh.toFloat(),
                intArrayOf(theme.bgBase, theme.bgDeep1, theme.bgDeep2),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), base)

            val orb = Paint(Paint.ANTI_ALIAS_FLAG)
            val dim = maxOf(bw, bh).toFloat()
            fun spot(cx: Float, cy: Float, r: Float, col: Int, a: Float) {
                orb.shader = RadialGradient(
                    cx, cy, r.coerceAtLeast(1f),
                    intArrayOf(LiquidGlassCatalog.withAlpha(col, a), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.72f),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(cx, cy, r, orb)
            }
            spot(bw * 0.22f, bh * 0.14f, dim * 0.58f, theme.accent, 0.50f)
            spot(bw * 0.82f, bh * 0.52f, dim * 0.52f, theme.sec, 0.42f)
            spot(bw * 0.35f, bh * 0.86f, dim * 0.50f, theme.accentBright, 0.30f)
            if (chromeOn) {
                spot(bw * 0.65f, bh * 0.26f, dim * 0.44f, 0xFFE2E8F0.toInt(), 0.28f)
            }
            fastBoxBlur(bmp, 3)
            fastBoxBlur(bmp, 2)

            val old = blurredBg
            blurredBg = bmp
            if (old != null && old !== bmp && !old.isRecycled) {
                try { old.recycle() } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    /** Zero-allocation box blur reusing scratch IntArrays (safe on UI thread for tiny bitmaps). */
    fun fastBoxBlur(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        if (w < 3 || h < 3 || radius < 1) return
        val n = w * h
        if (pixScratch.size < n) pixScratch = IntArray(n)
        if (tmpScratch.size < n) tmpScratch = IntArray(n)
        val pix = pixScratch
        val tmp = tmpScratch
        val r = radius.coerceAtMost((min(w, h) - 1) / 2).coerceAtLeast(1)
        val div = r * 2 + 1
        bmp.getPixels(pix, 0, w, 0, 0, w, h)

        for (y in 0 until h) {
            val rowOff = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = pix[rowOff + i.coerceIn(0, w - 1)]
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[rowOff + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val rem = pix[rowOff + (x - r).coerceIn(0, w - 1)]
                val add = pix[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = tmp[i.coerceIn(0, h - 1) * w + x]
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                pix[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val rem = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                val add = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
        bmp.setPixels(pix, 0, w, 0, 0, w, h)
    }
}

// =========================================================================
// TRUE 60-120 FPS HARDWARE GPU BACKDROP BLUR NODE (Android 12+ / API 31+)
// Uses RenderNode + RenderEffect.createBlurEffect directly on GPU (0ms CPU blur!)
// =========================================================================
@TargetApi(Build.VERSION_CODES.S)
private class HardwareBackdropBlurNode(name: String, private val blurRadiusPx: Float) {
    private val node = RenderNode(name)
    private val pad = (blurRadiusPx * 1.15f).toInt().coerceIn(8, 30)
    private var lastW = -1
    private var lastH = -1

    init {
        val r = (blurRadiusPx * AutoGraphicsProfile.blurScale()).coerceAtLeast(1f)
        node.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
    }

    fun recordAndDraw(
        targetCanvas: Canvas,
        w: Int,
        h: Int,
        bgColor: Int,
        zoom: Float,
        drawContent: (Canvas) -> Unit
    ) {
        if (w <= 0 || h <= 0) return
        val nw = w + pad * 2
        val nh = h + pad * 2
        if (nw != lastW || nh != lastH) {
            lastW = nw
            lastH = nh
            node.setPosition(0, 0, nw, nh)
        }
        val rc = node.beginRecording(nw, nh)
        try {
            rc.drawColor(bgColor)
            rc.save()
            rc.translate(pad.toFloat(), pad.toFloat())
            if (zoom > 1.001f) {
                rc.scale(zoom, zoom, w * 0.5f, h * 0.5f)
            }
            drawContent(rc)
            rc.restore()
        } finally {
            node.endRecording()
        }
        targetCanvas.save()
        targetCanvas.translate(-pad.toFloat(), -pad.toFloat())
        targetCanvas.drawRenderNode(node)
        targetCanvas.restore()
    }

    fun discard() {
        try { node.discardDisplayList() } catch (_: Throwable) {}
    }
}

// =========================================================================
// v286 REAL LIVE BACKDROP BLUR ENGINE FOR iOS LIQUID GLASS CARDS
// - Captures the ACTUAL live background layers (AnimatedBg + HdBg + Chrome + Snow)
// - Android 12+ (API 31+): 1 shared GPU RenderNode + RenderEffect.createBlurEffect (0ms CPU!)
// - Android 8-11 (API 26-30): 1 shared 1/7-scale zero-GC 2-pass Gaussian box blur
// - Pixel-perfect window alignment during ScrollView scroll, tab swipes & card drag!
// =========================================================================

// =========================================================================
// KYANT LIQUID GLASS 2.0.2 OPTICS (Pure Android API 31/33+, Zero AndroidX)
// Vibrancy (1.45x sat) -> Blur -> AGSL SDF RoundedRect Refraction + RGB Dispersion
// =========================================================================
@TargetApi(Build.VERSION_CODES.S)
private object KyantVibrancyHelper {
    val vibrancyMatrix: ColorMatrix by lazy {
        val sat = 1.48f
        val inv = 1f - sat
        val r = 0.213f * inv
        val g = 0.715f * inv
        val b = 0.072f * inv
        ColorMatrix(floatArrayOf(
            r + sat, g, b, 0f, 4f,
            r, g + sat, b, 0f, 4f,
            r, g, b + sat, 0f, 4f,
            0f, 0f, 0f, 1f, 0f
        ))
    }

    fun blurWithVibrancy(radiusPx: Float): RenderEffect {
        val vib = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(vibrancyMatrix))
        return if (radiusPx > 0.5f) {
            val blur = RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            RenderEffect.createChainEffect(blur, vib)
        } else {
            vib
        }
    }
}

@TargetApi(Build.VERSION_CODES.TIRAMISU)
private class KyantLensRenderNode(
    name: String,
    private val blurRadiusPx: Float,
    private val refractionHeightPx: Float,
    private val refractionAmountPx: Float,
    private val depthEffect: Boolean,
    private val chromaticAberration: Boolean,
    private val applyBlurAndVibrancy: Boolean
) {
    private val node = RenderNode(name)
    private var shader: RuntimeShader? = try { RuntimeShader(AGSL_LENS) } catch (_: Throwable) { null }
    private var lastW = -1
    private var lastH = -1
    private var lastR = -1f
    private var lastIntensity = -1f

    fun recordAndDraw(
        targetCanvas: Canvas,
        w: Int,
        h: Int,
        cornerRadiusPx: Float,
        intensity: Float,
        bgColor: Int,
        zoom: Float,
        drawContent: (Canvas) -> Unit
    ): Boolean {
        if (w <= 0 || h <= 0 || !targetCanvas.isHardwareAccelerated) return false
        val sh = shader ?: return false
        val clampedIntensity = intensity.coerceIn(0.0f, 1.5f)
        val effR = cornerRadiusPx.coerceIn(1f, min(w, h) * 0.5f)

        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            node.setPosition(0, 0, w, h)
        }
        val needEffectUpdate = (effR != lastR || kotlin.math.abs(clampedIntensity - lastIntensity) > 0.015f || lastR < 0f)
        if (needEffectUpdate) {
            lastR = effR
            lastIntensity = clampedIntensity
            try {
                sh.setFloatUniform("size", w.toFloat(), h.toFloat())
                sh.setFloatUniform("radius", effR)
                sh.setFloatUniform("refractionHeight", (refractionHeightPx * clampedIntensity).coerceAtLeast(1f))
                sh.setFloatUniform("refractionAmount", (refractionAmountPx * clampedIntensity).coerceAtLeast(0.5f))
                sh.setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
                sh.setFloatUniform("chromaticAberration", if (chromaticAberration && clampedIntensity > 0.15f) 1f else 0f)
                val lensFx = RenderEffect.createRuntimeShaderEffect(sh, "content")
                val finalFx = if (applyBlurAndVibrancy) {
                    val bRad = (blurRadiusPx * AutoGraphicsProfile.blurScale()).coerceAtLeast(0f)
                    val baseFx = KyantVibrancyHelper.blurWithVibrancy(bRad)
                    RenderEffect.createChainEffect(lensFx, baseFx)
                } else {
                    lensFx
                }
                node.setRenderEffect(finalFx)
            } catch (_: Throwable) {
                return false
            }
        }
        val rc = node.beginRecording(w, h)
        try {
            if (bgColor != Color.TRANSPARENT) rc.drawColor(bgColor)
            rc.save()
            if (zoom > 1.001f) {
                rc.scale(zoom, zoom, w * 0.5f, h * 0.5f)
            }
            drawContent(rc)
            rc.restore()
        } finally {
            node.endRecording()
        }
        targetCanvas.drawRenderNode(node)
        return true
    }

    fun discard() {
        try { node.discardDisplayList() } catch (_: Throwable) {}
    }

    companion object {
        private const val AGSL_LENS = """
            uniform shader content;
            uniform float2 size;
            uniform float radius;
            uniform float refractionHeight;
            uniform float refractionAmount;
            uniform float depthEffect;
            uniform float chromaticAberration;

            float sdRoundedBox(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + float2(r, r);
                return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
            }

            float2 gradRoundedBox(float2 p, float2 b, float r) {
                float2 s = sign(p);
                float2 q = abs(p) - b + float2(r, r);
                if (q.x > 0.0 && q.y > 0.0) {
                    return s * normalize(q + float2(0.0001, 0.0001));
                }
                return (q.x > q.y) ? float2(s.x, 0.0) : float2(0.0, s.y);
            }

            half4 main(float2 coord) {
                float2 halfSize = max(size * 0.5, float2(1.0, 1.0));
                float r = min(radius, min(halfSize.x, halfSize.y));
                float2 p = coord - halfSize;
                float d = sdRoundedBox(p, halfSize, r);
                if (d > 0.5) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }
                float distIn = max(-d, 0.0);
                float h = max(refractionHeight, 1.0);
                float t = clamp(1.0 - distIn / h, 0.0, 1.0);
                float curve = 1.0 - sqrt(max(1.0 - t * t, 0.0));
                float2 n = gradRoundedBox(p, halfSize, r);
                float2 disp = -n * (curve * refractionAmount);
                if (depthEffect > 0.5) {
                    float2 cDir = p / max(length(halfSize), 1.0);
                    disp += cDir * (curve * refractionAmount * 0.24);
                }
                float2 uvMin = float2(0.5, 0.5);
                float2 uvMax = max(size - float2(0.5, 0.5), uvMin);
                float2 uvBase = clamp(coord + disp, uvMin, uvMax);
                if (chromaticAberration > 0.5) {
                    float2 ca = -n * (curve * refractionAmount * 0.16);
                    half4 cR = content.eval(clamp(uvBase + ca, uvMin, uvMax));
                    half4 cG = content.eval(uvBase);
                    half4 cB = content.eval(clamp(uvBase - ca, uvMin, uvMax));
                    return half4(cR.r, cG.g, cB.b, cG.a);
                }
                return content.eval(uvBase);
            }
        """
    }
}

object LiveCardBackdropBlurEngine {
    private var bgRef: WeakReference<View>? = null
    private var hdBgRef: WeakReference<View>? = null
    private var shaderRef: WeakReference<View>? = null
    private var snowRef: WeakReference<View>? = null

    private val hostViews = ArrayList<WeakReference<View>>(24)
    private val bgWinLoc = IntArray(2)
    private val hostWinLoc = IntArray(2)
    private val fullDstRect = RectF()
    private val swBlurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Volatile var isNavBarCapturing: Boolean = false
    @Volatile var isRecordingBg: Boolean = false
    private var backdropDirty: Boolean = true
    private var lastRecordMs: Long = 0L
    private var lastBgTickInvalidateMs: Long = 0L

    // API 31+ GPU RenderNode holder (stored as Any for API 26-30 verifier safety)
    private var gpuNodeHolder: Any? = null
    private var gpuW: Int = -1
    private var gpuH: Int = -1
    private var gpuBlurRadius: Float = -1f

    // API 26-30 software fallback bitmap
    private var swBmp: Bitmap? = null
    private var swCanvas: Canvas? = null

    fun bindSources(bgView: View?, hdBgView: View?, shaderView: View?, snowView: View?) {
        bgRef = if (bgView != null) WeakReference(bgView) else null
        hdBgRef = if (hdBgView != null) WeakReference(hdBgView) else null
        shaderRef = if (shaderView != null) WeakReference(shaderView) else null
        snowRef = if (snowView != null) WeakReference(snowView) else null
        backdropDirty = true
        lastRecordMs = 0L
    }

    fun clearHosts() {
        hostViews.clear()
        backdropDirty = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try { (gpuNodeHolder as? RenderNode)?.discardDisplayList() } catch (_: Throwable) {}
        }
        gpuW = -1
        gpuH = -1
    }

    fun registerHost(v: View) {
        var exists = false
        val it = hostViews.iterator()
        while (it.hasNext()) {
            val cur = it.next().get()
            if (cur == null) {
                it.remove()
            } else if (cur === v) {
                exists = true
            }
        }
        if (!exists) {
            hostViews.add(WeakReference(v))
        }
    }

    fun markBackdropDirty(forceImmediate: Boolean) {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS) return
        backdropDirty = true
        val now = android.os.SystemClock.uptimeMillis()
        if (forceImmediate || now - lastBgTickInvalidateMs >= 48L) {
            lastBgTickInvalidateMs = now
            invalidateVisibleHosts()
        }
    }

    private var invalidateScheduled: Boolean = false
    private val frameInvalidateCallback = android.view.Choreographer.FrameCallback {
        invalidateScheduled = false
        invalidateVisibleHostsNow()
    }

    fun invalidateVisibleHosts() {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS) return
        if (!invalidateScheduled) {
            invalidateScheduled = true
            try { android.view.Choreographer.getInstance().postFrameCallback(frameInvalidateCallback) }
            catch (_: Throwable) { invalidateScheduled = false }
        }
    }

    private fun invalidateVisibleHostsNow() {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS) return
        val bgV = bgRef?.get()
        val screenH = bgV?.height?.takeIf { it > 0 } ?: 2600
        val it = hostViews.iterator()
        while (it.hasNext()) {
            val v = it.next().get()
            if (v == null) {
                it.remove()
                continue
            }
            if (!v.isAttachedToWindow || !v.isShown || v.width <= 0 || v.height <= 0) continue
            v.getLocationInWindow(hostWinLoc)
            val topY = hostWinLoc[1]
            val botY = topY + v.height
            if (botY >= -120 && topY <= screenH + 120) {
                v.invalidate()
            }
        }
    }

    fun releaseAll() {
        invalidateScheduled = false
        try {
            android.view.Choreographer.getInstance().removeFrameCallback(frameInvalidateCallback)
        } catch (_: Throwable) {}
        clearHosts()
        bgRef = null
        hdBgRef = null
        shaderRef = null
        snowRef = null
        swBmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
        swBmp = null
        swCanvas = null
    }

    fun getBackgroundWindowLocation(outLoc: IntArray): Boolean {
        val bgV = bgRef?.get() ?: return false
        if (!bgV.isAttachedToWindow || bgV.width <= 0 || bgV.height <= 0) return false
        bgV.getLocationInWindow(outLoc)
        return true
    }

    private fun drawRawBackgroundLayers(rc: Canvas) {
        val bgV = bgRef?.get() ?: return
        bgV.draw(rc)
        val hdV = hdBgRef?.get()
        if (hdV != null && hdV.visibility == View.VISIBLE && hdV.width > 0) hdV.draw(rc)
        val shV = shaderRef?.get()
        if (shV != null && shV.visibility == View.VISIBLE && shV.width > 0) shV.draw(rc)
        val snV = snowRef?.get()
        if (snV != null && snV.visibility == View.VISIBLE && snV.width > 0) snV.draw(rc)
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun ensureGpuBlurredNode(bgV: View): RenderNode? {
        val w = bgV.width
        val h = bgV.height
        if (w <= 0 || h <= 0) return null
        val density = bgV.resources.displayMetrics.density.coerceAtLeast(1f)
        // v288: Crisp iOS frosted-glass blur radius (10..19px) so background grid/titanium lines stay visibly frosted instead of vanishing!
        val desiredR = (10.5f * density * AutoGraphicsProfile.blurScale()).coerceIn(14f, 28f)
        var node = gpuNodeHolder as? RenderNode
        if (node == null) {
            node = RenderNode(StrVault.m(1363062667, byteArrayOf(-90,10,-61,109,93,-65,-31,124,121,33,35,104,13,101,17,-23)))
            gpuNodeHolder = node
            gpuBlurRadius = -1f
        }
        if (gpuBlurRadius != desiredR) {
            gpuBlurRadius = desiredR
            node.setRenderEffect(KyantVibrancyHelper.blurWithVibrancy(desiredR))
            backdropDirty = true
        }
        val sizeChanged = (w != gpuW || h != gpuH)
        if (sizeChanged) {
            gpuW = w
            gpuH = h
            node.setPosition(0, 0, w, h)
            backdropDirty = true
        }
        val now = android.os.SystemClock.uptimeMillis()
        val needRecord = sizeChanged || !node.hasDisplayList() || (backdropDirty && (now - lastRecordMs >= 32L || lastRecordMs == 0L))
        if (needRecord && !isRecordingBg) {
            isRecordingBg = true
            backdropDirty = false
            lastRecordMs = now
            try {
                val rc = node.beginRecording(w, h)
                try {
                    drawRawBackgroundLayers(rc)
                } finally {
                    node.endRecording()
                }
            } catch (_: Throwable) {
            } finally {
                isRecordingBg = false
            }
        }
        return if (node.hasDisplayList()) node else null
    }

    private fun ensureSoftwareBlurredBitmap(bgV: View): Bitmap? {
        val w = bgV.width
        val h = bgV.height
        if (w <= 0 || h <= 0) return null
        val scale = 5
        val bw = (w / scale).coerceIn(108, 240)
        val bh = (h / scale).coerceIn(192, 420)
        var bmp = swBmp
        val sizeChanged = (bmp == null || bmp.isRecycled || bmp.width != bw || bmp.height != bh)
        val now = android.os.SystemClock.uptimeMillis()
        val needRecord = sizeChanged || (backdropDirty && (now - lastRecordMs >= 45L || lastRecordMs == 0L))
        if (needRecord && !isRecordingBg) {
            if (sizeChanged) {
                bmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                swBmp = bmp
                swCanvas = Canvas(bmp)
            }
            val sc = swCanvas ?: return bmp
            isRecordingBg = true
            backdropDirty = false
            lastRecordMs = now
            try {
                sc.save()
                sc.scale(bw.toFloat() / w.toFloat(), bh.toFloat() / h.toFloat())
                drawRawBackgroundLayers(sc)
                sc.restore()
                val targetBmp = bmp
                if (targetBmp != null && !targetBmp.isRecycled) {
                    FrostedGlassBlurEngine.fastBoxBlur(targetBmp, 2)
                }
            } catch (_: Throwable) {
            } finally {
                isRecordingBg = false
            }
        }
        return swBmp?.takeIf { !it.isRecycled }
    }

    @TargetApi(Build.VERSION_CODES.S)
    fun obtainGpuBackdropForLens(host: View, outOffset: FloatArray): RenderNode? {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS || isNavBarCapturing || isRecordingBg) return null
        val bgV = bgRef?.get() ?: return null
        if (!bgV.isAttachedToWindow || bgV.width <= 0 || bgV.height <= 0) return null
        val node = ensureGpuBlurredNode(bgV) ?: return null
        bgV.getLocationInWindow(bgWinLoc)
        host.getLocationInWindow(hostWinLoc)
        outOffset[0] = (bgWinLoc[0] - hostWinLoc[0]).toFloat()
        outOffset[1] = (bgWinLoc[1] - hostWinLoc[1]).toFloat()
        return node
    }

    fun drawAlignedBackdrop(canvas: Canvas, host: View): Boolean {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS || isNavBarCapturing || isRecordingBg) return false
        val bgV = bgRef?.get() ?: return false
        if (!bgV.isAttachedToWindow || bgV.width <= 0 || bgV.height <= 0) return false
        bgV.getLocationInWindow(bgWinLoc)
        host.getLocationInWindow(hostWinLoc)
        val dx = (bgWinLoc[0] - hostWinLoc[0]).toFloat()
        val dy = (bgWinLoc[1] - hostWinLoc[1]).toFloat()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
            val node = ensureGpuBlurredNode(bgV) ?: return false
            canvas.save()
            canvas.translate(dx, dy)
            canvas.drawRenderNode(node)
            canvas.restore()
            return true
        }
        val bmp = ensureSoftwareBlurredBitmap(bgV) ?: return false
        fullDstRect.set(dx, dy, dx + bgV.width.toFloat(), dy + bgV.height.toFloat())
        canvas.drawBitmap(bmp, null, fullDstRect, swBlurPaint)
        return true
    }
}


// =========================================================================
// LIVE 60-120 FPS GPU FROSTED-BLUR FLOATING BOTTOM NAV BAR
// - On Android 12+ (API 31+): pure GPU RenderNode + RenderEffect blur (updates EVERY scroll pixel!)
// - On Android 8-11 (API 26-30): zero-GC culled 1/10-scale live capture with exact scrollY tracking!
// =========================================================================
class FrostedNavBarLayout(context: Context, private val theme: LiquidTheme) : FrameLayout(context) {
    private val density = context.resources.displayMetrics.density
    private var bgSourceRef: WeakReference<View>? = null
    private var hdBgSourceRef: WeakReference<View>? = null
    private var shaderSourceRef: WeakReference<View>? = null
    private var snowSourceRef: WeakReference<View>? = null
    private var scrollSourceRef: WeakReference<ScrollView>? = null

    private var hwBlurHolder: Any? = null
    private var kyantLensHolder: Any? = null
    private var blurBmp: Bitmap? = null
    private var blurCanvas: Canvas? = null
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val frostTintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1.1f, context.resources.displayMetrics)
    }
    private val clipPath = Path()
    private val boundsRect = RectF()
    private val dstRect = RectF()
    private val navLoc = IntArray(2)
    private val srcLoc = IntArray(2)
    private var isCapturing = false
    private var dirtyBlur = true
    private var lastCaptureMs = 0L

    init {
        setWillNotDraw(false)
        // Keep clipChildren/clipToPadding/clipToOutline FALSE so LiquidDropletNavLensView
        // can grow LARGER than the nav bar when held & dragged!
        clipChildren = false
        clipToPadding = false
        clipToOutline = false
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (v.width > 0 && v.height > 0) {
                    val r = min(v.width, v.height) * 0.5f
                    outline.setRoundRect(0, 0, v.width, v.height, r)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            kyantLensHolder = KyantLensRenderNode(
                name = "kyant_nav_lens",
                blurRadiusPx = (8.5f * density).coerceIn(12f, 24f),
                refractionHeightPx = (22f * density).coerceIn(28f, 64f),
                refractionAmountPx = (22f * density).coerceIn(28f, 64f),
                depthEffect = true,
                chromaticAberration = false,
                applyBlurAndVibrancy = true
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hwBlurHolder = HardwareBackdropBlurNode(StrVault.x(48700, byteArrayOf(-92,13,-6,-2,36), byteArrayOf(-115,97,-87,65,-122,8)), (9.5f * density).coerceIn(12f, 26f))
        }
    }

    fun bindBlurSources(bgView: View?, hdBgView: View?, shaderView: View?, snowView: View?, scrollView: ScrollView?) {
        bgSourceRef = if (bgView != null) WeakReference(bgView) else null
        hdBgSourceRef = if (hdBgView != null) WeakReference(hdBgView) else null
        shaderSourceRef = if (shaderView != null) WeakReference(shaderView) else null
        snowSourceRef = if (snowView != null) WeakReference(snowView) else null
        scrollSourceRef = if (scrollView != null) WeakReference(scrollView) else null
        dirtyBlur = true
        invalidate()
    }

    fun requestBlurRefresh() {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS || !isAttachedToWindow) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastCaptureMs >= 16L) {
            dirtyBlur = true
            lastCaptureMs = now
            postInvalidateOnAnimation()
        }
    }

    /**
     * Draws the exact live backdrop (theme + chrome + falling snow/pretzels + SCROLLED content
     * with exact -scrollX/-scrollY and overscroll stretch!) aligned to targetWinX/targetWinY.
     */
    fun drawLiveBackdropAligned(
        targetCanvas: Canvas,
        targetWinX: Float,
        targetWinY: Float,
        scaleX: Float,
        scaleY: Float,
        fastMode: Boolean
    ) {
        val prevFast = FrostedGlassBlurEngine.isFastCapturePass
        FrostedGlassBlurEngine.isFastCapturePass = fastMode
        try {
            // 1. Live background layers (theme + animated chrome + falling snow/pretzels)
            val bgV = bgSourceRef?.get()
            if (bgV != null && bgV.isAttachedToWindow && bgV.width > 0 && bgV.height > 0) {
                bgV.getLocationInWindow(srcLoc)
                targetCanvas.save()
                targetCanvas.scale(scaleX, scaleY)
                targetCanvas.translate(srcLoc[0].toFloat() - targetWinX, srcLoc[1].toFloat() - targetWinY)
                bgV.draw(targetCanvas)
                val hdV = hdBgSourceRef?.get()
                if (hdV != null && hdV.visibility == View.VISIBLE && hdV.width > 0) hdV.draw(targetCanvas)
                val shV = shaderSourceRef?.get()
                if (shV != null && shV.visibility == View.VISIBLE && shV.width > 0) shV.draw(targetCanvas)
                val snV = snowSourceRef?.get()
                if (snV != null && snV.visibility == View.VISIBLE && snV.width > 0) snV.draw(targetCanvas)
                targetCanvas.restore()
            }

            // 2. Live scrolled content with EXACT -scrollX/-scrollY & SpringOverscroll stretch!
            val scV = scrollSourceRef?.get()
            if (scV != null && scV.isAttachedToWindow && scV.width > 0 && scV.height > 0 && scV.childCount > 0) {
                val contentChild = scV.getChildAt(0) ?: return
                scV.getLocationInWindow(srcLoc)
                targetCanvas.save()
                targetCanvas.scale(scaleX, scaleY)
                // CRITICAL FIX: Android View.draw(Canvas) does NOT subtract scrollX/scrollY automatically!
                val tx = (srcLoc[0].toFloat() - targetWinX) - scV.scrollX.toFloat() + contentChild.left.toFloat() + contentChild.translationX
                val ty = (srcLoc[1].toFloat() - targetWinY) - scV.scrollY.toFloat() + contentChild.top.toFloat() + contentChild.translationY
                targetCanvas.translate(tx, ty)
                if (contentChild.scaleY != 1f) {
                    targetCanvas.scale(1f, contentChild.scaleY, contentChild.pivotX, contentChild.pivotY)
                }
                contentChild.draw(targetCanvas)
                targetCanvas.restore()
            }
        } catch (_: Throwable) {
        } finally {
            FrostedGlassBlurEngine.isFastCapturePass = prevFast
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val isM3 = LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3
        val r = if (isM3) (20f * density).coerceAtMost(min(w, h) * 0.5f) else min(w, h) * 0.5f
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        dstRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, r, r, Path.Direction.CW)
        if (isM3) {
            val m3 = M3DesignSystem.schemeFor(theme)
            frostTintPaint.shader = null
            frostTintPaint.color = m3.surfaceContainer
            borderPaint.strokeWidth = (0.35f * density).coerceIn(0.65f, 1.0f)
            borderPaint.shader = null
            borderPaint.color = m3.outline
        } else {
            val ar = Color.red(theme.accent); val ag = Color.green(theme.accent); val ab = Color.blue(theme.accent)
            borderPaint.strokeWidth = (1.1f * density).coerceAtLeast(1.05f)
            frostTintPaint.color = Color.WHITE
            // iOS 26 floating glass capsule: smoke material with bright top refraction, never a dark slab.
            frostTintPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.argb(148, (46 + ar / 14).coerceAtMost(72), (60 + ag / 14).coerceAtMost(86), (92 + ab / 12).coerceAtMost(118)),
                    Color.argb(112, 12, 20, 38),
                    Color.argb(130, (28 + ar / 16).coerceAtMost(56), (42 + ag / 16).coerceAtMost(70), (66 + ab / 14).coerceAtMost(96))
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
            borderPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    Color.argb(228, 255, 255, 255),
                    Color.argb(48, 255, 255, 255),
                    Color.argb(148, (190 + ar / 5).coerceAtMost(255), (198 + ag / 5).coerceAtMost(255), (214 + ab / 5).coerceAtMost(255))
                ),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        dirtyBlur = false
    }

    private fun refreshSoftwareBlurFallback(w: Int, h: Int) {
        return
        if (isCapturing || w <= 0 || h <= 0) return
        val now = android.os.SystemClock.uptimeMillis()
        if (!dirtyBlur && (now - lastCaptureMs) < 90L) return
        dirtyBlur = false
        lastCaptureMs = now

        val scale = 10
        val bw = (w / scale).coerceIn(28, 76)
        val bh = (h / scale).coerceIn(6, 20)
        var bmp = blurBmp
        if (bmp == null || bmp.isRecycled || bmp.width != bw || bmp.height != bh) {
            bmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            blurBmp = bmp
            blurCanvas = Canvas(bmp)
        }
        val bc = blurCanvas ?: return

        isCapturing = true
        try {
            getLocationInWindow(navLoc)
            bc.save()
            bc.drawColor(theme.bgDeep1)
            drawLiveBackdropAligned(
                bc,
                navLoc[0].toFloat(), navLoc[1].toFloat(),
                bw.toFloat() / w.toFloat(), bh.toFloat() / h.toFloat(),
                fastMode = true
            )
            bc.restore()
            FrostedGlassBlurEngine.fastBoxBlur(bmp, 2)
        } catch (_: Throwable) {
        } finally {
            isCapturing = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val isM3 = (LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3)
        val r = if (isM3) (20f * density).coerceAtMost(min(w, h) * 0.5f) else min(w, h) * 0.5f
        if (!isM3 && !isCapturing) {
            isCapturing = true
            LiveCardBackdropBlurEngine.isNavBarCapturing = true
            try {
                getLocationInWindow(navLoc)
                val wx = navLoc[0].toFloat()
                val wy = navLoc[1].toFloat()
                canvas.save()
                canvas.clipPath(clipPath)
                var drewLive = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
                    val lensNode = kyantLensHolder as? KyantLensRenderNode
                    if (lensNode != null) {
                        drewLive = lensNode.recordAndDraw(canvas, w, h, r, 1f, theme.bgBase, 1f) { rc ->
                            drawLiveBackdropAligned(rc, wx, wy, 1f, 1f, fastMode = true)
                        }
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
                    val blurNode = hwBlurHolder as? HardwareBackdropBlurNode
                    if (blurNode != null) {
                        blurNode.recordAndDraw(canvas, w, h, theme.bgBase, 1f) { rc ->
                            drawLiveBackdropAligned(rc, wx, wy, 1f, 1f, fastMode = true)
                        }
                        drewLive = true
                    }
                }
                if (drewLive) {
                    // Kyant LiquidBottomTabs translucent dark glass overlay (0xFF121212 @ 38%)
                    blurPaint.shader = null
                    blurPaint.color = Color.argb(96, 16, 18, 24)
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), blurPaint)
                } else {
                    canvas.drawRoundRect(boundsRect, r, r, frostTintPaint)
                }
                canvas.restore()
            } catch (_: Throwable) {
                canvas.drawRoundRect(boundsRect, r, r, frostTintPaint)
            } finally {
                LiveCardBackdropBlurEngine.isNavBarCapturing = false
                isCapturing = false
            }
        } else {
            canvas.drawRoundRect(boundsRect, r, r, frostTintPaint)
        }
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.MATERIAL3) {
            blurPaint.shader = LinearGradient(
                0f, 0f, 0f, (h * 0.46f).coerceAtLeast(12f),
                intArrayOf(Color.argb(62, 255, 255, 255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(0f, 0f, w.toFloat(), h * 0.46f, blurPaint)
            // Diagonal liquid-glass reflection streak.
            blurPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(54, 255, 255, 255), Color.argb(16, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.32f, 0.50f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), blurPaint)
            canvas.restore()
            blurPaint.shader = null
            // Bright top glass highlight line.
            blurPaint.color = Color.argb(178, 255, 255, 255)
            blurPaint.strokeWidth = Math.max(1f, 0.9f * density)
            blurPaint.style = Paint.Style.STROKE
            val gl = r * 0.55f
            canvas.drawLine(gl, 1.4f * density, w - gl, 1.4f * density, blurPaint)
            blurPaint.style = Paint.Style.FILL
        }
        val half = borderPaint.strokeWidth * 0.5f
        canvas.drawRoundRect(
            half, half, w - half, h - half,
            (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f),
            borderPaint
        )
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            (kyantLensHolder as? KyantLensRenderNode)?.discard()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (hwBlurHolder as? HardwareBackdropBlurNode)?.discard()
        }
        blurBmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
        blurBmp = null
        blurCanvas = null
        super.onDetachedFromWindow()
    }
}

// =========================================================================
// iOS 26 LIQUID DROPLET NAV LENS VIEW (60-120 FPS GPU LIGHTER BLUR!)
// - Expands LARGER than the nav bar when held/dragged (overflows top & bottom!)
// - Organically wobbles & morphs like a live glass droplet with drag velocity
// - Real live LIGHTER GPU blur (~4.5dp radius vs bar's ~11.5dp!) + clean single glass border
// =========================================================================
class LiquidDropletNavLensView(context: Context, private val theme: LiquidTheme) : View(context) {
    private val density = context.resources.displayMetrics.density
    private var parentBarRef: WeakReference<FrostedNavBarLayout>? = null
    private var hwBlurHolder: Any? = null
    private var kyantDropHolder: Any? = null
    private var blurBmp: Bitmap? = null
    private var blurCanvas: Canvas? = null
    private var lgLensW = -1f
    private var lgLensH = -1f
    private val lgLensSpecPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glassTintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
    }
    private val dropPath = Path()
    private val boundsRect = RectF()
    private val magSrcRect = Rect()
    private val dstRect = RectF()
    private val barLoc = IntArray(2)

    private var isHeld = false
    private var isCapturing = false
    private var lastCaptureMs = 0L
    private var wobblePhase = 0f
    private var dragVelocity = 0f
    private var wobbleScheduled = false
    private var lastWobbleNs = 0L

    private val wobbleRunnable = object : Runnable {
        override fun run() {
            wobbleScheduled = false
            if (!isHeld || !isAttachedToWindow) return
            val now = System.nanoTime()
            if (lastWobbleNs == 0L) lastWobbleNs = now
            val dt = ((now - lastWobbleNs) / 1_000_000_000f).coerceIn(0.01f, 0.05f)
            lastWobbleNs = now
            wobblePhase += dt * 7.2f
            dragVelocity *= 0.84f
            val breathRot = sin((wobblePhase * 0.85f).toDouble()).toFloat() * 1.4f
            rotation = (dragVelocity * 0.42f + breathRot).coerceIn(-5.5f, 5.5f)
            invalidate()
            scheduleWobble()
        }
    }

    init {
        isClickable = false
        isFocusable = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            kyantDropHolder = KyantLensRenderNode(
                name = "kyant_drop_lens",
                blurRadiusPx = 0f,
                refractionHeightPx = (11f * density).coerceIn(14f, 34f),
                refractionAmountPx = (15f * density).coerceIn(18f, 44f),
                depthEffect = false,
                chromaticAberration = true,
                applyBlurAndVibrancy = true
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hwBlurHolder = HardwareBackdropBlurNode(StrVault.m(1431864192, byteArrayOf(-57,-9,87,99,-59,44,-69,125,-103,-93,40,12,94,77,88)), (4.5f * density).coerceIn(6f, 14f))
        }
    }

    fun attachParentBar(bar: FrostedNavBarLayout) {
        parentBarRef = WeakReference(bar)
    }

    fun setHeldState(held: Boolean) {
        if (isHeld == held) return
        isHeld = held
        if (held) {
            lastWobbleNs = System.nanoTime()
            scheduleWobble()
        } else {
            removeCallbacks(wobbleRunnable)
            wobbleScheduled = false
            dragVelocity = 0f
            SpringAnimation(this, DynamicAnimation.ROTATION, 0f).apply {
                spring.stiffness = 280f
                spring.dampingRatio = 0.62f
                start()
            }
            invalidate()
        }
    }

    fun feedDragVelocity(velTabsPerSec: Float) {
        dragVelocity = (dragVelocity * 0.55f + velTabsPerSec.coerceIn(-12f, 12f) * 0.45f)
        if (isHeld) invalidate()
    }

    fun requestLightBlurRefresh() {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS || !isAttachedToWindow) return
        postInvalidateOnAnimation()
    }

    private fun scheduleWobble() {
        if (!isHeld || wobbleScheduled || !isAttachedToWindow) return
        wobbleScheduled = true
        postOnAnimationDelayed(wobbleRunnable, 20L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(wobbleRunnable)
        wobbleScheduled = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (hwBlurHolder as? HardwareBackdropBlurNode)?.discard()
        }
        blurBmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
        blurBmp = null
        blurCanvas = null
        super.onDetachedFromWindow()
    }

    private fun refreshLightSoftwareFallback(w: Int, h: Int) {
        return
        if (isCapturing || w <= 0 || h <= 0) return
        val now = android.os.SystemClock.uptimeMillis()
        val throttle = if (isHeld) 33L else 100L
        if (blurBmp != null && (now - lastCaptureMs) < throttle) return
        val bar = parentBarRef?.get() ?: return
        lastCaptureMs = now

        val scale = 8
        val bw = (w / scale).coerceIn(14, 38)
        val bh = (h / scale).coerceIn(10, 26)
        var bmp = blurBmp
        if (bmp == null || bmp.isRecycled || bmp.width != bw || bmp.height != bh) {
            bmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            blurBmp = bmp
            blurCanvas = Canvas(bmp)
        }
        val bc = blurCanvas ?: return

        isCapturing = true
        try {
            bar?.getLocationInWindow(barLoc)
            val winX = barLoc[0].toFloat() + left.toFloat() + translationX
            val winY = barLoc[1].toFloat() + top.toFloat() + translationY
            bc.save()
            bc.drawColor(theme.bgDeep1)
            bar?.drawLiveBackdropAligned(
                bc, winX, winY,
                bw.toFloat() / w.toFloat(), bh.toFloat() / h.toFloat(),
                fastMode = true
            )
            bc.restore()
            FrostedGlassBlurEngine.fastBoxBlur(bmp, 1)
        } catch (_: Throwable) {
        } finally {
            isCapturing = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val wobbleAmt = if (isHeld) 1f else 0f
        val pulseX = sin(wobblePhase.toDouble()).toFloat() * 1.4f * density * wobbleAmt
        val pulseY = cos((wobblePhase * 1.25f).toDouble()).toFloat() * 1.3f * density * wobbleAmt
        val insetX = (-pulseX).coerceIn(-1.5f * density, 1.5f * density)
        val insetY = (-pulseY).coerceIn(-1.5f * density, 1.5f * density)

        boundsRect.set(
            insetX.coerceAtLeast(0f),
            insetY.coerceAtLeast(0f),
            w - insetX.coerceAtLeast(0f),
            h - insetY.coerceAtLeast(0f)
        )
        val r = min(boundsRect.width(), boundsRect.height()) * 0.5f

        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3) {
            val m3 = M3DesignSystem.schemeFor(theme)
            val pillW = (w * (if (isHeld) 0.90f else 0.82f)).coerceIn(36f * density, 64f * density)
            val pillH = (28f * density).coerceAtMost(h * 0.62f)
            val cx = w * 0.5f
            val topY = (5.5f * density).coerceAtMost((h - pillH) * 0.45f)
            val pillRect = RectF(cx - pillW * 0.5f, topY, cx + pillW * 0.5f, topY + pillH)
            val pillR = pillH * 0.5f
            glassTintPaint.shader = null
            glassTintPaint.color = m3.secondaryContainer
            canvas.drawRoundRect(pillRect, pillR, pillR, glassTintPaint)
            borderPaint.strokeWidth = (0.35f * density).coerceIn(0.65f, 1.0f)
            borderPaint.shader = null
            borderPaint.color = if (isHeld) m3.outline else m3.outlineVariant
            val half = borderPaint.strokeWidth * 0.5f
            canvas.drawRoundRect(
                pillRect.left + half, pillRect.top + half,
                pillRect.right - half, pillRect.bottom - half,
                (pillR - half).coerceAtLeast(0f), (pillR - half).coerceAtLeast(0f),
                borderPaint
            )
            return
        }

        if (lgLensW != w || lgLensH != h) {
            lgLensW = w; lgLensH = h
            val ar = Color.red(theme.accent); val ag = Color.green(theme.accent); val ab = Color.blue(theme.accent)
            glassTintPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.argb(128, 255, 255, 255),
                    Color.argb(56, (205 + ar / 5).coerceAtMost(255), (220 + ag / 5).coerceAtMost(255), (242 + ab / 5).coerceAtMost(255)),
                    Color.argb(96, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.50f, 1f), Shader.TileMode.CLAMP
            )
            lgLensSpecPaint.shader = LinearGradient(
                0f, 0f, 0f, (h * 0.48f).coerceAtLeast(8f),
                intArrayOf(Color.argb(132, 255, 255, 255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            borderPaint.strokeWidth = (1.3f * density).coerceAtLeast(1.1f)
            borderPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(Color.argb(248, 255, 255, 255), Color.argb(74, 255, 255, 255), Color.argb(196, 255, 255, 255)),
                floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
            )
        }
        var drewChromaticLens = false
        val bar = parentBarRef?.get()
        if (bar != null && !isCapturing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
            val dropNode = kyantDropHolder as? KyantLensRenderNode
            if (dropNode != null) {
                isCapturing = true
                LiveCardBackdropBlurEngine.isNavBarCapturing = true
                try {
                    bar.getLocationInWindow(barLoc)
                    val winX = barLoc[0].toFloat() + left.toFloat() + translationX
                    val winY = barLoc[1].toFloat() + top.toFloat() + translationY
                    dropPath.reset()
                    dropPath.addRoundRect(boundsRect, r, r, Path.Direction.CW)
                    canvas.save()
                    canvas.clipPath(dropPath)
                    val intensity = if (isHeld) 1.15f else 0.55f
                    val zoom = if (isHeld) 1.12f else 1.03f
                    drewChromaticLens = dropNode.recordAndDraw(canvas, width, height, r, intensity, theme.bgBase, zoom) { rc ->
                        bar.drawLiveBackdropAligned(rc, winX, winY, 1f, 1f, fastMode = true)
                    }
                    if (drewChromaticLens) {
                        blurPaint.shader = null
                        blurPaint.color = if (isHeld) Color.argb(26, 255, 255, 255) else Color.argb(44, 255, 255, 255)
                        canvas.drawRect(boundsRect, blurPaint)
                    }
                    canvas.restore()
                } catch (_: Throwable) {
                    drewChromaticLens = false
                } finally {
                    LiveCardBackdropBlurEngine.isNavBarCapturing = false
                    isCapturing = false
                }
            }
        }
        if (!drewChromaticLens) {
            canvas.drawRoundRect(boundsRect, r, r, glassTintPaint)
        }
        canvas.drawRoundRect(boundsRect, r, r, lgLensSpecPaint)
        val half = borderPaint.strokeWidth * 0.5f
        canvas.drawRoundRect(
            boundsRect.left + half, boundsRect.top + half,
            boundsRect.right - half, boundsRect.bottom - half,
            (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f),
            borderPaint
        )
    }
}

// =========================================================================
// SANTA HAT OVERLAY VIEW FOR CIRCULAR AVATAR (Exact Match to Reference!)
// =========================================================================
class SantaHatAvatarOverlayView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    init {
        isClickable = false
        isFocusable = false
    }
    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        NewYearSpriteAtlas.ensure(resources.displayMetrics.density)
        val hat = NewYearSpriteAtlas.santaHatBmp ?: return
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(hat, null, dst, p)
    }
}

class LiquidGlassDrawable(
    private val theme: LiquidTheme,
    private val kind: GlassKind,
    private val radiusPx: Float,
    private val strokePx: Float = 2f,
    private val extraTopGreenery: Boolean = false
) : Drawable() {

    private var hostViewRef: WeakReference<View>? = null
    private var surfaceLensHolder: Any? = null
    private val lensOffTmp = FloatArray(2)
    private val blurClipPath = Path()
    private val instanceSnowSeed: Int = nextSnowInstanceSeed()
    private val rect = RectF()
    private val borderRect = RectF()
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradientEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }
    private val decorBmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var decorOverlayBmp: Bitmap? = null
    private var decorOverlayH = 0f

    companion object {
        private val LAUNCH_SNOW_SEED: Int =
            ((System.nanoTime() xor (System.currentTimeMillis() shl 17)) and 0x7FFFFFFF).toInt()
        private val SNOW_INSTANCE_COUNTER = java.util.concurrent.atomic.AtomicInteger(1)

        private fun nextSnowInstanceSeed(): Int {
            val idx = SNOW_INSTANCE_COUNTER.getAndIncrement()
            return LAUNCH_SNOW_SEED xor (idx * 0x9E3779B1.toInt())
        }
    }

    private fun hasGlassSurfaceAncestor(v: View): Boolean {
        var p: android.view.ViewParent? = v.parent
        var hops = 0
        while (p != null && hops < 6) {
            val pv = p as? View ?: break
            val bg = pv.background
            if (bg is LiquidGlassDrawable && (bg.kind == GlassKind.SURFACE || bg.kind == GlassKind.NAV_BAR)) {
                return true
            }
            p = pv.parent
            hops++
        }
        return false
    }

    private fun shouldDrawLiveBackdropBlur(host: View): Boolean {
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.IOS) return false
        if (LiveCardBackdropBlurEngine.isNavBarCapturing || LiveCardBackdropBlurEngine.isRecordingBg) return false
        if (kind != GlassKind.SURFACE) return false
        return !hasGlassSurfaceAncestor(host)
    }

    fun attachHostView(v: View) {
        hostViewRef = WeakReference(v)
        if (kind == GlassKind.SURFACE && LiquidGlassCatalog.uiStyleMode == UiStyleMode.IOS) {
            LiveCardBackdropBlurEngine.registerHost(v)
        }
    }

    override fun getOutline(outline: android.graphics.Outline) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) {
            outline.setEmpty()
            return
        }
        val r = radiusPx.coerceAtMost(minOf(b.width(), b.height()) * 0.5f)
        outline.setRoundRect(b, r)
        outline.alpha = 0f
    }


    fun matches(t: LiquidTheme, k: GlassKind, rPx: Float, sPx: Float, lushTop: Boolean = false): Boolean {
        return theme == t && kind == k && radiusPx == rPx && strokePx == sPx &&
                extraTopGreenery == lushTop &&
                lastWinterEnabled == LiquidGlassCatalog.winterThemeEnabled &&
                lastUiStyle == LiquidGlassCatalog.uiStyleMode
    }

    private var lastW = 0f
    private var lgW = -1f
    private var lgH = -1f
    private var lgAcc = 0
    private var lastH = 0f
    private var lastAccent = 0
    private var lastSec = 0
    private var lastWinterEnabled = LiquidGlassCatalog.winterThemeEnabled
    private var lastUiStyle = LiquidGlassCatalog.uiStyleMode
    private var lgKind: GlassKind? = null
    private var lgBright = 0

    private fun snowHash(seed: Int): Float {
        var x = seed xor 0x27D4EB2D
        x = (x xor (x ushr 15)) * 0x85EBCA6B.toInt()
        x = (x xor (x ushr 13)) * 0xC2B2AE35.toInt()
        x = x xor (x ushr 16)
        return ((x and 0xFFFF) / 65535f)
    }

    private fun buildFestiveDecorBitmap(w: Float, h: Float) {
        val prev = decorOverlayBmp
        decorOverlayBmp = null
        decorOverlayH = 0f
        if (prev != null && !prev.isRecycled) {
            try { prev.recycle() } catch (_: Throwable) {}
        }
        if (!LiquidGlassCatalog.winterThemeEnabled) return

        val snowEligible = kind == GlassKind.SURFACE ||
                kind == GlassKind.CARD ||
                kind == GlassKind.ACTIVE ||
                kind == GlassKind.BTN_DARK ||
                kind == GlassKind.DANGER
        if (!snowEligible) return

        val u = strokePx.coerceIn(1.5f, 3.8f) // ~1dp scale
        if (w < 46f * u || h < 28f * u) return
        val bw = w.toInt().coerceIn(32, 1440)
        val fullH = h.toInt().coerceIn(24, 2400)
        val isSurface = (kind == GlassKind.SURFACE)
        val isTallCard = h >= 58f * u
        // Only bake the top festive strip (saves RAM & renders in 1 single GPU blit!)
        val stripH = (when {
            extraTopGreenery -> (74f * u).toInt()
            isSurface -> (52f * u).toInt()
            else -> (24f * u).toInt()
        }).coerceAtMost(fullH).coerceAtLeast(16)

        try {
            val bmp = Bitmap.createBitmap(bw, stripH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = radiusPx.coerceAtMost(min(w, h) * 0.5f)
            val clip = Path().apply {
                addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
            }
            c.clipPath(clip)

            val s = instanceSnowSeed xor (kind.ordinal * 0x45D9F3B)
            val maxCapY = (h * 0.18f).coerceAtMost(if (isTallCard) 7.4f * u else 5.0f * u).coerceAtLeast(4.0f * u)
            val baseThick = (if (isTallCard) 2.1f * u else 1.5f * u).coerceAtMost(maxCapY * 0.44f)
            val driftAmp = (maxCapY - baseThick).coerceAtLeast(1.2f * u)

            val c1 = 0.14f + snowHash(s + 11) * 0.24f
            val w1 = 0.13f + snowHash(s + 17) * 0.14f
            val a1 = 0.45f + snowHash(s + 23) * 0.55f
            val c2 = 0.44f + snowHash(s + 31) * 0.22f
            val w2 = 0.12f + snowHash(s + 37) * 0.15f
            val a2 = 0.35f + snowHash(s + 41) * 0.65f
            val c3 = 0.72f + snowHash(s + 47) * 0.18f
            val w3 = 0.11f + snowHash(s + 53) * 0.14f
            val a3 = 0.30f + snowHash(s + 59) * 0.65f
            val gapC = 0.22f + snowHash(s + 67) * 0.56f
            val gapW = 0.08f + snowHash(s + 71) * 0.09f
            val gapDepth = 0.35f + snowHash(s + 79) * 0.45f
            val phaseA = snowHash(s + 83) * 6.283f
            val freqA = 3.2f + snowHash(s + 89) * 3.4f
            val phaseB = snowHash(s + 97) * 6.283f
            val freqB = 7.5f + snowHash(s + 101) * 6.0f

            fun sampleDepth(t: Float, idxSeed: Int): Float {
                val d1 = (t - c1) / w1
                val d2 = (t - c2) / w2
                val d3 = (t - c3) / w3
                val dg = (t - gapC) / gapW
                val g1 = a1 * kotlin.math.exp((-0.5f * d1 * d1).toDouble()).toFloat()
                val g2 = a2 * kotlin.math.exp((-0.5f * d2 * d2).toDouble()).toFloat()
                val g3 = a3 * kotlin.math.exp((-0.5f * d3 * d3).toDouble()).toFloat()
                val gap = gapDepth * kotlin.math.exp((-0.5f * dg * dg).toDouble()).toFloat()
                val wave = 0.5f + 0.5f * sin((t * freqA * Math.PI + phaseA)).toFloat()
                val micro = (sin((t * freqB * Math.PI + phaseB)).toFloat() * 0.5f + (snowHash(s + idxSeed * 19) - 0.5f)) * 0.14f
                val env = ((g1 + g2 + g3) * 0.72f + wave * 0.22f - gap * 0.55f + micro).coerceIn(0.05f, 1.0f)
                val edgeDist = min(t, 1f - t)
                val edgeTaper = (edgeDist / 0.12f).coerceIn(0.38f, 1f)
                return (baseThick * (0.45f + 0.55f * edgeTaper) + driftAmp * env * edgeTaper).coerceIn(1.0f * u, maxCapY)
            }

            val steps = (w / (7.5f * u)).toInt().coerceIn(14, 48)
            val dx = w / steps.toFloat()
            val ys = FloatArray(steps + 1)
            var maxSnowY = baseThick
            for (i in 0..steps) {
                val yv = sampleDepth(i.toFloat() / steps.toFloat(), i)
                ys[i] = yv
                if (yv > maxSnowY) maxSnowY = yv
            }

            // 1. Clustered glassy crystalline icicles (сосульки) with inner specular gleam (exact 1000129593.jpg!)
            val clusterCount = if (isSurface) 3 else if (w > 125f * u) 2 else 1
            val iciclePaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val icicleEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.70f * u
                color = Color.argb(160, 232, 246, 255)
            }
            val icicleGlint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 0.65f * u
                color = Color.argb(215, 255, 255, 255)
            }
            val icPath = Path()
            for (cl in 0 until clusterCount) {
                val baseSlot = if (clusterCount == 2) (if (cl == 0) 0.14f else 0.84f) else ((cl + 0.5f) / clusterCount.toFloat())
                val tCenter = (baseSlot + (snowHash(s + cl * 41 + 199) - 0.5f) * 0.12f).coerceIn(0.10f, 0.90f)
                val spikesInCluster = if (isSurface || w > 180f * u) 3 else 2
                for (sp in 0 until spikesInCluster) {
                    val offPx = (sp - (spikesInCluster - 1) * 0.5f) * (3.6f * u)
                    val ix = (tCenter * w + offPx).coerceIn(8f * u, w - 8f * u)
                    val fPos = ((ix / w) * steps).coerceIn(0f, steps.toFloat() - 0.001f)
                    val i0 = fPos.toInt()
                    val topY = (ys[i0] * 0.72f).coerceAtLeast(1.2f * u)
                    val isCenterSpike = (sp == spikesInCluster / 2)
                    val baseLen = if (isCenterSpike) {
                        if (isSurface) 11.5f + snowHash(s + cl * 53 + sp * 17) * 6.5f else 8.0f + snowHash(s + cl * 53 + sp * 17) * 5.2f
                    } else {
                        if (isSurface) 6.0f + snowHash(s + cl * 67 + sp * 23) * 4.5f else 4.5f + snowHash(s + cl * 67 + sp * 23) * 3.5f
                    }
                    val clampedLen = (baseLen * u).coerceAtMost(stripH - topY - 1.5f * u).coerceAtLeast(2.2f * u)
                    val halfW = ((if (isCenterSpike) 2.1f else 1.35f) + snowHash(s + cl * 61 + sp * 29) * 0.75f) * u

                    icPath.reset()
                    icPath.moveTo(ix - halfW, topY)
                    icPath.quadTo(ix - halfW * 0.34f, topY + clampedLen * 0.55f, ix, topY + clampedLen)
                    icPath.quadTo(ix + halfW * 0.34f, topY + clampedLen * 0.55f, ix + halfW, topY)
                    icPath.close()

                    iciclePaint.shader = LinearGradient(
                        ix, topY, ix, topY + clampedLen,
                        intArrayOf(Color.argb(232, 236, 247, 255), Color.argb(165, 184, 218, 248), Color.argb(215, 245, 252, 255)),
                        floatArrayOf(0f, 0.56f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    c.drawPath(icPath, iciclePaint)
                    c.drawPath(icPath, icicleEdge)
                    // Inner crystalline highlight streak
                    c.drawLine(ix - halfW * 0.25f, topY + 1.2f * u, ix - halfW * 0.08f, topY + clampedLen * 0.65f, icicleGlint)
                }
            }

            // 2. Matte powdery snow cap (unique random shape per card & per launch!)
            val snowPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, ys[steps])
                for (i in steps downTo 1) {
                    val x1 = i * dx; val y1 = ys[i]
                    val x0 = (i - 1) * dx; val y0 = ys[i - 1]
                    quadTo(x1, y1, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f)
                }
                lineTo(0f, ys[0])
                close()
            }
            val snowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, maxSnowY.coerceAtLeast(4f),
                    intArrayOf(Color.argb(242, 246, 249, 253), Color.argb(235, 228, 235, 244), Color.argb(226, 206, 217, 230)),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val snowRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (0.85f * u).coerceAtLeast(1.1f)
                color = Color.argb(85, 138, 152, 172)
            }
            c.drawPath(snowPath, snowFill)
            c.drawPath(snowPath, snowRim)

            // 3. Micro grey grain dots baked directly inside snow blanket (ZERO per-frame drawCircle cost!)
            val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val greyPalette = intArrayOf(
                Color.rgb(140, 152, 168), Color.rgb(162, 173, 188),
                Color.rgb(120, 132, 148), Color.rgb(184, 194, 206), Color.rgb(255, 255, 255)
            )
            val targetGrains = ((w / (4.8f * u)).toInt() * (if (isTallCard) 2 else 1)).coerceIn(28, 115)
            for (k in 0 until targetGrains) {
                val rx = snowHash(s + k * 29 + 301)
                val ry = snowHash(s + k * 43 + 509)
                val rr = snowHash(s + k * 59 + 719)
                val rc = snowHash(s + k * 71 + 911)
                val px = rx * w
                val fPos = (rx * steps).coerceIn(0f, steps.toFloat() - 0.001f)
                val i0 = fPos.toInt()
                val frac = fPos - i0
                val localD = ys[i0] * (1f - frac) + ys[i0 + 1] * frac
                val isDust = (k % 9 == 0)
                val py = if (isDust) {
                    (localD + (0.6f + ry * 2.0f) * u).coerceAtMost(stripH - 1f)
                } else {
                    val bY = 0.18f + (ry * ry * 0.35f + ry * 0.47f)
                    (localD * bY).coerceIn(0.6f * u, (localD - 0.45f * u).coerceAtLeast(0.7f * u))
                }
                val dotR = (if (isDust) (0.42f + rr * 0.38f) else (0.48f + rr * 0.65f)) * u
                val colBase = if (isDust) Color.rgb(225, 233, 244) else greyPalette[(rc * greyPalette.size).toInt().coerceIn(0, greyPalette.lastIndex)]
                val alpha = if (isDust) (95 + (rr * 90f).toInt()) else if (colBase == Color.rgb(255, 255, 255)) (145 + (rr * 80f).toInt()) else (76 + (rr * 100f).toInt())
                grainPaint.color = Color.argb(alpha.coerceIn(65, 235), Color.red(colBase), Color.green(colBase), Color.blue(colBase))
                c.drawCircle(px, py, dotR, grainPaint)
            }

            // 4. On main SURFACE cards: 100% PROCEDURAL random evergreen pine greenery (zero garland, unique per card & per launch!)
            if (isSurface && w >= 180f * u && h >= 80f * u) {
                val nDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 2.7f * u
                    color = Color.argb(240, 15, 62, 34)
                }
                val nMid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 2.0f * u
                    color = Color.argb(238, 34, 114, 58)
                }
                val nBright = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 1.35f * u
                    color = Color.argb(220, 72, 162, 92)
                }
                val nFrost = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 1.05f * u
                    color = Color.argb(182, 224, 246, 238)
                }
                val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 1.8f * u
                    color = Color.argb(215, 76, 48, 28)
                }
                val berryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 36, 46) }
                val berryHi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 255, 228, 228) }
                val coneFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(112, 66, 34) }
                val coneScale = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(168, 114, 68)
                    style = Paint.Style.STROKE
                    strokeWidth = 1.0f * u
                }
                val coneSnow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(185, 240, 248, 255) }

                fun drawProceduralPineCorner(isRight: Boolean, cornerSeed: Int, scaleMult: Float) {
                    val dirX = if (isRight) -1f else 1f
                    val ox = if (isRight) (w - 2f * u) else (2f * u)
                    val oy = 2f * u

                    // 3 unique randomly-angled boughs fanning organically from the corner
                    val boughCount = if (extraTopGreenery) 3 else (2 + if (snowHash(cornerSeed + 3) > 0.35f) 1 else 0)
                    val maxReach = (if (extraTopGreenery) 92f else 66f) * u * scaleMult

                    for (bi in 0 until boughCount) {
                        val baseDeg = when (bi) {
                            0 -> 6f + snowHash(cornerSeed + bi * 19 + 11) * 14f   // sweeping along top edge
                            1 -> 26f + snowHash(cornerSeed + bi * 19 + 17) * 18f  // mid diagonal bough
                            else -> 50f + snowHash(cornerSeed + bi * 19 + 23) * 20f // steeper corner frond
                        }
                        val rad = Math.toRadians(baseDeg.toDouble())
                        val reach = maxReach * (when (bi) {
                            0 -> 0.85f + snowHash(cornerSeed + bi * 31 + 29) * 0.25f
                            1 -> 0.62f + snowHash(cornerSeed + bi * 31 + 37) * 0.24f
                            else -> 0.44f + snowHash(cornerSeed + bi * 31 + 41) * 0.18f
                        })
                        val ex = (ox + dirX * cos(rad).toFloat() * reach).coerceIn(4f * u, w - 4f * u)
                        val ey = (oy + sin(rad).toFloat() * reach).coerceAtMost(stripH - 6f * u)

                        // Subtle woody stem
                        c.drawLine(ox, oy, ex, ey, stemPaint)

                        // Procedural pine needle pairs along the bough
                        val bDx = ex - ox
                        val bDy = ey - oy
                        val bLen = kotlin.math.hypot(bDx.toDouble(), bDy.toDouble()).toFloat().coerceAtLeast(1f)
                        val ux = bDx / bLen
                        val uy = bDy / bLen
                        val pxN = -uy * dirX
                        val pyN = ux * dirX
                        val tufts = (bLen / (4.4f * u)).toInt().coerceIn(7, 22)

                        for (ti in 0..tufts) {
                            val t = ti.toFloat() / tufts.toFloat()
                            val bx = ox + bDx * t
                            val by = oy + bDy * t
                            val taper = (1.15f - t * 0.58f).coerceIn(0.45f, 1.15f)
                            val nLen = (7.0f + snowHash(cornerSeed + bi * 97 + ti * 13 + 53) * 5.5f) * u * taper * scaleMult
                            val spreadA = 0.55f + snowHash(cornerSeed + bi * 89 + ti * 17 + 61) * 0.35f
                            val spreadB = 0.50f + snowHash(cornerSeed + bi * 83 + ti * 23 + 67) * 0.35f

                            val tip1x = bx + (ux * 0.52f + pxN * spreadA) * nLen
                            val tip1y = (by + (uy * 0.52f + pyN * spreadA) * nLen).coerceIn(0f, stripH - 1.5f * u)
                            val tip2x = bx + (ux * 0.52f - pxN * spreadB) * nLen
                            val tip2y = (by + (uy * 0.52f - pyN * spreadB) * nLen).coerceIn(0f, stripH - 1.5f * u)

                            c.drawLine(bx, by, tip1x, tip1y, nDark)
                            c.drawLine(bx, by, tip2x, tip2y, nMid)
                            if (((ti + bi) and 1) == 0) {
                                c.drawLine(bx, by, bx + (tip1x - bx) * 0.82f, by + (tip1y - by) * 0.82f, nBright)
                            }
                            if ((ti + bi * 2) % 3 == 0) {
                                c.drawLine(
                                    bx + (tip1x - bx) * 0.45f, by + (tip1y - by) * 0.45f,
                                    tip1x, tip1y, nFrost
                                )
                            }
                        }
                    }

                    // Random sculpted pinecone (angle, position & size randomized per launch & corner!)
                    if (snowHash(cornerSeed + 211) > 0.22f) {
                        val pcDistX = (18f + snowHash(cornerSeed + 223) * 16f) * u * scaleMult
                        val pcDistY = (9f + snowHash(cornerSeed + 227) * 9f) * u * scaleMult
                        val pcx = (ox + dirX * pcDistX).coerceIn(10f * u, w - 10f * u)
                        val pcy = (oy + pcDistY).coerceAtMost(stripH - 10f * u)
                        val pcRx = (5.2f + snowHash(cornerSeed + 229) * 2.0f) * u
                        val pcRy = (3.8f + snowHash(cornerSeed + 233) * 1.4f) * u
                        val pcAng = dirX * (16f + snowHash(cornerSeed + 239) * 28f)
                        c.save()
                        c.rotate(pcAng, pcx, pcy)
                        c.drawOval(RectF(pcx - pcRx, pcy - pcRy, pcx + pcRx, pcy + pcRy), coneFill)
                        c.drawLine(pcx - pcRx * 0.7f, pcy - pcRy * 0.25f, pcx + pcRx * 0.7f, pcy - pcRy * 0.25f, coneScale)
                        c.drawLine(pcx - pcRx * 0.8f, pcy + pcRy * 0.25f, pcx + pcRx * 0.8f, pcy + pcRy * 0.25f, coneScale)
                        c.drawCircle(pcx - pcRx * 0.25f, pcy - pcRy * 0.35f, 1.1f * u, coneSnow)
                        c.restore()
                    }

                    // Random glossy Christmas ornament bauble (red or gold, varied position!)
                    if (extraTopGreenery || snowHash(cornerSeed + 307) > 0.38f) {
                        val bDistX = (10f + snowHash(cornerSeed + 311) * 14f) * u * scaleMult
                        val bDistY = (18f + snowHash(cornerSeed + 313) * 11f) * u * scaleMult
                        val bcx = (ox + dirX * bDistX).coerceIn(8f * u, w - 8f * u)
                        val bcy = (oy + bDistY).coerceAtMost(stripH - 9f * u)
                        val bR = (4.4f + snowHash(cornerSeed + 317) * 1.8f) * u
                        val isGold = snowHash(cornerSeed + 331) > 0.55f
                        val baubleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = RadialGradient(
                                bcx - bR * 0.32f, bcy - bR * 0.34f, bR * 1.35f,
                                if (isGold) intArrayOf(Color.rgb(255, 248, 200), Color.rgb(245, 184, 52), Color.rgb(156, 98, 18))
                                else intArrayOf(Color.rgb(255, 224, 145), Color.rgb(228, 48, 52), Color.rgb(138, 16, 22)),
                                floatArrayOf(0f, 0.46f, 1f),
                                Shader.TileMode.CLAMP
                            )
                        }
                        c.drawCircle(bcx, bcy, bR, baubleP)
                        c.drawCircle(bcx - bR * 0.32f, bcy - bR * 0.32f, bR * 0.26f, berryHi)
                    }

                    // Random glossy red holly berry clusters
                    val clusterCnt = if (extraTopGreenery) 3 else 2
                    for (ci in 0 until clusterCnt) {
                        val cxB = (ox + dirX * ((9f + ci * 18f + snowHash(cornerSeed + ci * 41 + 401) * 10f) * u * scaleMult))
                            .coerceIn(7f * u, w - 7f * u)
                        val cyB = (oy + ((7f + snowHash(cornerSeed + ci * 43 + 409) * 10f) * u * scaleMult))
                            .coerceAtMost(stripH - 7f * u)
                        val bCount = 2 + if (snowHash(cornerSeed + ci * 47 + 419) > 0.45f) 1 else 0
                        for (k in 0 until bCount) {
                            val bOffX = (snowHash(cornerSeed + ci * 59 + k * 17 + 431) - 0.5f) * 5.2f * u
                            val bOffY = (snowHash(cornerSeed + ci * 61 + k * 19 + 439) - 0.5f) * 4.5f * u
                            val br = (2.1f + snowHash(cornerSeed + ci * 67 + k * 23 + 443) * 0.9f) * u
                            c.drawCircle(cxB + bOffX, cyB + bOffY, br, berryPaint)
                            c.drawCircle(cxB + bOffX - br * 0.3f, cyB + bOffY - br * 0.3f, br * 0.32f, berryHi)
                        }
                    }
                }

                // Procedurally generated top evergreen fringe on the main top header card (unique every launch!)
                if (extraTopGreenery) {
                    val fSteps = (w / (5.6f * u)).toInt().coerceIn(28, 72)
                    val wavePhase = snowHash(s + 691) * 6.283f
                    val waveFreq = 1.6f + snowHash(s + 697) * 2.2f
                    for (ni in 0..fSteps) {
                        val t = ni.toFloat() / fSteps.toFloat()
                        val nx = t * w
                        val edgeBoost = 1f + 0.55f * (1f - (min(t, 1f - t) / 0.25f).coerceIn(0f, 1f))
                        val clump = 0.65f + 0.45f * (0.5f + 0.5f * sin((t * waveFreq * Math.PI + wavePhase)).toFloat())
                        val baseY = (1.6f + snowHash(s + ni * 13 + 701) * 2.2f) * u
                        val len = (5.8f + snowHash(s + ni * 17 + 709) * 5.4f) * u * edgeBoost * clump
                        val lean = ((snowHash(s + ni * 23 + 719) - 0.5f) * 7.2f) * u
                        c.drawLine(nx, baseY, nx + lean + 2.2f * u, (baseY + len).coerceAtMost(stripH - 4f * u), nDark)
                        c.drawLine(nx, baseY, nx - lean - 1.8f * u, (baseY + len * 0.88f).coerceAtMost(stripH - 4f * u), nMid)
                        if (snowHash(s + ni * 29 + 727) > 0.42f) {
                            c.drawLine(nx, baseY + 0.8f * u, nx + lean * 0.7f, (baseY + len * 0.76f).coerceAtMost(stripH - 4f * u), nBright)
                        }
                        if (snowHash(s + ni * 31 + 733) > 0.72f) {
                            c.drawLine(nx + lean * 0.4f, baseY + len * 0.45f, nx + lean + 1.6f * u, (baseY + len * 0.94f).coerceAtMost(stripH - 4f * u), nFrost)
                        }
                    }
                    // Random red holly berries tucked into the generated top fringe
                    val midBerries = 4 + (snowHash(s + 743) * 3f).toInt()
                    for (bi in 0 until midBerries) {
                        val bt = 0.20f + ((bi + 0.5f) / midBerries.toFloat()) * 0.60f + (snowHash(s + bi * 37 + 751) - 0.5f) * 0.06f
                        val bx = bt.coerceIn(0.18f, 0.82f) * w
                        val by = (5.0f + snowHash(s + bi * 41 + 757) * 5.5f) * u
                        val br = (2.0f + snowHash(s + bi * 43 + 761) * 0.8f) * u
                        c.drawCircle(bx, by, br, berryPaint)
                        c.drawCircle(bx - br * 0.3f, by - br * 0.3f, br * 0.32f, berryHi)
                        if (snowHash(s + bi * 47 + 769) > 0.35f) {
                            c.drawCircle(bx + 2.7f * u, by + 1.3f * u, br * 0.88f, berryPaint)
                        }
                    }
                }

                // Generate INDEPENDENT unique pine corners on left & right (never mirrored clones!)
                val cornerScale = if (extraTopGreenery) 1.12f else 0.90f
                drawProceduralPineCorner(isRight = false, cornerSeed = s xor 0x13579BDF, scaleMult = cornerScale)
                drawProceduralPineCorner(isRight = true, cornerSeed = s xor 0x2468ACE0, scaleMult = cornerScale)

                // Delicate warm 4-point winter sparkles tucked inside top card area
                val spP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 0.85f * u
                    color = Color.argb(185, 255, 240, 190)
                }
                for (si in 0 until 4) {
                    val sx = w * (0.20f + si * 0.20f + (snowHash(s + si * 37 + 801) - 0.5f) * 0.08f)
                    val sy = (14f + snowHash(s + si * 43 + 811) * 18f) * u
                    if (sy < stripH - 4f * u) {
                        val sr = (2.4f + snowHash(s + si * 59 + 823) * 1.8f) * u
                        c.drawLine(sx - sr, sy, sx + sr, sy, spP)
                        c.drawLine(sx, sy - sr, sx, sy + sr, spP)
                    }
                }
            } else if (isTallCard && w >= 120f * u) {
                // Subtle delicate snowflake motif in top-right corner of config cards
                NewYearSpriteAtlas.ensure(u)
                val fl = NewYearSpriteAtlas.flakeDetailed
                if (fl != null && !fl.isRecycled) {
                    val fs = (13f * u).coerceAtMost(stripH - 4f * u)
                    val sp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 88 }
                    c.drawBitmap(fl, null, RectF(w - fs - 8f * u, 6f * u, w - 8f * u, 6f * u + fs), sp)
                }
            }

            decorOverlayBmp = bmp
            decorOverlayH = stripH.toFloat()
        } catch (_: Throwable) {}
    }

    private fun rebuildShaders(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        val curWinter = LiquidGlassCatalog.winterThemeEnabled
        val curStyle = LiquidGlassCatalog.uiStyleMode
        if (w == lastW && h == lastH && theme.accent == lastAccent && theme.sec == lastSec && curWinter == lastWinterEnabled && curStyle == lastUiStyle) return
        lastW = w
        lastH = h
        lastAccent = theme.accent
        lastSec = theme.sec
        lastWinterEnabled = curWinter
        lastUiStyle = curStyle

        val accent = theme.accent
        val sec = theme.sec
        basePaint.shader = null
        tintPaint.shader = null
        sheenPaint.shader = null
        basePaint.color = Color.TRANSPARENT

        buildFestiveDecorBitmap(w, h)

        val accentBright = theme.accentBright
        if (curStyle == UiStyleMode.MATERIAL3) {
            // v285: 100% OPAQUE Material 3 tonal surfaces with mini-tint of chosen color + ultra-thin neutral hairline!
            val m3 = M3DesignSystem.schemeFor(theme)
            sheenPaint.shader = null
            tintPaint.shader = null
            borderPaint.shader = null
            when (kind) {
                GlassKind.SURFACE -> {
                    basePaint.color = m3.surfaceContainerLow
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.CARD -> {
                    basePaint.color = m3.surfaceContainer
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.ACTIVE -> {
                    basePaint.color = m3.primaryContainer
                    borderPaint.color = m3.outline
                }
                GlassKind.BTN_DARK -> {
                    basePaint.color = m3.surfaceContainerHigh
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.DANGER -> {
                    basePaint.color = m3.errorContainer
                    borderPaint.color = Color.argb(72, 242, 184, 181)
                }
                GlassKind.SPHERE -> {
                    basePaint.color = m3.secondaryContainer
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.NAV_BAR -> {
                    basePaint.color = m3.surfaceContainer
                    borderPaint.color = m3.outline
                }
                GlassKind.NAV_LENS -> {
                    basePaint.color = m3.secondaryContainer
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.CHIP, GlassKind.M3_CHIP -> {
                    basePaint.color = m3.surfaceContainerHigh
                    borderPaint.color = m3.outlineVariant
                }
                GlassKind.PREVIEW_BOX -> {
                    basePaint.color = m3.surfaceContainerLowest
                    borderPaint.color = m3.outlineVariant
                }
            }
            return
        }

        when (kind) {
            GlassKind.SURFACE -> {
                // v309 Cyber HUD panel: deep navy translucent glass + neon cyan hairline.
                basePaint.color = Color.argb(196, 5, 16, 33)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accent, 0.13f),
                        LiquidGlassCatalog.withAlpha(accent, 0.06f),
                        LiquidGlassCatalog.withAlpha(sec, 0.11f)
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.24f,
                    intArrayOf(
                        Color.argb(22, 103, 232, 249),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(160, 34, 211, 238),
                        Color.argb(86, 56, 189, 248),
                        Color.argb(54, 59, 130, 246)
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.CARD -> {
                // v309 Nested cyber card: slightly lighter navy + cyan-blue outline.
                basePaint.color = Color.argb(176, 7, 21, 41)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accent, 0.10f),
                        LiquidGlassCatalog.withAlpha(accent, 0.045f),
                        LiquidGlassCatalog.withAlpha(sec, 0.09f)
                    ),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.22f,
                    intArrayOf(Color.argb(14, 103, 232, 249), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(126, 34, 211, 238),
                        Color.argb(62, 56, 189, 248),
                        Color.argb(40, 59, 130, 246)
                    ),
                    floatArrayOf(0f, 0.40f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.ACTIVE -> {
                // v309 Active cyan-blue cyber glass (selected tabs, primary actions).
                basePaint.color = Color.argb(196, 8, 34, 58)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accentBright, 0.40f),
                        LiquidGlassCatalog.withAlpha(accent, 0.34f),
                        LiquidGlassCatalog.withAlpha(sec, 0.46f)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.38f,
                    intArrayOf(Color.argb(36, 230, 250, 255), Color.argb(8, 230, 250, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(224, 34, 211, 238),
                        LiquidGlassCatalog.withAlpha(accentBright, 0.82f),
                        Color.argb(118, 59, 130, 246)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.BTN_DARK -> {
                // v309 Dark cyber pill with blue rim.
                basePaint.color = Color.argb(196, 5, 17, 34)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accent, 0.10f),
                        LiquidGlassCatalog.withAlpha(accent, 0.06f),
                        LiquidGlassCatalog.withAlpha(sec, 0.13f)
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.30f,
                    intArrayOf(Color.argb(18, 103, 232, 249), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(140, 34, 211, 238), Color.argb(66, 59, 130, 246)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.DANGER -> {
                // v275 Balanced Crimson Glass Button (eliminates left-edge pinkish-white glare!)
                basePaint.color = Color.argb(126, 86, 16, 26)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(148, 255, 86, 78),
                        Color.argb(156, 228, 44, 58),
                        Color.argb(166, 174, 18, 48)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, h * 0.34f,
                    intArrayOf(Color.argb(34, 255, 255, 255), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(200, 255, 148, 140), Color.argb(136, 255, 72, 66)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.SPHERE -> {
                basePaint.color = Color.argb(88, 18, 22, 38)
                tintPaint.shader = RadialGradient(
                    w * 0.50f, h * 0.22f, (w.coerceAtLeast(h) * 0.92f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(56, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.40f),
                        LiquidGlassCatalog.withAlpha(sec, 0.34f)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(168, 255, 255, 255), LiquidGlassCatalog.withAlpha(accent, 0.46f)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.NAV_BAR -> {
                basePaint.color = Color.argb(168, 16, 20, 32)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(36, 255, 255, 255),
                        Color.argb(46, 18, 24, 40),
                        LiquidGlassCatalog.withAlpha(sec, 0.16f)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(132, 255, 255, 255), Color.argb(44, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.NAV_LENS -> {
                basePaint.color = Color.argb(44, 255, 255, 255)
                tintPaint.shader = RadialGradient(
                    w * 0.50f, h * 0.16f, (w.coerceAtLeast(h) * 1.15f).coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(66, 255, 255, 255),
                        LiquidGlassCatalog.withAlpha(accent, 0.28f),
                        LiquidGlassCatalog.withAlpha(sec, 0.20f)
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
                basePaint.color = Color.argb(88, 20, 24, 40)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accentBright, 0.28f),
                        LiquidGlassCatalog.withAlpha(accent, 0.22f)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(128, 255, 255, 255), Color.argb(82, 255, 255, 255)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.M3_CHIP -> {
                basePaint.color = Color.argb(72, 20, 24, 40)
                tintPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        LiquidGlassCatalog.withAlpha(accent, 0.20f),
                        LiquidGlassCatalog.withAlpha(sec, 0.16f)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(LiquidGlassCatalog.withAlpha(accent, 0.48f), LiquidGlassCatalog.withAlpha(accent, 0.30f)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            GlassKind.PREVIEW_BOX -> {
                basePaint.color = Color.argb(150, 10, 14, 26)
                borderPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(Color.argb(82, 255, 255, 255), Color.argb(56, 255, 255, 255)),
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

        // 1. Kyant Liquid Glass 2.0.2: Live GPU Vibrancy + Blur + AGSL SDF Edge Refraction!
        val host = hostViewRef?.get()
        var drewLiveGlass = false
        if (host != null && shouldDrawLiveBackdropBlur(host)) {
            canvas.save()
            blurClipPath.reset()
            blurClipPath.addRoundRect(rect, r, r, Path.Direction.CW)
            canvas.clipPath(blurClipPath)
            val wi = b.width()
            val hi = b.height()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated && wi in 40..2048 && hi in 40..2200) {
                val bgNode = LiveCardBackdropBlurEngine.obtainGpuBackdropForLens(host, lensOffTmp)
                if (bgNode != null) {
                    val density = host.resources.displayMetrics.density.coerceAtLeast(1f)
                    var lensNode = surfaceLensHolder as? KyantLensRenderNode
                    if (lensNode == null) {
                        lensNode = KyantLensRenderNode(
                            name = "kyant_card_lens",
                            blurRadiusPx = 0f,
                            refractionHeightPx = (16f * density).coerceIn(22f, 48f),
                            refractionAmountPx = (18f * density).coerceIn(24f, 52f),
                            depthEffect = true,
                            chromaticAberration = false,
                            applyBlurAndVibrancy = false
                        )
                        surfaceLensHolder = lensNode
                    }
                    val dx = lensOffTmp[0]
                    val dy = lensOffTmp[1]
                    drewLiveGlass = lensNode.recordAndDraw(canvas, wi, hi, r, 1f, Color.TRANSPARENT, 1f) { rc ->
                        rc.translate(dx, dy)
                        rc.drawRenderNode(bgNode)
                    }
                }
            }
            if (!drewLiveGlass) {
                drewLiveGlass = LiveCardBackdropBlurEngine.drawAlignedBackdrop(canvas, host)
            }
            canvas.restore()
        }

        // 2. iOS 26 Liquid Glass: smoke material, specular top rim, vivid tinted controls.
        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.IOS) {
            if (lgW != w || lgH != h || lgAcc != theme.accent || lgKind != kind || lgBright != theme.accentBright) {
                lgW = w; lgH = h; lgAcc = theme.accent; lgKind = kind; lgBright = theme.accentBright
                val ar = Color.red(theme.accent); val ag = Color.green(theme.accent); val ab = Color.blue(theme.accent)
                val br = Color.red(theme.accentBright); val bg = Color.green(theme.accentBright); val bb = Color.blue(theme.accentBright)
                val sr = Color.red(theme.sec); val sg = Color.green(theme.sec); val sb = Color.blue(theme.sec)
                fun rgba(a: Int, r0: Int, g0: Int, b0: Int) = Color.argb(a.coerceIn(0, 255), r0.coerceIn(0, 255), g0.coerceIn(0, 255), b0.coerceIn(0, 255))

                basePaint.shader = when (kind) {
                    GlassKind.SURFACE -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(56, 255, 255, 255), Color.argb(82, 14, 18, 28), Color.argb(68, 10, 14, 24)),
                        floatArrayOf(0f, 0.36f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.CARD -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(42, 255, 255, 255), Color.argb(66, 16, 20, 32), Color.argb(54, 12, 16, 26)),
                        floatArrayOf(0f, 0.38f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.ACTIVE -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(rgba(240, (ar * 3 + br) / 4, (ag * 3 + bg) / 4, (ab * 3 + bb) / 4), rgba(240, ar, ag, ab), rgba(236, sr, sg, sb)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.DANGER -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(242, 255, 108, 100), Color.argb(238, 255, 69, 58), Color.argb(232, 202, 38, 58)),
                        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.BTN_DARK -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(94, 255, 255, 255), Color.argb(94, 14, 24, 44), Color.argb(80, 10, 18, 36)),
                        floatArrayOf(0f, 0.40f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.SPHERE -> RadialGradient(w * 0.5f, h * 0.20f, (w.coerceAtLeast(h) * 0.95f).coerceAtLeast(1f),
                        intArrayOf(Color.argb(132, 255, 255, 255), rgba(124, ar, ag, ab), Color.argb(58, 12, 20, 38)),
                        floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.NAV_BAR -> LinearGradient(0f, 0f, 0f, h,
                        intArrayOf(Color.argb(146, 58, 86, 132), Color.argb(112, 8, 14, 28), Color.argb(132, 22, 36, 64)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.NAV_LENS -> LinearGradient(0f, 0f, 0f, h,
                        intArrayOf(Color.argb(142, 255, 255, 255), Color.argb(64, 232, 244, 255), Color.argb(100, 255, 255, 255)),
                        floatArrayOf(0f, 0.50f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.CHIP, GlassKind.M3_CHIP -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(76, 255, 255, 255), Color.argb(88, 12, 22, 44), Color.argb(52, 255, 255, 255)),
                        floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.PREVIEW_BOX -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(112, 10, 18, 36), Color.argb(134, 5, 9, 20)),
                        null, Shader.TileMode.CLAMP)
                    else -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(88, 255, 255, 255), Color.argb(88, 16, 26, 48)),
                        null, Shader.TileMode.CLAMP)
                }
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, (h * 0.46f).coerceAtLeast(16f),
                    intArrayOf(Color.argb(when (kind) {
                        GlassKind.ACTIVE, GlassKind.NAV_LENS -> 132
                        GlassKind.DANGER -> 112
                        GlassKind.SURFACE -> 96
                        GlassKind.BTN_DARK -> 84
                        GlassKind.CARD, GlassKind.SPHERE -> 68
                        GlassKind.CHIP, GlassKind.M3_CHIP -> 58
                        else -> 40
                    }, 255, 255, 255), Color.argb(16, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
                )
                glossPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(Color.TRANSPARENT, Color.argb(when (kind) {
                        GlassKind.ACTIVE, GlassKind.NAV_LENS, GlassKind.DANGER -> 68
                        GlassKind.SURFACE, GlassKind.BTN_DARK -> 46
                        GlassKind.CARD, GlassKind.CHIP, GlassKind.M3_CHIP, GlassKind.SPHERE -> 34
                        else -> 22
                    }, 255, 255, 255), Color.argb(when (kind) {
                        GlassKind.ACTIVE, GlassKind.NAV_LENS, GlassKind.DANGER -> 20
                        else -> 12
                    }, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.22f, 0.42f, 0.86f), Shader.TileMode.CLAMP
                )
                causticPaint.shader = LinearGradient(0f, h * 0.68f, 0f, h,
                    intArrayOf(Color.TRANSPARENT, rgba(when (kind) {
                        GlassKind.ACTIVE, GlassKind.NAV_LENS -> 76
                        GlassKind.SURFACE -> 50
                        GlassKind.CARD, GlassKind.BTN_DARK, GlassKind.CHIP, GlassKind.M3_CHIP -> 34
                        else -> 18
                    }, br, bg, bb)),
                    null, Shader.TileMode.CLAMP)
                borderPaint.shader = when (kind) {
                    GlassKind.SURFACE -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(184, 255, 255, 255), Color.argb(42, 255, 255, 255), Color.argb(146, br, bg, bb)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.CARD -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(128, 255, 255, 255), Color.argb(28, 255, 255, 255), Color.argb(76, 255, 255, 255)),
                        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.ACTIVE -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(232, 255, 255, 255), Color.argb(88, 255, 255, 255), Color.argb(196, 255, 255, 255)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.DANGER -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(212, 255, 255, 255), Color.argb(54, 255, 255, 255), Color.argb(138, 255, 255, 255)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.BTN_DARK -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(138, 255, 255, 255), Color.argb(28, 255, 255, 255), Color.argb(62, 255, 255, 255)),
                        floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.NAV_BAR -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(224, 255, 255, 255), Color.argb(42, 255, 255, 255), Color.argb(132, br, bg, bb)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.NAV_LENS -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(246, 255, 255, 255), Color.argb(78, 255, 255, 255), Color.argb(182, 255, 255, 255)),
                        floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
                    GlassKind.CHIP, GlassKind.M3_CHIP -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(124, 255, 255, 255), Color.argb(34, 255, 255, 255)),
                        null, Shader.TileMode.CLAMP)
                    GlassKind.SPHERE -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(170, 255, 255, 255), Color.argb(48, 255, 255, 255)),
                        null, Shader.TileMode.CLAMP)
                    else -> LinearGradient(0f, 0f, w, h,
                        intArrayOf(Color.argb(76, 255, 255, 255), Color.argb(26, 255, 255, 255)),
                        null, Shader.TileMode.CLAMP)
                }
            }
            canvas.drawRoundRect(rect, r, r, basePaint)
            canvas.drawRoundRect(rect, r, r, sheenPaint)
            if (kind != GlassKind.PREVIEW_BOX) {
                // Diagonal glossy reflection + bottom accent caustic, clipped to the glass shape.
                blurClipPath.reset()
                blurClipPath.addRoundRect(rect, r, r, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(blurClipPath)
                canvas.drawRect(rect, glossPaint)
                if (kind != GlassKind.CHIP && kind != GlassKind.M3_CHIP) canvas.drawRect(rect, causticPaint)
                // Crisp inner specular edge (gives the liquid glass thickness).
                val in1 = strokePx * 1.85f
                if (rect.width() > in1 * 3f && rect.height() > in1 * 2.4f) {
                    val ir = (r - in1).coerceAtLeast(0f)
                    borderRect.set(rect.left + in1, rect.top + in1, rect.right - in1, rect.bottom - in1)
                    gradientEdgePaint.strokeWidth = (strokePx * 0.9f).coerceAtLeast(1f)
                    gradientEdgePaint.shader = LinearGradient(0f, borderRect.top, 0f, borderRect.bottom,
                        intArrayOf(Color.argb(when (kind) {
                            GlassKind.ACTIVE, GlassKind.NAV_LENS, GlassKind.DANGER -> 110
                            GlassKind.SURFACE, GlassKind.BTN_DARK -> 70
                            else -> 42
                        }, 255, 255, 255), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.42f), Shader.TileMode.CLAMP)
                    canvas.drawRoundRect(borderRect, ir, ir, gradientEdgePaint)
                }
                canvas.restore()
            }
            val half = strokePx * 0.5f
            borderRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half)
            canvas.drawRoundRect(borderRect, (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f), borderPaint)
        } else {
            if (basePaint.color != Color.TRANSPARENT) canvas.drawRoundRect(rect, r, r, basePaint)
            if (tintPaint.shader != null) canvas.drawRoundRect(rect, r, r, tintPaint)
            if (sheenPaint.shader != null) canvas.drawRoundRect(rect, r, r, sheenPaint)
            val half = strokePx * 0.5f
            borderRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half)
            canvas.drawRoundRect(borderRect, (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f), borderPaint)
        }
        if (LiquidGlassCatalog.uiStyleMode != UiStyleMode.MATERIAL3 && (kind == GlassKind.SURFACE || kind == GlassKind.ACTIVE || kind == GlassKind.CARD || kind == GlassKind.BTN_DARK)) {
            val rimInset = r.coerceAtLeast(strokePx * 2f)
            if (rect.width() > rimInset * 2.2f) {
                rimPaint.color = Color.argb(when (kind) { GlassKind.ACTIVE -> 160; GlassKind.SURFACE -> 112; GlassKind.BTN_DARK -> 96; else -> 70 }, 255, 255, 255)
                rimPaint.strokeWidth = Math.max(1f, strokePx * 0.72f)
                canvas.drawLine(rect.left + rimInset, rect.top + strokePx * 1.55f, rect.right - rimInset, rect.top + strokePx * 1.55f, rimPaint)
            }
        }

        // 3. Single GPU blit for pre-baked snow + icicles + micro grey dots + procedural pine greenery (only when winter theme ON!)
        val decor = decorOverlayBmp
        if (LiquidGlassCatalog.winterThemeEnabled && decor != null && !decor.isRecycled && decorOverlayH > 0f) {
            canvas.drawBitmap(decor, b.left.toFloat(), b.top.toFloat(), decorBmpPaint)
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
    private val orb4Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var orb1Shader: RadialGradient? = null
    private var orb2Shader: RadialGradient? = null
    private var orb3Shader: RadialGradient? = null
    private var orb4Shader: RadialGradient? = null
    private var vignetteShader: RadialGradient? = null
    private var highlightShader: LinearGradient? = null
    private val m1 = Matrix()
    private val m2 = Matrix()
    private val m3 = Matrix()
    private val m4 = Matrix()
    private var wCache = 0
    private var hCache = 0
    private var driftPhase = 0f
    private var driftAnim: ValueAnimator? = null
    private var lastBgFrameMs: Long = 0L
    private var wallpaperIdx: Int = 0

    fun setWallpaperIndex(index: Int) {
        val safe = index.coerceIn(0, LiquidGlassCatalog.IOS_WALLPAPERS.lastIndex)
        if (safe == wallpaperIdx) return
        wallpaperIdx = safe
        wCache = 0
        invalidate()
    }

    init {
        driftPhase = 0f
        // Animator starts lazily when the view becomes attached, visible and resumed.
    }

    private fun startInfiniteDrift() {
        driftAnim?.cancel()
        driftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 42000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                if (!isAttachedToWindow || !isShown || LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3) return@addUpdateListener
                if (GleamSyncEngine.isScrollingNow()) return@addUpdateListener
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastBgFrameMs < 40L) return@addUpdateListener
                lastBgFrameMs = now
                driftPhase = (anim.animatedValue as? Float) ?: 0f
                invalidate()
                LiveCardBackdropBlurEngine.markBackdropDirty(forceImmediate = false)
            }
            start()
        }
    }

    fun pause() { driftAnim?.pause() }
    fun resume() {
        if (driftAnim == null) startInfiniteDrift() else driftAnim?.resume()
    }
    fun release() { driftAnim?.cancel(); driftAnim = null }

    // Do not keep an infinite animator invalidating an off-screen/hidden/detached view.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isShown && windowVisibility == VISIBLE) resume() else pause()
    }

    override fun onDetachedFromWindow() {
        pause()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow && windowVisibility == VISIBLE) resume() else pause()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && isAttachedToWindow && isShown) resume() else pause()
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        wCache = 0
        invalidate()
    }

    private fun wallpaperColors(): IntArray = when (wallpaperIdx) {
        0 -> intArrayOf(Color.parseColor("#0A84FF"), Color.parseColor("#5E5CE6"), Color.parseColor("#64D2FF"), Color.parseColor("#32ADE6")) // Океан
        1 -> intArrayOf(Color.parseColor("#5E5CE6"), Color.parseColor("#BF5AF2"), Color.parseColor("#0A84FF"), Color.parseColor("#64D2FF")) // Индиго
        2 -> intArrayOf(Color.parseColor("#30D158"), Color.parseColor("#64D2FF"), Color.parseColor("#5E5CE6"), Color.parseColor("#0AC8B9")) // Аврора
        3 -> intArrayOf(Color.parseColor("#FF9F0A"), Color.parseColor("#FF375F"), Color.parseColor("#BF5AF2"), Color.parseColor("#FFD60A")) // Закат
        else -> intArrayOf(Color.parseColor("#8E8E93"), Color.parseColor("#48484A"), Color.parseColor("#0A84FF"), Color.parseColor("#636366")) // Графит
    }

    private fun buildShaders(w: Float, h: Float) {
        val wp = wallpaperColors()
        val deep = w.coerceAtLeast(h).coerceAtLeast(1f)
        basePaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(theme.bgBase, theme.bgDeep1, theme.bgDeep2),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        orb1Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(theme.accent, 0.82f), LiquidGlassCatalog.withAlpha(theme.accent, 0.34f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        orb2Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(wp[0], 0.74f), LiquidGlassCatalog.withAlpha(wp[0], 0.28f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.44f, 1f),
            Shader.TileMode.CLAMP
        )
        orb3Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(wp[1], 0.60f), LiquidGlassCatalog.withAlpha(wp[1], 0.24f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        orb4Shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(LiquidGlassCatalog.withAlpha(wp[2], 0.46f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.62f),
            Shader.TileMode.CLAMP
        )
        highlightShader = LinearGradient(
            0f, 0f, 0f, h * 0.42f,
            intArrayOf(Color.argb(26, 255, 255, 255), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        vignetteShader = RadialGradient(
            w * 0.5f, h * 0.42f, deep * 0.78f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(118, 0, 2, 8)),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        orb1Paint.shader = orb1Shader
        orb2Paint.shader = orb2Shader
        orb3Paint.shader = orb3Shader
        orb4Paint.shader = orb4Shader
        highlightPaint.shader = highlightShader
        vignettePaint.shader = vignetteShader
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3) {
            canvas.drawColor(Color.BLACK)
            return
        }
        if (width != wCache || height != hCache) {
            wCache = width
            hCache = height
            buildShaders(width.toFloat(), height.toFloat())
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val dim = w.coerceAtLeast(h).coerceAtLeast(1f)
        val t = driftPhase * (Math.PI * 2.0).toFloat()
        canvas.drawRect(0f, 0f, w, h, basePaint)

        val r1 = dim * 0.72f
        m1.reset(); m1.setScale(r1, r1)
        m1.postTranslate(w * (0.22f + 0.13f * sin(t.toDouble()).toFloat()), h * (0.16f + 0.08f * cos(t.toDouble()).toFloat()))
        orb1Shader?.setLocalMatrix(m1)
        canvas.drawRect(0f, 0f, w, h, orb1Paint)

        val r2 = dim * 0.68f
        m2.reset(); m2.setScale(r2, r2)
        m2.postTranslate(w * (0.86f - 0.12f * cos(t.toDouble()).toFloat()), h * (0.68f - 0.10f * sin(t.toDouble()).toFloat()))
        orb2Shader?.setLocalMatrix(m2)
        canvas.drawRect(0f, 0f, w, h, orb2Paint)

        val r3 = dim * 0.60f
        m3.reset(); m3.setScale(r3, r3)
        m3.postTranslate(w * (0.24f + 0.18f * sin((t + 1.7f).toDouble()).toFloat()), h * (0.86f + 0.08f * cos((t + 0.9f).toDouble()).toFloat()))
        orb3Shader?.setLocalMatrix(m3)
        canvas.drawRect(0f, 0f, w, h, orb3Paint)

        val r4 = dim * 0.52f
        m4.reset(); m4.setScale(r4, r4)
        m4.postTranslate(w * (0.80f + 0.12f * cos((t * 0.8f + 2.2f).toDouble()).toFloat()), h * (0.14f + 0.10f * sin((t + 0.4f).toDouble()).toFloat()))
        orb4Shader?.setLocalMatrix(m4)
        canvas.drawRect(0f, 0f, w, h, orb4Paint)

        canvas.drawRect(0f, 0f, w, h * 0.42f, highlightPaint)
        canvas.drawRect(0f, 0f, w, h, vignettePaint)
    }
}

/**
 * Exact #hdBgLayer (opacity 0.38 cover crop) + #hdTintLayer (radial accent tint)
 */
class HdBgView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var tileBitmap: Bitmap? = null
    private var tileShader: BitmapShader? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderMatrix = Matrix()
    private var currentAssetFile: String = ""
    private var cachedTileAccent: Int = 0
    private var cachedTileAsset: String = ""
    private var cachedTileStyle: UiStyleMode? = null
    @Volatile private var released = false

    init {
        visibility = GONE
    }

    fun pause() {}
    fun resume() {}

    fun release() {
        released = true
        val old = tileBitmap
        tileBitmap = null
        tileShader = null
        bmpPaint.shader = null
        visibility = GONE
        if (old != null && !old.isRecycled) {
            try { old.recycle() } catch (_: Throwable) {}
        }
    }

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        if (currentAssetFile.isNotEmpty() && !released) {
            rebuildVectorTileIfNeeded()
        }
        invalidate()
    }

    fun setBgAsset(assetFile: String) {
        currentAssetFile = assetFile
        if (assetFile.isEmpty()) {
            val old = tileBitmap
            tileBitmap = null
            tileShader = null
            bmpPaint.shader = null
            cachedTileAsset = ""
            visibility = GONE
            if (old != null && !old.isRecycled) {
                try { old.recycle() } catch (_: Throwable) {}
            }
            invalidate()
            return
        }
        visibility = VISIBLE
        rebuildVectorTileIfNeeded()
        invalidate()
    }

    /**
     * v285 Razor-thin procedural hairline pattern generator (4x thinner than old 5-8px raster PNGs!):
     * - Grid ("Сетка"): ~1.3px hairlines with pure #000000 black squares between them
     * - Hex ("Гексы"): ~1.15px honeycomb hairlines with pure #000000 black interior
     * - Titanium ("Титан"): ~1.05px fine metallic cross-mesh hairlines
     * - Carbon ("Карбон"): ~1.1px crisp diagonal micro-weave hairlines
     * Colored strictly in Material 3 (`theme.accent`); neutral monochrome in iOS!
     */
    private fun rebuildVectorTileIfNeeded() {
        if (released || currentAssetFile.isEmpty()) return
        val curStyle = LiquidGlassCatalog.uiStyleMode
        val accentCol = theme.accent
        if (tileBitmap != null && !tileBitmap!!.isRecycled &&
            cachedTileStyle == curStyle && cachedTileAccent == accentCol && cachedTileAsset == currentAssetFile
        ) {
            return
        }
        cachedTileStyle = curStyle
        cachedTileAccent = accentCol
        cachedTileAsset = currentAssetFile

        val d = resources.displayMetrics.density.coerceAtLeast(1f)
        val isM3 = (curStyle == UiStyleMode.MATERIAL3)
        // Strict rule: background lines are colored ONLY in Material 3; in iOS they stay neutral silver-white
        // with enough contrast to shine clearly through frosted iOS glass blur!
        val primaryLineColor = if (isM3) {
            LiquidGlassCatalog.withAlpha(accentCol, 0.70f)
        } else {
            Color.argb(148, 230, 238, 250)
        }
        val secondaryLineColor = if (isM3) {
            LiquidGlassCatalog.withAlpha(accentCol, 0.28f)
        } else {
            Color.argb(72, 220, 228, 244)
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = primaryLineColor
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.MITER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = secondaryLineColor
            strokeCap = Paint.Cap.SQUARE
        }

        val newTile: Bitmap = when {
            currentAssetFile.contains(StrVault.m(1466230035, byteArrayOf(-9,79,77,67,43,104,-76,120,32,-30))) -> {
                // 4x thinner than old 7.8px raster grid: razor-sharp ~1.3px hairline on ~72px cell!
                val cell = (24f * d).roundToInt().coerceIn(58, 92)
                val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                if (isM3) c.drawColor(Color.BLACK) else c.drawColor(Color.TRANSPARENT)
                linePaint.strokeWidth = if (isM3) (0.45f * d).coerceIn(1.0f, 1.45f) else (0.72f * d).coerceIn(1.6f, 2.2f)
                val p = linePaint.strokeWidth * 0.5f
                c.drawLine(0f, p, cell.toFloat(), p, linePaint)
                c.drawLine(p, 0f, p, cell.toFloat(), linePaint)
                bmp
            }
            currentAssetFile.contains(StrVault.d(44973, byteArrayOf(125,121,-97,5,-65,-92,62,82,-99,82,121,25))) -> {
                // 4x thinner than old 5.6px raster hex: razor-sharp ~1.15px honeycomb hairlines!
                val r = (13f * d).coerceIn(28f, 44f)
                val hexH = (kotlin.math.sqrt(3.0) * r).toFloat()
                val tileW = (3f * r).roundToInt().coerceAtLeast(64)
                val tileH = hexH.roundToInt().coerceAtLeast(48)
                val bmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                if (isM3) c.drawColor(Color.BLACK) else c.drawColor(Color.TRANSPARENT)
                linePaint.strokeWidth = if (isM3) (0.40f * d).coerceIn(0.95f, 1.30f) else (0.64f * d).coerceIn(1.45f, 2.0f)
                val hp = Path()
                fun drawHexAt(cx: Float, cy: Float) {
                    hp.reset()
                    for (k in 0..5) {
                        val ang = Math.toRadians(60.0 * k)
                        val px = cx + (r * kotlin.math.cos(ang)).toFloat()
                        val py = cy + (r * kotlin.math.sin(ang)).toFloat()
                        if (k == 0) hp.moveTo(px, py) else hp.lineTo(px, py)
                    }
                    hp.close()
                    c.drawPath(hp, linePaint)
                }
                val centers = arrayOf(
                    0f to 0f,
                    tileW.toFloat() to 0f,
                    0f to tileH.toFloat(),
                    tileW.toFloat() to tileH.toFloat(),
                    (tileW * 0.5f) to (tileH * 0.5f)
                )
                for ((cx, cy) in centers) drawHexAt(cx, cy)
                bmp
            }
            currentAssetFile.contains(StrVault.d(25677, byteArrayOf(-128,40,-113,-28,16,24,68,-110,-72,-94,-30,-19,13))) -> {
                // 4x thinner fine brushed titanium diagonal micro-mesh (~1.05px hairlines)!
                val cell = (16f * d).roundToInt().coerceIn(38, 60)
                val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                if (isM3) c.drawColor(Color.BLACK) else c.drawColor(Color.TRANSPARENT)
                val f = cell.toFloat()
                linePaint.strokeWidth = if (isM3) (0.36f * d).coerceIn(0.85f, 1.20f) else (0.60f * d).coerceIn(1.35f, 1.85f)
                subPaint.strokeWidth = if (isM3) (0.32f * d).coerceIn(0.75f, 1.05f) else (0.50f * d).coerceIn(1.1f, 1.55f)
                c.drawLine(0f, 0f, f, f, linePaint)
                c.drawLine(0f, f, f, 0f, subPaint)
                c.drawLine(-f * 0.5f, f * 0.5f, f * 0.5f, f * 1.5f, subPaint)
                c.drawLine(f * 0.5f, -f * 0.5f, f * 1.5f, f * 0.5f, subPaint)
                bmp
            }
            else -> {
                // Carbon ("Карбон"): razor-thin diagonal micro-weave (~1.1px fibers, 4x thinner than old 5px stripes)!
                val cell = (10f * d).roundToInt().coerceIn(24, 38)
                val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                if (isM3) c.drawColor(Color.BLACK) else c.drawColor(Color.TRANSPARENT)
                val f = cell.toFloat()
                linePaint.strokeWidth = if (isM3) (0.38f * d).coerceIn(0.90f, 1.25f) else (0.62f * d).coerceIn(1.4f, 1.9f)
                subPaint.strokeWidth = if (isM3) (0.34f * d).coerceIn(0.80f, 1.10f) else (0.52f * d).coerceIn(1.15f, 1.6f)
                c.drawLine(0f, f, f, 0f, linePaint)
                c.drawLine(-f * 0.5f, f * 0.5f, f * 0.5f, -f * 0.5f, linePaint)
                c.drawLine(f * 0.5f, f * 1.5f, f * 1.5f, f * 0.5f, linePaint)
                c.drawLine(0f, f * 0.5f, f * 0.5f, f, subPaint)
                c.drawLine(f * 0.5f, 0f, f, f * 0.5f, subPaint)
                bmp
            }
        }

        val old = tileBitmap
        tileBitmap = newTile
        tileShader = BitmapShader(newTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        bmpPaint.shader = tileShader
        bmpPaint.colorFilter = null
        bmpPaint.alpha = 255
        if (old != null && old !== newTile && !old.isRecycled) {
            try { old.recycle() } catch (_: Throwable) {}
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (currentAssetFile.isEmpty() || width <= 0 || height <= 0) return
        rebuildVectorTileIfNeeded()
        val sh = tileShader ?: return
        shaderMatrix.reset()
        sh.setLocalMatrix(shaderMatrix)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bmpPaint)
    }
}

/**
 * Exact #shaderFxLayer GPU Shaders: aurora (18s conic spin), scanline (4dp lines), prism (8s drift)
 */
@TargetApi(Build.VERSION_CODES.TIRAMISU)
private object AgslShaderBridge {
    fun create(src: String): Shader? = try { RuntimeShader(src) } catch (_: Throwable) { null }

    fun updateUniforms(shader: Shader, w: Float, h: Float, phase: Float, accent: Int, sec: Int) {
        val rs = shader as? RuntimeShader ?: return
        try {
        rs.setFloatUniform(StrVault.k(877074876, 1366272347, byteArrayOf(85,17,7,-100)), w, h)
        rs.setFloatUniform(StrVault.x(24827, byteArrayOf(-71,-119), byteArrayOf(116,81,-80)), phase)
        rs.setFloatUniform(StrVault.m(1508713264, byteArrayOf(72,-31,-62,72,31)), Color.red(accent) / 255f, Color.green(accent) / 255f, Color.blue(accent) / 255f)
        rs.setFloatUniform(StrVault.k(1485493925, 1688932277, byteArrayOf(10,68,-20,19,93)), Color.red(sec) / 255f, Color.green(sec) / 255f, Color.blue(sec) / 255f)
        } catch (_: Throwable) {}
    }
}

/**
 * Synchronized Global Light-Gleam & Background Animation Clock (v132):
 * Drives ALL 5 animated backgrounds AND the synchronized specular light-beam ("блик света")
 * gliding simultaneously across all config cards at native 60/90/120/144Hz!
 */
object GleamSyncEngine {
    @Volatile var shaderId: String = StrVault.x(51407, byteArrayOf(-70,77,-57,12,-71,-95), byteArrayOf(-104,44,-111,-93,12,118,-52))
    @Volatile var bgPhase: Float = 0f
    @Volatile var gleamPhase: Float = 0f
    @Volatile var accentColor: Int = Color.parseColor(StrVault.m(1314311899, byteArrayOf(102,90,88,16,-48,-61,122)))
    @Volatile var secColor: Int = Color.parseColor(StrVault.k(1913601973, 1499131095, byteArrayOf(117,-88,-96,-78,-18,-103,-43)))
    @Volatile var brightColor: Int = Color.parseColor(StrVault.x(48181, byteArrayOf(-50,-122,-127), byteArrayOf(-54,-49,61,-83)))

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
        if (shaderId == StrVault.m(979229380, byteArrayOf(75,-74,-28)) || gleamPhase > 0.78f || isScrollingNow()) return
        val nowNs = System.nanoTime()
        if (nowNs - lastNotifyNs < 50_000_000L) return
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
 * Config card container.
 *
 * Card surfaces intentionally have no animated specular beam, sheen sweep,
 * or moving rim highlight. The card keeps its normal child rendering and
 * touch behavior without an additional drawing pass.
 */
class GleamConfigCardLayout(context: Context) : android.widget.LinearLayout(context) {
    private val touchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowMatrix = Matrix()
    private var cachedGlowShader: RadialGradient? = null
    private var cachedGlowR = -1f
    private var cachedGlowColor = 0
    private var tx = -1f; private var ty = -1f; private var glow = 0f
    private var glowAnim: ValueAnimator? = null

    init { setWillNotDraw(false) }

    private fun animateGlow(target: Float) {
        glowAnim?.cancel()
        glowAnim = ValueAnimator.ofFloat(glow, target).apply {
            duration = if (target > 0f) 140L else 280L
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { glow = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.IOS) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { tx = ev.x; ty = ev.y; animateGlow(1f) }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.x - tx) >= 8f || kotlin.math.abs(ev.y - ty) >= 8f) {
                        tx = ev.x; ty = ev.y
                        if (glow > 0.05f) invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animateGlow(0f)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.IOS && glow > 0.02f && tx >= 0f && width > 0 && height > 0) {
            val r = (width.coerceAtLeast(height) * 0.52f).coerceAtLeast(1f)
            val c = GleamSyncEngine.brightColor
            if (cachedGlowShader == null || kotlin.math.abs(cachedGlowR - r) > 2f || cachedGlowColor != c) {
                cachedGlowR = r
                cachedGlowColor = c
                cachedGlowShader = RadialGradient(
                    0f, 0f, r,
                    intArrayOf(Color.argb(46, Color.red(c), Color.green(c), Color.blue(c)), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
            }
            glowMatrix.setTranslate(tx, ty)
            cachedGlowShader?.setLocalMatrix(glowMatrix)
            touchPaint.shader = cachedGlowShader
            touchPaint.alpha = (glow * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(tx, ty, r, touchPaint)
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
    private var shaderId: String = StrVault.k(458410206, 1175821701, byteArrayOf(-17,-112,-110,-33,107,-43,70,-60,90,43,-84,14,-61))
    private var bgPhase: Float = 0f
    private var gleamPhase: Float = 0f
    private var bgAnimator: ValueAnimator? = null
    private var gleamAnimator: ValueAnimator? = null
    private var chromeLoopScheduled = false
    private var chromePaused = false
    private var chromeReleased = false
    private var chromeLastNs = 0L

    private val chromeTickRunnable = object : Runnable {
        override fun run() {
            chromeLoopScheduled = false
            if (chromeReleased || chromePaused || shaderId != StrVault.x(45478, byteArrayOf(-122,91,-60,89,0,89), byteArrayOf(96,72,-77,-112,-124,-78,-62)) || !isAttachedToWindow) return
            val now = System.nanoTime()
            if (chromeLastNs == 0L) chromeLastNs = now
            val dt = ((now - chromeLastNs) / 1_000_000_000f).coerceIn(0.01f, 0.08f)
            chromeLastNs = now
            bgPhase = (bgPhase + dt * 0.055f) % 1f
            invalidate()
            LiveCardBackdropBlurEngine.markBackdropDirty(forceImmediate = false)
            scheduleChromeTick()
        }
    }

    private fun scheduleChromeTick() { chromeLoopScheduled = false }

    private fun stopChromeTick() {
        removeCallbacks(chromeTickRunnable)
        chromeLoopScheduled = false
    }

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
        shaderId = if (id == StrVault.k(284377427, 1114446329, byteArrayOf(27,-127,-82))) StrVault.m(1514285941, byteArrayOf(-62,102,114)) else StrVault.m(2144823640, byteArrayOf(38,107,-23,-2,39,-57,-52,34,-11,-106,51,77,99))
        GleamSyncEngine.shaderId = shaderId
        stopChromeTick()
        bgAnimator?.cancel()
        gleamAnimator?.cancel()
        bgAnimator = null
        gleamAnimator = null

        if (shaderId == StrVault.k(1908073706, 989802814, byteArrayOf(127,-10,89))) {
            visibility = GONE
            GleamSyncEngine.notifyFrame()
            return
        }
        visibility = VISIBLE
        syncThemeToGleam()
        chromeLastNs = System.nanoTime()
        invalidate()
        scheduleChromeTick()
    }

    fun pause() {
        chromePaused = true
        stopChromeTick()
        bgAnimator?.pause()
        gleamAnimator?.pause()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!chromePaused && !chromeReleased && shaderId == StrVault.x(1125, byteArrayOf(-119,-90,-115,-3,110,0), byteArrayOf(-55,-24,-9,-78,-23,20,17))) {
            chromeLastNs = System.nanoTime()
            scheduleChromeTick()
        }
    }

    override fun onDetachedFromWindow() {
        stopChromeTick()
        super.onDetachedFromWindow()
    }

    fun resume() {
        if (chromeReleased) return
        chromePaused = false
        if (shaderId == StrVault.m(1969144375, byteArrayOf(16,22,-7,-39,109,-7,6,60,67,-79,29,-12,-127))) {
            chromeLastNs = System.nanoTime()
            scheduleChromeTick()
        }
    }

    fun release() {
        chromeReleased = true
        stopChromeTick()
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
        if (shaderId == StrVault.k(1683804100, 372492016, byteArrayOf(-94,-48,-19)) || width <= 0 || height <= 0) return
        // Keep background pure #000000 black in Material 3 (only outlines + M3 pattern lines are colored!)
        if (LiquidGlassCatalog.uiStyleMode == UiStyleMode.MATERIAL3) return
        val w = width.toFloat()
        val h = height.toFloat()
        val tau = (Math.PI * 2.0).toFloat()
        val t = bgPhase * tau

        when (shaderId) {
            StrVault.x(27464, byteArrayOf(31,16,101,-17,-98), byteArrayOf(106,-95,101,68,-52)) -> drawSilkGleamBg(canvas, w, h, t)
            StrVault.m(849996858, byteArrayOf(7,95,119,-38,84,-8,69,55,-126,-116,-17,-91)) -> drawCyberPlasmaBg(canvas, w, h, t)
            StrVault.k(1877610440, 2142294027, byteArrayOf(-110,33,11,106,-98,62,22,78,-45,-59,-103,6,-104)) -> drawLiquidChromeBg(canvas, w, h, t)
            StrVault.x(38299, byteArrayOf(-67,-79,51,-46,-25,-2), byteArrayOf(92,-68,-67,-1,18,83)) -> drawSolarCoronaBg(canvas, w, h, t)
            StrVault.m(443536496, byteArrayOf(75,-21,55,50,111,97,-42,-115,85,118,113,32,59)) -> drawQuantumPrismBg(canvas, w, h, t)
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
        // Keep the radar static while idle. A permanent 16-second ValueAnimator
        // wakes the UI thread on every display frame even when this view is off-screen.
        setLayerType(LAYER_TYPE_HARDWARE, null)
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
        // A short one-shot accent is enough; never restart an infinite idle loop.
        startSpin(900L)
    }

    private fun startSpin(durMs: Long) {
        spinAnim?.cancel()
        spinAnim = ValueAnimator.ofFloat(spinDeg, spinDeg + 360f).apply {
            duration = durMs
            repeatCount = 0
            interpolator = LinearInterpolator()
            addUpdateListener {
                spinDeg = ((it.animatedValue as? Float) ?: 0f) % 360f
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
    private var targetAspect = 4f / 3f
    private var isShrinkMode = false
    private var animValue = 1f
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
        val clean = ratio.trim().uppercase(java.util.Locale.US)
        val aspect = when (clean) {
            StrVault.k(2103232823, 106858732, byteArrayOf(-51,-35,-35)) -> 1f
            StrVault.m(49094339, byteArrayOf(-98,-70,92)) -> 1.25f
            StrVault.m(1090315108, byteArrayOf(43,-84,42)) -> 4f / 3f
            StrVault.k(1283172229, 1538506395, byteArrayOf(-66,100,-106)) -> 1.5f
            StrVault.x(12075, byteArrayOf(2,-18), byteArrayOf(-76,-94,1)) -> 1.6f
            StrVault.m(452742280, byteArrayOf(15,4,125,22,41,14,-51,116)), StrVault.k(1778224901, 677069247, byteArrayOf(125,-42,38)) -> 5f / 3f
            StrVault.x(62045, byteArrayOf(-41,-72), byteArrayOf(123,41)) -> 16f / 9f
            StrVault.m(1661475671, byteArrayOf(-34,-74,-74,110)) -> 21f / 9f
            else -> targetAspect
        }
        isShrinkMode = clean.startsWith(StrVault.k(765931761, 1758195864, byteArrayOf(1,-108,95,-114,111,46,79)))
        val scale = if (isShrinkMode) {
            (clean.substringAfter('-', StrVault.m(824141446, byteArrayOf(35,121))).toFloatOrNull() ?: 84f).coerceIn(50f, 96f) / 100f
        } else 1f
        targetAspect = aspect
        anim?.cancel()
        if (animate) {
            anim = ValueAnimator.ofFloat(animValue, scale).apply {
                duration = 200L
                addUpdateListener {
                    animValue = (it.animatedValue as? Float) ?: 0f
                    invalidate()
                }
                start()
            }
        } else {
            animValue = scale
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val cx = width * 0.5f
        val cy = height * 0.5f
        val ow = (220f * density).coerceAtMost(width - 24f * density)
        val oh = (114f * density).coerceAtMost(height - 20f * density)
        outerRect.set(cx - ow * 0.5f, cy - oh * 0.5f, cx + ow * 0.5f, cy + oh * 0.5f)
        canvas.drawRoundRect(outerRect, 12f * density, 12f * density, outerPaint)

        var iw: Float
        var ih: Float
        if (isShrinkMode) {
            // Side-squeeze preview: full height, compressed inward from left & right sides!
            ih = oh
            iw = (ow * animValue).coerceIn(ow * 0.45f, ow)
        } else {
            val safeAspect = targetAspect.coerceIn(1f, 21f / 9f)
            iw = ow
            ih = iw / safeAspect
            if (ih > oh) {
                ih = oh
                iw = ih * safeAspect
            }
        }
        innerRect.set(cx - iw * 0.5f, cy - ih * 0.5f, cx + iw * 0.5f, cy + ih * 0.5f)
        innerFillPaint.shader = RadialGradient(
            innerRect.left + iw * 0.2f, innerRect.top + ih * 0.14f, maxOf(iw, ih) * 1.25f,
            intArrayOf(
                Color.argb(82, 255, 255, 255),
                LiquidGlassCatalog.withAlpha(theme.accent, 0.36f),
                LiquidGlassCatalog.withAlpha(theme.sec, 0.32f)
            ),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, 10f * density, 10f * density, innerFillPaint)
        canvas.drawRoundRect(innerRect, 10f * density, 10f * density, innerStrokePaint)

        val fm = plusPaint.fontMetrics
        val ty = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(StrVault.m(1813092228, byteArrayOf(79)), cx, ty, plusPaint)
    }
}

/**
 * Circular Avatar View: draws saved gallery photo OR emoji / letter inside the glossy sphere
 */
class CircularAvatarView(context: Context, private var theme: LiquidTheme) : View(context) {
    private var bitmap: Bitmap? = null
    private var labelText: String = StrVault.k(298312571, 1816425065, byteArrayOf(70))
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
        labelText = fallbackText.ifEmpty { StrVault.m(74659464, byteArrayOf(-73)) }
        bitmap = bmp
        invalidate()
    }

    fun setAvatar(imageFile: File?, fallbackText: String) {
        labelText = fallbackText.ifEmpty { StrVault.m(268179685, byteArrayOf(83)) }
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
        if (bmp != null && !bmp.isRecycled && width > 0 && height > 0 && bmp.width > 0 && bmp.height > 0) {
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
            8 -> { // Chat bubble
                r.set(3f, 4f, 21f, 17.5f); canvas.drawRoundRect(r, 4f, 4f, strokePaint)
                path.reset()
                path.moveTo(8f, 17.5f); path.lineTo(8f, 21f); path.lineTo(13f, 17.5f)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(8f, 10.8f, 1.1f, fillPaint)
                canvas.drawCircle(12f, 10.8f, 1.1f, fillPaint)
                canvas.drawCircle(16f, 10.8f, 1.1f, fillPaint)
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

/**
 * Live split-comparison preview for Blurry Graphics PRO (Stock vs ANGLE + Vulkan LOD + Downscale).
 */
class BlurryGfxPreviewView(context: Context, private var theme: LiquidTheme) : View(context) {
    private val density = resources.displayMetrics.density
    private var activeEnabled: Boolean = false
    private var lodLevel: Int = 4
    private var renderScalePct: Int = 100
    private var blackSkyOn: Boolean = false
    private var plasticineMode: Boolean = true

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.6f * density
        color = Color.argb(175, 255, 255, 255)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 10.5f * density
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 224, 238, 255)
        textSize = 9.5f * density
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmpRect = RectF()

    fun setTheme(newTheme: LiquidTheme) {
        theme = newTheme
        invalidate()
    }

    fun updatePreview(enabled: Boolean, level: Int, scalePct: Int, blackSky: Boolean = false, plasticine: Boolean = true) {
        activeEnabled = enabled
        lodLevel = level.coerceIn(1, 4)
        renderScalePct = scalePct.coerceIn(40, 100)
        blackSkyOn = blackSky
        plasticineMode = plasticine
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val mid = w * 0.5f

        bgPaint.color = Color.argb(150, 12, 18, 30)
        canvas.drawRect(0f, 0f, mid, h, bgPaint)
        gridPaint.color = Color.argb(46, 255, 255, 255)
        val step = 11f * density
        var gx = step
        while (gx < mid) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = step
        while (gy < h) {
            canvas.drawLine(0f, gy, mid, gy, gridPaint)
            gy += step
        }
        blockPaint.color = Color.argb(165, 92, 118, 152)
        tmpRect.set(w * 0.10f, h * 0.44f, w * 0.28f, h * 0.80f)
        canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)
        blockPaint.color = Color.argb(190, 150, 178, 212)
        tmpRect.set(w * 0.22f, h * 0.54f, w * 0.41f, h * 0.82f)
        canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)

        val smoothIntensity = if (activeEnabled) (0.35f + lodLevel * 0.16f).coerceIn(0.4f, 1f) else 0.30f
        bgPaint.color = Color.argb(170, 10, 16, 28)
        canvas.drawRect(mid, 0f, w, h, bgPaint)

        if (!activeEnabled && !blackSkyOn) {
            blockPaint.color = Color.argb(120, 76, 98, 128)
            tmpRect.set(mid + w * 0.08f, h * 0.44f, mid + w * 0.28f, h * 0.80f)
            canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)
            blockPaint.color = Color.argb(135, 118, 142, 174)
            tmpRect.set(mid + w * 0.21f, h * 0.54f, mid + w * 0.40f, h * 0.82f)
            canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)
        } else {
            if (blackSkyOn) {
                blockPaint.color = Color.rgb(3, 4, 7)
                canvas.drawRect(mid, 0f, w, h * 0.48f, blockPaint)
            } else {
                val accentTint = LiquidGlassCatalog.withAlpha(theme.accent, 0.20f + smoothIntensity * 0.16f)
                blockPaint.color = accentTint
                canvas.drawRect(mid, 0f, w, h * 0.46f, blockPaint)
            }

            if (!activeEnabled) {
                blockPaint.color = Color.argb(165, 92, 118, 152)
                tmpRect.set(mid + w * 0.08f, h * 0.44f, mid + w * 0.28f, h * 0.80f)
                canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)
                blockPaint.color = Color.argb(190, 150, 178, 212)
                tmpRect.set(mid + w * 0.21f, h * 0.54f, mid + w * 0.40f, h * 0.82f)
                canvas.drawRoundRect(tmpRect, 4f * density, 4f * density, blockPaint)
            } else if (plasticineMode) {
                val crateR = (12f + lodLevel * 4.5f) * density
                blockPaint.color = LiquidGlassCatalog.withAlpha(theme.sec, 0.46f)
                tmpRect.set(mid + w * 0.08f, h * 0.44f, mid + w * 0.28f, h * 0.80f)
                canvas.drawRoundRect(tmpRect, crateR, crateR, blockPaint)
                blockPaint.color = LiquidGlassCatalog.withAlpha(theme.accentBright, 0.56f)
                tmpRect.set(mid + w * 0.21f, h * 0.54f, mid + w * 0.40f, h * 0.82f)
                canvas.drawRoundRect(tmpRect, crateR, crateR, blockPaint)
            } else {
                val pxSz = (8f + lodLevel * 3.2f) * density
                var bx = mid + w * 0.08f
                val endX = mid + w * 0.41f
                while (bx < endX) {
                    var by = h * 0.46f
                    while (by < h * 0.80f) {
                        val alt = (((bx / pxSz).toInt() + (by / pxSz).toInt()) and 1) == 0
                        blockPaint.color = if (alt) LiquidGlassCatalog.withAlpha(theme.sec, 0.52f) else LiquidGlassCatalog.withAlpha(theme.accentBright, 0.45f)
                        canvas.drawRect(bx, by, (bx + pxSz - 1f).coerceAtMost(endX), (by + pxSz - 1f).coerceAtMost(h * 0.82f), blockPaint)
                        by += pxSz
                    }
                    bx += pxSz
                }
            }
        }

        canvas.drawLine(mid, 8f * density, mid, h - 8f * density, dividerPaint)

        val pad = 8f * density
        badgeBgPaint.color = Color.argb(145, 0, 0, 0)
        tmpRect.set(pad, pad, pad + 64f * density, pad + 20f * density)
        canvas.drawRoundRect(tmpRect, 10f * density, 10f * density, badgeBgPaint)
        canvas.drawText(StrVault.d(42966, byteArrayOf(-30,-17,93,63,-113,114,-76,60)), pad + 12f * density, pad + 13.5f * density, labelPaint)

        val lodBiasVal = if (plasticineMode) {
            when (lodLevel) { 1 -> 10; 2 -> 15; 3 -> 20; else -> 120 }
        } else {
            when (lodLevel) { 1 -> 9; 2 -> 12; 3 -> 16; else -> 116 }
        }
        val rightLbl = when {
            !activeEnabled && !blackSkyOn -> StrVault.k(1364425497, 1992552374, byteArrayOf(-34,56,37,-5,44,74,-13,-109))
            !activeEnabled && blackSkyOn -> StrVault.x(33001, byteArrayOf(-93,25,-24,-63), byteArrayOf(75,-75,-64,-42,69))
            plasticineMode -> if (lodLevel == 2) StrVault.m(479606800, byteArrayOf(97,1,-56,118,-8,118,86,-104,118,-100)) else (StrVault.d(15433, byteArrayOf(-20,-58,-74,-77,-81,-12)) + ((lodBiasVal).toString()))
            else -> (StrVault.d(30578, byteArrayOf(105,-47,-116,-88,-88,-16,-111)) + ((lodBiasVal).toString()))
        }
        val rBadgeW = if (!activeEnabled && !blackSkyOn) 56f * density else 92f * density
        badgeBgPaint.color = if (activeEnabled || blackSkyOn) LiquidGlassCatalog.withAlpha(theme.accent, 0.48f) else Color.argb(145, 0, 0, 0)
        tmpRect.set(w - pad - rBadgeW, pad, w - pad, pad + 20f * density)
        canvas.drawRoundRect(tmpRect, 10f * density, 10f * density, badgeBgPaint)
        canvas.drawText(rightLbl, w - pad - rBadgeW + 10f * density, pad + 13.5f * density, labelPaint)

        val gpuGain = (lodLevel * 8 + ((100 - renderScalePct) * 0.50f).toInt()).coerceIn(8, 60)
        val skyTag = if (blackSkyOn) StrVault.k(566572315, 2068758196, byteArrayOf(36,89,110,-8,-54,-115,1,-125,95,90,105,-108,-88)) else ""
        val styleTag = if (plasticineMode) StrVault.x(59232, byteArrayOf(122,5,-91,53,-94,-48,117,119,-31), byteArrayOf(-31,-52,-126,-26,-79,-9,117,94,-43)) else StrVault.m(1449199601, byteArrayOf(53,33,29,-68,49,32,-3,-99,-8,60,-4,95,-72,-9,-29,126))
        val foot = when {
            !activeEnabled && !blackSkyOn -> StrVault.k(1839545060, 539424802, byteArrayOf(123,68,-104,-48,-80,-13,64,-59,38,111,-27,-62,126,62,98,108,1,116,23,94,-62,-61,-57,25,127,51,-73,91,-75,12,102,-104,-76,-112,-113,63,-119,95,-125,-45,79,-80,20,-31,104,-107,73,-110,65,-98,12,83,-2,3,-48,99,106,-36,-97,34,-76,8,61))
            !activeEnabled && blackSkyOn -> StrVault.x(23400, byteArrayOf(-58,112,99,-24,-88,-77,-36,122,-103,3,14,48,-46,-2,94,-105,2,-106,16,-45,42,11,-84,-69,-33,-89,-1,-93,38,-85,-11,-46,34,-87,93,-38,4,-8), byteArrayOf(73,-28,-124,70,-5,-65,52,-57,-101,-109,-70,96,-124,-107,-79,63,-51,-44,107,-117,-75,-30,26,-15,88,55,-98,49,-56,-46,111,-106,103,-11,-88,-15,105,17))
            renderScalePct < 100 -> (((styleTag).toString()) + StrVault.k(353883764, 1855522565, byteArrayOf(-29,-98)) + ((lodBiasVal).toString()) + StrVault.d(38950, byteArrayOf(54,97,-67,-44,-24)) + ((renderScalePct).toString()) + "%" + ((skyTag).toString()) + StrVault.x(43014, byteArrayOf(94,98,34), byteArrayOf(-41,-48,-12)) + ((gpuGain).toString()) + StrVault.x(44077, byteArrayOf(4,-53), byteArrayOf(-97,-110,-105)))
            else -> (((styleTag).toString()) + StrVault.x(14391, byteArrayOf(-70,69)) + ((lodBiasVal).toString()) + StrVault.k(1329503414, 1452413574, byteArrayOf(-21,27,-40,13,-1,-30,-25,-123,121)) + ((skyTag).toString()) + StrVault.d(31404, byteArrayOf(65,111,127,-78,91,41)) + ((gpuGain).toString()) + StrVault.x(10636, byteArrayOf(34,-90), byteArrayOf(38,-42,-11)))
        }
        badgeBgPaint.color = Color.argb(155, 5, 9, 18)
        tmpRect.set(pad, h - 24f * density, w - pad, h - 6f * density)
        canvas.drawRoundRect(tmpRect, 9f * density, 9f * density, badgeBgPaint)
        subPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(foot, mid, h - 11.5f * density, subPaint)
    }
}

// =========================================================================
// iOS SPRING PHYSICS & ELASTIC RUBBER-BAND OVERSCROLL (ZERO VISUAL CHANGES)
// =========================================================================
object IosSpringPhysics {
    fun iosSheetCurve(): PathInterpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)
    fun iosEaseOutFast(): PathInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    fun isReducedMotion(@Suppress("UNUSED_PARAMETER") ctx: Context): Boolean {
        // Automatically adapts to low-RAM hardware without honoring global gaming animator_duration_scale=0.0!
        return AutoGraphicsProfile.isLowMotionDevice()
    }

    /** Apple rubber-band resistance: offset = (overshoot * dim * 0.55) / (dim + 0.55 * |overshoot|) */
    fun rubberBand(overshoot: Float, dim: Float): Float {
        if (overshoot == 0f || dim <= 0f) return 0f
        val c = 0.55f
        return (overshoot * dim * c) / (dim + c * kotlin.math.abs(overshoot))
    }

    /** Inverse rubber-band so grabbing mid-spring starts 1:1 from current stretch with zero jump! */
    fun inverseRubberBand(offset: Float, dim: Float): Float {
        if (offset == 0f || dim <= 0f) return 0f
        val c = 0.55f
        val maxOff = dim * 0.92f
        val clamped = offset.coerceIn(-maxOff, maxOff)
        val denom = (dim - kotlin.math.abs(clamped)).coerceAtLeast(1f)
        return (clamped * dim) / (c * denom)
    }

    /** Apple inertia projection: projection = (velocity / 1000) * d / (1 - d) */
    fun projectInertia(velocityPerSec: Float, decelerationRate: Float = 0.99f): Float {
        return (velocityPerSec / 1000f) * decelerationRate / (1f - decelerationRate)
    }

    fun stiffnessForResponse(responseSec: Float): Float {
        val w = (2.0 * Math.PI) / responseSec.coerceIn(0.12f, 0.8f).toDouble()
        return (w * w).toFloat()
    }
}

/**
 * Drop-in ScrollView with smooth iOS-style elastic rubber-band stretch & spring bounce
 * at both top and bottom boundaries (including fling-into-edge bounce and mid-bounce catch!).
 * Does not alter any child visuals, colors, shapes, or layout.
 */
class SpringOverscrollScrollView(context: Context) : ScrollView(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = context.resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var isOverscrolling = false
    private var overscrollRawPx = 0f
    private var appliedStretchPx = 0f
    private var flingBounceArmed = false
    private var flingArmedAtMs = 0L
    var onOverscrollChanged: (() -> Unit)? = null

    private val stretchProp = object : FloatPropertyCompat<SpringOverscrollScrollView>(StrVault.m(1413062708, byteArrayOf(-86,-87,82,55,104,-36,-42,10,44,2,-3,-81,-123,-71,-84,87,1))) {
        override fun getValue(v: SpringOverscrollScrollView): Float = v.appliedStretchPx
        override fun setValue(v: SpringOverscrollScrollView, value: Float) {
            v.applyStretchVisual(value)
        }
    }

    private val bounceSpring = SpringAnimation(this, stretchProp, 0f).apply {
        spring = SpringForce(0f).apply {
            stiffness = 260f
            dampingRatio = 0.82f
        }
        minimumVisibleChange = 0.5f
    }

    init {
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
    }

    private fun maxScrollRangeY(): Int {
        val child = if (childCount > 0) getChildAt(0) else return 0
        val avail = height - paddingTop - paddingBottom
        return (child.height - avail).coerceAtLeast(0)
    }

    private fun applyStretchVisual(px: Float) {
        appliedStretchPx = px
        val child = if (childCount > 0) getChildAt(0) else return
        val absPx = kotlin.math.abs(px)
        if (absPx < 0.35f) {
            val changed = (appliedStretchPx != 0f || child.translationY != 0f || child.scaleY != 1f)
            appliedStretchPx = 0f
            if (child.translationY != 0f) child.translationY = 0f
            if (child.scaleY != 1f) child.scaleY = 1f
            if (changed) onOverscrollChanged?.invoke()
            return
        }
        val viewH = height.coerceAtLeast(1).toFloat()
        child.pivotX = child.width * 0.5f
        // Anchor stretch at top when pulling down, and at bottom when pulling up past end!
        child.pivotY = if (px > 0f) 0f else child.height.toFloat()
        // Smooth combination of elastic translation + subtle vertical stretch ("вытягивается")
        child.translationY = px * 0.62f
        val stretchAmt = (absPx / viewH) * 0.18f
        child.scaleY = (1f + stretchAmt).coerceAtMost(1.06f)
        onOverscrollChanged?.invoke()
    }

    override fun onDetachedFromWindow() {
        bounceSpring.cancel()
        applyStretchVisual(0f)
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (IosSpringPhysics.isReducedMotion(context)) {
            return super.onInterceptTouchEvent(ev)
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastY = ev.y
                isOverscrolling = false
                flingBounceArmed = false
                if (bounceSpring.isRunning) {
                    bounceSpring.cancel()
                    val dim = height.coerceAtLeast(400).toFloat() * 0.55f
                    overscrollRawPx = IosSpringPhysics.inverseRubberBand(appliedStretchPx, dim)
                } else {
                    overscrollRawPx = 0f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                val dx = ev.x - downX
                if (kotlin.math.abs(dy) > touchSlop && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.15f) {
                    val maxY = maxScrollRangeY()
                    val atTopPullDown = (scrollY <= 0 && dy > 0f)
                    val atBottomPullUp = (scrollY >= maxY && dy < 0f)
                    if (atTopPullDown || atBottomPullUp || kotlin.math.abs(appliedStretchPx) > 1f) {
                        isOverscrolling = true
                        lastY = ev.y
                        val dim = height.coerceAtLeast(400).toFloat() * 0.55f
                        overscrollRawPx = IosSpringPhysics.inverseRubberBand(appliedStretchPx, dim)
                        bounceSpring.cancel()
                        return true
                    }
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (IosSpringPhysics.isReducedMotion(context)) {
            return super.onTouchEvent(ev)
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastY = ev.y
                flingBounceArmed = false
                if (bounceSpring.isRunning) {
                    bounceSpring.cancel()
                    val dim = height.coerceAtLeast(400).toFloat() * 0.55f
                    overscrollRawPx = IosSpringPhysics.inverseRubberBand(appliedStretchPx, dim)
                }
                return super.onTouchEvent(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                val stepY = ev.y - lastY
                lastY = ev.y
                val maxY = maxScrollRangeY()
                val dim = height.coerceAtLeast(400).toFloat() * 0.55f

                if (isOverscrolling) {
                    val prevSign = if (overscrollRawPx > 0f) 1 else if (overscrollRawPx < 0f) -1 else 0
                    overscrollRawPx += stepY
                    val crossedZero = (prevSign > 0 && overscrollRawPx <= 0f) || (prevSign < 0 && overscrollRawPx >= 0f)
                    if (crossedZero) {
                        isOverscrolling = false
                        overscrollRawPx = 0f
                        applyStretchVisual(0f)
                        return super.onTouchEvent(ev)
                    }
                    val maxPull = (165f * density).coerceAtLeast(dim * 0.45f)
                    val rb = IosSpringPhysics.rubberBand(overscrollRawPx, dim).coerceIn(-maxPull, maxPull)
                    applyStretchVisual(rb)
                    return true
                } else {
                    val atTopPullDown = (scrollY <= 0 && stepY > 0.5f)
                    val atBottomPullUp = (scrollY >= maxY && stepY < -0.5f)
                    if (atTopPullDown || atBottomPullUp) {
                        isOverscrolling = true
                        bounceSpring.cancel()
                        overscrollRawPx = stepY
                        val maxPull = (165f * density).coerceAtLeast(dim * 0.45f)
                        val rb = IosSpringPhysics.rubberBand(overscrollRawPx, dim).coerceIn(-maxPull, maxPull)
                        applyStretchVisual(rb)
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isOverscrolling || kotlin.math.abs(appliedStretchPx) > 0.5f) {
                    val wasOverscrolling = isOverscrolling
                    isOverscrolling = false
                    overscrollRawPx = 0f
                    flingBounceArmed = false
                    bounceSpring.cancel()
                    bounceSpring.setStartVelocity(0f)
                    bounceSpring.animateToFinalPosition(0f)
                    if (wasOverscrolling) {
                        // Cancel super scroll gesture cleanly without triggering clicks
                        val cancelEv = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                        try { super.onTouchEvent(cancelEv) } finally { cancelEv.recycle() }
                        return true
                    }
                } else {
                    flingBounceArmed = true
                    flingArmedAtMs = android.os.SystemClock.uptimeMillis()
                }
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean
    ): Boolean {
        if (!isTouchEvent && flingBounceArmed && !isOverscrolling && !IosSpringPhysics.isReducedMotion(context)) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - flingArmedAtMs < 1800L) {
                val nextY = scrollY + deltaY
                val hitTop = nextY < 0 && deltaY < 0
                val hitBottom = nextY > scrollRangeY && deltaY > 0
                if (hitTop || hitBottom) {
                    flingBounceArmed = false
                    // Convert fling frame delta into smooth elastic spring impulse
                    val impactVel = (-deltaY * 54f).coerceIn(-3600f, 3600f)
                    if (kotlin.math.abs(impactVel) > 160f) {
                        bounceSpring.cancel()
                        bounceSpring.setStartVelocity(impactVel)
                        bounceSpring.animateToFinalPosition(0f)
                    }
                }
            } else {
                flingBounceArmed = false
            }
        }
        return super.overScrollBy(
            deltaX, deltaY, scrollX, scrollY,
            scrollRangeX, scrollRangeY,
            0, 0, isTouchEvent
        )
    }
}

// =========================================================================
// NEW YEAR FALLING SNOW BACKGROUND LAYER (Zero-Alloc, 3-Depth Parallax, Battery-Safe)
// =========================================================================
class NewYearSnowBgView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val count = 58
    private val fx = FloatArray(count)
    private val fy = FloatArray(count)
    private val fr = FloatArray(count)
    private val fSpeed = FloatArray(count)
    private val fSwayAmp = FloatArray(count)
    private val fSwayFreq = FloatArray(count)
    private val fPhase = FloatArray(count)
    private val fRot = FloatArray(count)
    private val fRotSpeed = FloatArray(count)
    private val fAlpha = IntArray(count)
    private val fLayer = IntArray(count)

    // Falling & rotating cozy holiday treats (pretzels, gingerbread cookies, candy canes!)
    private val treatCount = 14
    private val trX = FloatArray(treatCount)
    private val trY = FloatArray(treatCount)
    private val trSize = FloatArray(treatCount)
    private val trSpeed = FloatArray(treatCount)
    private val trSwayAmp = FloatArray(treatCount)
    private val trSwayFreq = FloatArray(treatCount)
    private val trPhase = FloatArray(treatCount)
    private val trRot = FloatArray(treatCount)
    private val trRotSpeed = FloatArray(treatCount)
    private val trKind = IntArray(treatCount) // 0 = pretzel, 1 = cookie, 2 = candy cane

    private val starCount = 14
    private val starX = FloatArray(starCount)
    private val starY = FloatArray(starCount)
    private val starR = FloatArray(starCount)
    private val starPhase = FloatArray(starCount)
    private val starFreq = FloatArray(starCount)

    private val sessionSeed = ((System.nanoTime() xor (System.currentTimeMillis() shl 13)) and 0x7FFFFFFF).toInt()
    private var bgMode: String = StrVault.k(143665993, 2062389082, byteArrayOf(56,8,-3,-125,-14,-72,59,83,121,-94,-61))

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 0.85f * density
    }
    private val drawMat = Matrix()
    private var elapsedSec = 0f
    private var lastFrameNs = 0L
    private var pausedByUser = false
    private var released = false
    private var loopScheduled = false
    private var snowTickCounter = 0
    var onVisualFrameTick: (() -> Unit)? = null

    private val frameTickRunnable = object : Runnable {
        override fun run() {
            loopScheduled = false
            if (released || pausedByUser || bgMode == StrVault.m(2146476889, byteArrayOf(113,-2,-40)) || !isAttachedToWindow) return
            val now = System.nanoTime()
            if (lastFrameNs == 0L) lastFrameNs = now
            val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.01f, 0.065f)
            lastFrameNs = now
            elapsedSec += dt

            val baseFlakes = if (bgMode == StrVault.m(153664672, byteArrayOf(21,22,14,-10,33,111,-47,-125,-54,93,-64,14))) 26 else count
            val activeFlakes = AutoGraphicsProfile.snowFlakeLimit(baseFlakes)
            for (i in 0 until activeFlakes) {
                var ny = fy[i] + fSpeed[i] * dt
                var nx = fx[i] + (0.010f + fLayer[i] * 0.005f) * dt
                fRot[i] += fRotSpeed[i] * dt
                if (ny > 1.04f) {
                    ny = -0.05f
                    nx = rand01(sessionSeed + i * 97 + (elapsedSec * 19f).toInt())
                }
                if (nx > 1.08f) nx -= 1.16f
                fy[i] = ny
                fx[i] = nx
            }
            if (bgMode == StrVault.k(1976676852, 802374625, byteArrayOf(-79,-54,106,-88,111,-38,76,93,-54,10,-72)) || bgMode == StrVault.x(54573, byteArrayOf(-83,75,-98,122,89,-14), byteArrayOf(72,57,-79,-7,88,19))) {
                val activeTreats = AutoGraphicsProfile.snowTreatLimit(treatCount)
                for (k in 0 until activeTreats) {
                    var ty = trY[k] + trSpeed[k] * dt
                    var tx = trX[k] + 0.007f * dt
                    trRot[k] += trRotSpeed[k] * dt
                    if (ty > 1.08f) {
                        ty = -0.08f
                        tx = 0.06f + rand01(sessionSeed + k * 131 + (elapsedSec * 23f).toInt()) * 0.88f
                    }
                    if (tx > 1.08f) tx -= 1.16f
                    trY[k] = ty
                    trX[k] = tx
                }
            }
            invalidate()
            snowTickCounter++
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (snowTickCounter and 1) == 0 && !GleamSyncEngine.isScrollingNow()) {
                onVisualFrameTick?.invoke()
            }
            scheduleNextFrame()
        }
    }

    init {
        isClickable = false
        isFocusable = false
        NewYearSpriteAtlas.ensure(density)
        initParticles()
    }

    fun setBackgroundMode(modeId: String) {
        bgMode = when (modeId) {
            StrVault.m(281910576, byteArrayOf(35,-93,-22)), StrVault.k(630520459, 439010230, byteArrayOf(-111,113,-72,9,-36,73,100,28)), StrVault.x(33185, byteArrayOf(-63,-71,-59,-101,-88,90), byteArrayOf(-100,63,-74,124,-27,105)), StrVault.m(1091114511, byteArrayOf(111,-56,-104,108,112,67,-68,-78,64,-104,-90)) -> modeId
            else -> StrVault.k(1777456191, 1932893421, byteArrayOf(72,117,-8,69,8,31,31,68,-125,-127,44))
        }
        if (bgMode == StrVault.m(1164977100, byteArrayOf(-60,-14,9))) {
            visibility = GONE
            stopLoop()
        } else {
            visibility = VISIBLE
            lastFrameNs = System.nanoTime()
            invalidate()
            scheduleNextFrame()
        }
    }

    private fun rand01(seed: Int): Float {
        var x = seed xor 0x517CC1B7
        x = (x xor (x ushr 15)) * 0x85EBCA6B.toInt()
        x = (x xor (x ushr 13)) * 0xC2B2AE35.toInt()
        x = x xor (x ushr 16)
        return ((x and 0xFFFF) / 65535f)
    }

    private fun initParticles() {
        for (i in 0 until count) {
            val r1 = rand01(sessionSeed + i * 17 + 3)
            val r2 = rand01(sessionSeed + i * 29 + 11)
            val r3 = rand01(sessionSeed + i * 43 + 23)
            val r4 = rand01(sessionSeed + i * 61 + 37)
            val layer = when {
                i < 28 -> 0 // Tiny snow dust dot
                i < 46 -> 1 // Mid crystal snowflake sprite
                else -> 2   // Large detailed crystal snowflake sprite
            }
            fLayer[i] = layer
            fx[i] = r1
            fy[i] = r2
            fr[i] = when (layer) {
                0 -> (1.2f + r3 * 0.8f) * density
                1 -> (10f + r3 * 5f) * density
                else -> (16f + r3 * 7f) * density
            }
            fSpeed[i] = when (layer) {
                0 -> 0.036f + r4 * 0.024f
                1 -> 0.062f + r4 * 0.030f
                else -> 0.090f + r4 * 0.038f
            }
            fSwayAmp[i] = when (layer) {
                0 -> (6f + r3 * 7f) * density
                1 -> (11f + r4 * 12f) * density
                else -> (16f + r3 * 16f) * density
            }
            fSwayFreq[i] = 0.75f + r4 * 1.05f
            fPhase[i] = r3 * (Math.PI.toFloat() * 2f)
            fRot[i] = r4 * 360f
            fRotSpeed[i] = (if ((i and 1) == 0) 1f else -1f) * (14f + r3 * 24f)
            fAlpha[i] = when (layer) {
                0 -> (95 + (r4 * 55f).toInt()).coerceIn(85, 155)
                1 -> (135 + (r4 * 55f).toInt()).coerceIn(125, 195)
                else -> (165 + (r4 * 55f).toInt()).coerceIn(155, 225)
            }
        }
        // Initialize 14 gently falling & spinning pretzels, gingerbread cookies & candy canes!
        for (k in 0 until treatCount) {
            val r1 = rand01(sessionSeed + k * 37 + 401)
            val r2 = rand01(sessionSeed + k * 53 + 419)
            val r3 = rand01(sessionSeed + k * 71 + 433)
            val r4 = rand01(sessionSeed + k * 83 + 449)
            trX[k] = 0.06f + r1 * 0.88f
            trY[k] = r2
            trSize[k] = (22f + r3 * 13f) * density
            trSpeed[k] = 0.032f + r4 * 0.028f
            trSwayAmp[k] = (10f + r3 * 12f) * density
            trSwayFreq[k] = 0.55f + r4 * 0.70f
            trPhase[k] = r1 * (Math.PI.toFloat() * 2f)
            trRot[k] = -35f + r4 * 70f
            trRotSpeed[k] = (if ((k and 1) == 0) 1f else -1f) * (10f + r3 * 18f)
            trKind[k] = if (k % 4 == 0 || k % 4 == 1) 0 else if (k % 4 == 2) 1 else 2 // Extra pretzels!
        }
        for (j in 0 until starCount) {
            starX[j] = 0.05f + rand01(sessionSeed + j * 73 + 501) * 0.90f
            starY[j] = 0.04f + rand01(sessionSeed + j * 89 + 613) * 0.80f
            starR[j] = (2.0f + rand01(sessionSeed + j * 101 + 709) * 2.2f) * density
            starPhase[j] = rand01(sessionSeed + j * 113 + 811) * (Math.PI.toFloat() * 2f)
            starFreq[j] = 1.1f + rand01(sessionSeed + j * 127 + 907) * 1.4f
        }
    }

    private fun scheduleNextFrame() {
        if (released || pausedByUser || bgMode == StrVault.m(1353530287, byteArrayOf(-110,-86,-79)) || loopScheduled || !isAttachedToWindow) return
        loopScheduled = true
        // Auto-adapted hardware-paced sprite loop (ECO 20fps / BALANCED 28fps / ULTRA 42fps)
        postOnAnimationDelayed(frameTickRunnable, AutoGraphicsProfile.snowFrameDelayMs())
    }

    private fun stopLoop() {
        removeCallbacks(frameTickRunnable)
        loopScheduled = false
    }

    fun pause() {
        pausedByUser = true
        stopLoop()
    }

    fun resume() {
        if (released) return
        pausedByUser = false
        lastFrameNs = System.nanoTime()
        scheduleNextFrame()
    }

    fun release() {
        released = true
        stopLoop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!pausedByUser && !released && bgMode != StrVault.k(2073346336, 336498022, byteArrayOf(-102,69,-22))) {
            lastFrameNs = System.nanoTime()
            scheduleNextFrame()
        }
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && !pausedByUser && !released && bgMode != StrVault.m(1903122503, byteArrayOf(126,-114,-53)) && isAttachedToWindow) {
            lastFrameNs = System.nanoTime()
            scheduleNextFrame()
        } else {
            stopLoop()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (bgMode == StrVault.m(2083890851, byteArrayOf(-107,42,86))) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        NewYearSpriteAtlas.ensure(density)

        // 1. Falling & swaying holiday treats (pretzels, gingerbread cookies, candy canes) in background!
        if (bgMode == StrVault.k(1361878481, 1764859922, byteArrayOf(4,-72,68,-52,5,-86,47,-82,-35,26,80)) || bgMode == StrVault.x(32469, byteArrayOf(4,23,0,125,-11,-40), byteArrayOf(71,-22,-113,-68,-71,119))) {
            val baseTreatAlpha = if (bgMode == StrVault.m(1880096537, byteArrayOf(-74,16,65,-125,69,96,113,16,-85,-7,9,11))) 122 else 94
            for (k in 0 until treatCount) {
                val sprite = when (trKind[k]) {
                    0 -> NewYearSpriteAtlas.pretzelBmp
                    1 -> NewYearSpriteAtlas.cookieBmp
                    else -> NewYearSpriteAtlas.candyCaneBmp
                } ?: continue
                if (sprite.isRecycled) continue
                val sway = sin((elapsedSec * trSwayFreq[k] + trPhase[k]).toDouble()).toFloat() * trSwayAmp[k]
                val cx = trX[k] * w + sway
                val cy = trY[k] * h
                val bottomFade = if (trY[k] > 0.86f) ((1.04f - trY[k]) / 0.18f).coerceIn(0f, 1f) else 1f
                val a = (baseTreatAlpha * bottomFade).toInt()
                if (a <= 6) continue
                bmpPaint.alpha = a
                val sc = trSize[k] / sprite.width.coerceAtLeast(1).toFloat()
                drawMat.reset()
                drawMat.postTranslate(-sprite.width * 0.5f, -sprite.height * 0.5f)
                drawMat.postScale(sc, sc)
                drawMat.postRotate(trRot[k])
                drawMat.postTranslate(cx, cy)
                canvas.drawBitmap(sprite, drawMat, bmpPaint)
            }
        }

        // 2. Soft twinkling background stars
        for (j in 0 until starCount) {
            val tw = 0.28f + 0.72f * (0.5f + 0.5f * sin((elapsedSec * starFreq[j] + starPhase[j]).toDouble()).toFloat())
            val sx = starX[j] * w
            val sy = starY[j] * h
            val sr = starR[j] * (0.75f + 0.25f * tw)
            val sa = (tw * 125f).toInt().coerceIn(20, 135)
            starPaint.color = Color.argb(sa, 255, 232, 165)
            canvas.drawLine(sx - sr, sy, sx + sr, sy, starPaint)
            canvas.drawLine(sx, sy - sr, sx, sy + sr, starPaint)
        }

        // 3. Hardware-accelerated falling snowflake sprites (1 drawBitmap per flake -> zero lag!)
        val activeFlakes = if (bgMode == StrVault.k(1473667984, 1007020797, byteArrayOf(100,120,-103,-85,-55,11,116,17,89,-13,32,-124))) 26 else count
        val sSimple = NewYearSpriteAtlas.flakeSimple
        val sDetail = NewYearSpriteAtlas.flakeDetailed
        for (i in 0 until activeFlakes) {
            val sway = sin((elapsedSec * fSwayFreq[i] + fPhase[i]).toDouble()).toFloat() * fSwayAmp[i]
            val cx = fx[i] * w + sway
            val cy = fy[i] * h
            val bottomFade = if (fy[i] > 0.86f) ((1.02f - fy[i]) / 0.16f).coerceIn(0f, 1f) else 1f
            val a = (fAlpha[i] * bottomFade).toInt()
            if (a <= 6) continue

            if (fLayer[i] == 0) {
                corePaint.color = Color.argb(a, 240, 248, 255)
                canvas.drawCircle(cx, cy, fr[i], corePaint)
            } else {
                val sprite = if (fLayer[i] == 2) sDetail else sSimple
                if (sprite == null || sprite.isRecycled) continue
                bmpPaint.alpha = a
                val sc = fr[i] / sprite.width.coerceAtLeast(1).toFloat()
                drawMat.reset()
                drawMat.postTranslate(-sprite.width * 0.5f, -sprite.height * 0.5f)
                drawMat.postScale(sc, sc)
                drawMat.postRotate(fRot[i])
                drawMat.postTranslate(cx, cy)
                canvas.drawBitmap(sprite, drawMat, bmpPaint)
            }
        }
    }
}

