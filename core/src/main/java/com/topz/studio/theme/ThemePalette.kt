package com.topz.studio.theme

import kotlin.math.pow

/** Colour tokens of one appearance (all ARGB ints). Pure data, no Android classes, so it can be tested on a JVM. */
class Palette(
    val bg: Int, val bar: Int, val barAlt: Int, val panel: Int, val chip: Int,
    val text: Int, val textMuted: Int, val accentText: Int, val accent: Int, val onAccent: Int,
    val backdrop: Int, val canvasBg: Int, val floatBg: Int, val floatStroke: Int,
    val overlay: Int, val overlay2: Int, val outline: Int, val icon: Int, val iconAccent: Int, val hint: Int,
    val rulerBg: Int, val rulerCorner: Int, val rulerInk: Int
)

object ThemePalette {
    enum class Mode(val key: String, val label: String) {
        DAY("day", "Day"), NIGHT("night", "Night"), SYSTEM("system", "Follow system");
        companion object { fun fromKey(k: String?): Mode = values().firstOrNull { it.key == k } ?: DAY }
    }

    /** Night: the original dark blue / black / gold scheme. */
    val NIGHT = Palette(
        bg = 0xFF080A0F.toInt(), bar = 0xFF071629.toInt(), barAlt = 0xFF0B192C.toInt(), panel = 0xFF171B24.toInt(), chip = 0xFF343A46.toInt(),
        text = 0xFFF5F5F5.toInt(), textMuted = 0xFFB8C0CC.toInt(), accentText = 0xFFE5B94C.toInt(), accent = 0xFFD4AF37.toInt(), onAccent = 0xFF0B192C.toInt(),
        backdrop = 0xFF080A0F.toInt(), canvasBg = 0xFF1B1D21.toInt(), floatBg = 0xF51F2329.toInt(), floatStroke = 0x66E5B94C,
        overlay = 0x22FFFFFF, overlay2 = 0x33FFFFFF, outline = 0x44FFFFFF, icon = 0xFFEAEFF5.toInt(), iconAccent = 0x66E5B94C, hint = 0xFF8A93A0.toInt(),
        rulerBg = 0xF2262A30.toInt(), rulerCorner = 0xFF1A1D21.toInt(), rulerInk = 0xFFB8C0CC.toInt()
    )

    /** Day: white and warm off-white surfaces; the gold stays visible (deeper gold for text and lines, bright gold for fills). */
    val DAY = Palette(
        bg = 0xFFECE9E1.toInt(), bar = 0xFFFFFFFF.toInt(), barAlt = 0xFFFAF8F3.toInt(), panel = 0xFFF6F3EC.toInt(), chip = 0xFFE7E2D6.toInt(),
        text = 0xFF1B2330.toInt(), textMuted = 0xFF515968.toInt(), accentText = 0xFF7A5700.toInt(), accent = 0xFFD4AF37.toInt(), onAccent = 0xFF0B192C.toInt(),
        backdrop = 0xFFC9CCD1.toInt(), canvasBg = 0xFFC9CCD1.toInt(), floatBg = 0xF5FFFFFF.toInt(), floatStroke = 0xAAB8902A.toInt(),
        overlay = 0x14000000, overlay2 = 0x22000000, outline = 0x33000000, icon = 0xFF1B2330.toInt(), iconAccent = 0x66B8902A, hint = 0xFF6F7580.toInt(),
        rulerBg = 0xF2F1EEE8.toInt(), rulerCorner = 0xFFE3DFD5.toInt(), rulerInk = 0xFF515968.toInt()
    )

    fun pick(night: Boolean) = if (night) NIGHT else DAY

    private fun lin(c: Int): Double { val v = c / 255.0; return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
    fun luminance(argb: Int): Double =
        0.2126 * lin((argb shr 16) and 0xFF) + 0.7152 * lin((argb shr 8) and 0xFF) + 0.0722 * lin(argb and 0xFF)

    /** WCAG contrast ratio of two colours (alpha ignored). */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Every pairing the UI really uses, with the minimum contrast it must reach. Returns the failures as text. */
    fun audit(p: Palette): List<String> {
        val out = ArrayList<String>()
        fun need(name: String, fg: Int, bg: Int, min: Double) {
            val c = contrast(fg, bg); if (c < min) out.add("$name %.2f < %.1f".format(c, min))
        }
        for ((n, s) in listOf("bg" to p.bg, "bar" to p.bar, "barAlt" to p.barAlt, "panel" to p.panel, "chip" to p.chip)) {
            need("text on $n", p.text, s, 4.5)
            need("accentText on $n", p.accentText, s, 4.5)
        }
        for ((n, s) in listOf("bg" to p.bg, "bar" to p.bar, "panel" to p.panel)) need("textMuted on $n", p.textMuted, s, 4.5)
        need("onAccent on accent", p.onAccent, p.accent, 4.5)
        need("icon on bar", p.icon, p.bar, 4.5)
        need("hint on panel", p.hint, p.panel, 3.0)
        need("rulerInk on rulerBg", p.rulerInk, p.rulerBg or 0xFF000000.toInt(), 4.5)
        // the accent colour itself must stay visible as a line / fill against the bars and the backdrop (non-text: 1.8)
        need("accent on bar", p.accent, p.bar, 1.8)
        need("accent on panel", p.accent, p.panel, 1.8)
        return out
    }
}
