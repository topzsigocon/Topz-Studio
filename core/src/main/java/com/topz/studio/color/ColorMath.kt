package com.topz.studio.color

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Colour conversions and helpers on ARGB ints (0xAARRGGBB). Pure maths: no Android classes. */
object ColorMath {
    fun r(c: Int) = (c shr 16) and 255
    fun g(c: Int) = (c shr 8) and 255
    fun b(c: Int) = c and 255
    fun a(c: Int) = (c ushr 24) and 255
    fun rgb(r: Int, g: Int, b: Int, a: Int = 255): Int =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    // ---- HSV (h 0..360, s and v 0..1) ----
    fun toHsv(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf)); val d = mx - mn
        val h = hue(rf, gf, bf, mx, d)
        return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
    }

    fun fromHsv(h: Float, s: Float, v: Float, alpha: Int = 255): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val ss = s.coerceIn(0f, 1f); val vv = v.coerceIn(0f, 1f)
        val i = hh.toInt(); val f = hh - i
        val p = vv * (1 - ss); val q = vv * (1 - ss * f); val t = vv * (1 - ss * (1 - f))
        val (rf, gf, bf) = when (i % 6) { 0 -> Triple(vv, t, p); 1 -> Triple(q, vv, p); 2 -> Triple(p, vv, t); 3 -> Triple(p, q, vv); 4 -> Triple(t, p, vv); else -> Triple(vv, p, q) }
        return rgb((rf * 255f).roundToInt(), (gf * 255f).roundToInt(), (bf * 255f).roundToInt(), alpha)
    }

    // ---- HSL (h 0..360, s and l 0..1) ----
    fun toHsl(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf)); val d = mx - mn
        val l = (mx + mn) / 2f
        val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
        return floatArrayOf(hue(rf, gf, bf, mx, d), s.coerceIn(0f, 1f), l)
    }

    fun fromHsl(h: Float, s: Float, l: Float, alpha: Int = 255): Int {
        val ss = s.coerceIn(0f, 1f); val ll = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * ll - 1f)) * ss
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val x = c * (1f - abs(hh % 2f - 1f)); val m = ll - c / 2f
        val (rf, gf, bf) = when (hh.toInt() % 6) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        return rgb(((rf + m) * 255f).roundToInt(), ((gf + m) * 255f).roundToInt(), ((bf + m) * 255f).roundToInt(), alpha)
    }

    private fun hue(rf: Float, gf: Float, bf: Float, mx: Float, d: Float): Float {
        if (d == 0f) return 0f
        val h = when (mx) { rf -> ((gf - bf) / d) % 6f; gf -> (bf - rf) / d + 2f; else -> (rf - gf) / d + 4f } * 60f
        return if (h < 0f) h + 360f else h
    }

    // ---- CMYK (each 0..1). A simple formula, not a printer profile: print colours will differ. ----
    fun toCmyk(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val k = 1f - max(rf, max(gf, bf))
        if (k >= 1f) return floatArrayOf(0f, 0f, 0f, 1f)
        return floatArrayOf((1f - rf - k) / (1f - k), (1f - gf - k) / (1f - k), (1f - bf - k) / (1f - k), k)
    }

    fun fromCmyk(c: Float, m: Float, y: Float, k: Float, alpha: Int = 255): Int {
        val kk = 1f - k.coerceIn(0f, 1f)
        return rgb((255f * (1f - c.coerceIn(0f, 1f)) * kk).roundToInt(), (255f * (1f - m.coerceIn(0f, 1f)) * kk).roundToInt(), (255f * (1f - y.coerceIn(0f, 1f)) * kk).roundToInt(), alpha)
    }

    // ---- HEX ----
    /** "#RRGGBB", or "#RRGGBBAA" when [withAlpha]. */
    fun toHex(c: Int, withAlpha: Boolean = false): String =
        "#%02X%02X%02X".format(r(c), g(c), b(c)) + (if (withAlpha) "%02X".format(a(c)) else "")

    /** Accepts RGB, RRGGBB and RRGGBBAA (CSS order) with or without "#"; null when not a colour. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        if (t.isEmpty() || !t.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return when (t.length) {
            3 -> rgb(t[0].digitToInt(16) * 17, t[1].digitToInt(16) * 17, t[2].digitToInt(16) * 17)
            6 -> rgb(t.substring(0, 2).toInt(16), t.substring(2, 4).toInt(16), t.substring(4, 6).toInt(16))
            8 -> rgb(t.substring(0, 2).toInt(16), t.substring(2, 4).toInt(16), t.substring(4, 6).toInt(16), t.substring(6, 8).toInt(16))
            else -> null
        }
    }

    // ---- harmony and variations ----
    enum class Harmony(val label: String, val offsets: List<Float>) {
        COMPLEMENTARY("Complementary", listOf(0f, 180f)),
        ANALOGOUS("Analogous", listOf(-30f, 0f, 30f)),
        TRIADIC("Triadic", listOf(0f, 120f, 240f)),
        SPLIT("Split complementary", listOf(0f, 150f, 210f)),
        TETRADIC("Square", listOf(0f, 90f, 180f, 270f))
    }

    /** The base colour turned around the hue wheel (same saturation, value and alpha). */
    fun harmony(c: Int, kind: Harmony): List<Int> {
        val hsv = toHsv(c)
        return kind.offsets.map { if (it == 0f) c else fromHsv(hsv[0] + it, hsv[1], hsv[2], a(c)) }
    }

    /** [n] steps of the same hue and saturation from dark to light (includes the base colour's own lightness position approximately). */
    fun monochrome(c: Int, n: Int): List<Int> {
        val hsl = toHsl(c); val k = max(n, 2)
        return List(k) { i -> fromHsl(hsl[0], hsl[1], 0.1f + 0.8f * i / (k - 1), a(c)) }
    }

    /** Mix with white: step 0 is the colour, the last step is white. */
    fun tints(c: Int, n: Int): List<Int> = blend(c, rgb(255, 255, 255, a(c)), n)

    /** Mix with black: step 0 is the colour, the last step is black. */
    fun shades(c: Int, n: Int): List<Int> = blend(c, rgb(0, 0, 0, a(c)), n)

    /** [n] colours from [c1] to [c2] including both ends (straight mix of the channels). */
    fun blend(c1: Int, c2: Int, n: Int): List<Int> {
        val k = max(n, 2)
        return List(k) { i ->
            val t = i / (k - 1f)
            rgb(lerp(r(c1), r(c2), t), lerp(g(c1), g(c2), t), lerp(b(c1), b(c2), t), lerp(a(c1), a(c2), t))
        }
    }

    private fun lerp(x: Int, y: Int, t: Float) = (x + (y - x) * t).roundToInt()

    // ---- standard colour grid ----
    /**
     * Rows of ready colours: greys, then light, pure, medium and dark versions of 12 hues (every 30 degrees).
     * Every row has 12 colours, so it shows as a tidy grid.
     */
    fun standardGrid(): List<List<Int>> {
        val greys = List(12) { i -> val v = 255 - (i * 255f / 11f).roundToInt(); rgb(v, v, v) }
        fun row(s: Float, v: Float) = List(12) { i -> fromHsv(i * 30f, s, v) }
        return listOf(greys, row(0.3f, 1f), row(0.6f, 1f), row(1f, 1f), row(1f, 0.75f), row(1f, 0.5f), row(0.6f, 0.35f))
    }

    // ---- contrast (WCAG) ----
    fun luminance(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(r(c)) + 0.7152 * ch(g(c)) + 0.0722 * ch(b(c))
    }

    /** 1 (same) … 21 (black on white). */
    fun contrast(c1: Int, c2: Int): Double {
        val l1 = luminance(c1); val l2 = luminance(c2)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    /** Black or white, whichever reads better on [bg]. */
    fun readableOn(bg: Int): Int = if (contrast(bg, 0xFF000000.toInt()) >= contrast(bg, 0xFFFFFFFF.toInt())) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
}
