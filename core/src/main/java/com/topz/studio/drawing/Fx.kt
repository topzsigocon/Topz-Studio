package com.topz.studio.drawing

import com.topz.studio.vecedit.ColorOps
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** One live (non-destructive) adjustment on a layer: [type] is an [Fx] type id, [p] its parameters, [on] switches it off without losing it. */
data class FxSpec(val type: Int, val p: List<Int>, val on: Boolean = true) {
    fun encode() = "$type|${p.joinToString(",")}|${if (on) 1 else 0}"
    companion object {
        /** Reads [encode] output. Unknown types give null; missing or out-of-range parameters are replaced by defaults / clamped. */
        fun decode(s: String): FxSpec? {
            val parts = s.split('|'); if (parts.size < 2) return null
            val t = parts[0].trim().toIntOrNull() ?: return null
            val defs = Fx.params(t) ?: return null
            val raw = if (parts[1].isBlank()) emptyList() else parts[1].split(',').map { it.trim().toIntOrNull() }
            val p = defs.indices.map { i -> (raw.getOrNull(i) ?: defs[i].def).coerceIn(defs[i].lo, defs[i].hi) }
            return FxSpec(t, p, parts.getOrNull(2)?.trim() != "0")
        }
    }
}

class FxParam(val name: String, val lo: Int, val hi: Int, val def: Int)

/** Live layer adjustments on plain ARGB ints (not premultiplied). Alpha is never changed. Pure Kotlin, tested on the JVM. */
object Fx {
    const val BRIGHT_CONTRAST = 0; const val LEVELS = 1; const val HUE_SAT = 2; const val INVERT = 3; const val GRAYSCALE = 4
    const val SEPIA = 5; const val POSTERIZE = 6; const val THRESHOLD = 7; const val TEMPERATURE = 8; const val VIBRANCE = 9
    val TYPES = intArrayOf(BRIGHT_CONTRAST, LEVELS, HUE_SAT, VIBRANCE, TEMPERATURE, GRAYSCALE, SEPIA, POSTERIZE, THRESHOLD, INVERT)

    fun name(t: Int) = when (t) {
        BRIGHT_CONTRAST -> "Brightness / Contrast"; LEVELS -> "Levels"; HUE_SAT -> "Hue / Saturation"; INVERT -> "Invert"
        GRAYSCALE -> "Black & white"; SEPIA -> "Sepia"; POSTERIZE -> "Posterize"; THRESHOLD -> "Threshold"
        TEMPERATURE -> "Warm / Cool"; VIBRANCE -> "Vibrance"; else -> "?"
    }

    fun params(t: Int): List<FxParam>? = when (t) {
        BRIGHT_CONTRAST -> listOf(FxParam("Brightness", -100, 100, 0), FxParam("Contrast", -100, 100, 0))
        LEVELS -> listOf(FxParam("Black", 0, 254, 0), FxParam("White", 1, 255, 255), FxParam("Gamma %", 10, 500, 100))
        HUE_SAT -> listOf(FxParam("Hue", -180, 180, 0), FxParam("Saturation", -100, 100, 0), FxParam("Brightness", -100, 100, 0))
        INVERT -> emptyList()
        GRAYSCALE -> listOf(FxParam("Amount %", 0, 100, 100))
        SEPIA -> listOf(FxParam("Amount %", 0, 100, 100))
        POSTERIZE -> listOf(FxParam("Levels", 2, 16, 5))
        THRESHOLD -> listOf(FxParam("Level", 0, 255, 128))
        TEMPERATURE -> listOf(FxParam("Warm (+) / Cool (-)", -100, 100, 0))
        VIBRANCE -> listOf(FxParam("Vibrance", -100, 100, 0))
        else -> null
    }

    fun default(t: Int): FxSpec = FxSpec(t, params(t)!!.map { it.def })

    /** "Brightness / Contrast  (10, -5)" */
    fun label(s: FxSpec) = (if (s.on) "" else "(off) ") + name(s.type) + if (s.p.isEmpty()) "" else "  (" + s.p.joinToString(", ") + ")"

    private fun ch(v: Float) = v.roundToInt().coerceIn(0, 255)
    private fun rgb(c: Int, r: Float, g: Float, b: Float) = (c and 0xFF000000.toInt()) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    private fun lut(c: Int, l: IntArray) = (c and 0xFF000000.toInt()) or (l[(c shr 16) and 255] shl 16) or (l[(c shr 8) and 255] shl 8) or l[c and 255]
    private fun luma(c: Int) = 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)

    /** The pixel function of one adjustment (the identity when it is off). */
    fun map(s: FxSpec): (Int) -> Int {
        if (!s.on) return { it }
        val p = s.p
        return when (s.type) {
            BRIGHT_CONTRAST -> {
                val cc = p[1] * 2.55f; val f = (259f * (cc + 255f)) / (255f * (259f - cc)); val bb = p[0] * 2.55f
                val l = IntArray(256) { (f * (it - 128) + 128f + bb).roundToInt().coerceIn(0, 255) }
                ({ c -> lut(c, l) })
            }
            LEVELS -> {
                val bl = p[0].coerceIn(0, 254); val wh = p[1].coerceIn(bl + 1, 255); val g = 1f / (p[2] / 100f)
                val l = IntArray(256) { (((it - bl).toFloat() / (wh - bl)).coerceIn(0f, 1f).pow(g) * 255f).roundToInt().coerceIn(0, 255) }
                ({ c -> lut(c, l) })
            }
            HUE_SAT -> ({ c -> if (p[0] == 0 && p[1] == 0 && p[2] == 0) c else ColorOps.shift(c, p[0].toFloat(), p[1] / 100f, p[2] / 100f) })
            INVERT -> ({ c -> (c and 0xFF000000.toInt()) or (c.inv() and 0xFFFFFF) })
            GRAYSCALE -> { val a = p[0] / 100f; ({ c -> val y = luma(c); rgb(c, mixf(r(c), y, a), mixf(g(c), y, a), mixf(b(c), y, a)) }) }
            SEPIA -> { val a = p[0] / 100f; ({ c ->
                val rr = r(c).toFloat(); val gg = g(c).toFloat(); val bb = b(c).toFloat()
                rgb(c, mixf(rr, 0.393f * rr + 0.769f * gg + 0.189f * bb, a), mixf(gg, 0.349f * rr + 0.686f * gg + 0.168f * bb, a), mixf(bb, 0.272f * rr + 0.534f * gg + 0.131f * bb, a)) }) }
            POSTERIZE -> { val n = p[0] - 1; val l = IntArray(256) { ((it / 255f * n).roundToInt() * 255f / n).roundToInt().coerceIn(0, 255) }; ({ c -> lut(c, l) }) }
            THRESHOLD -> ({ c -> val v = if (luma(c) >= p[0]) 255f else 0f; rgb(c, v, v, v) })
            TEMPERATURE -> { val d = p[0] * 0.4f; ({ c -> rgb(c, r(c) + d, g(c) + d * 0.1f, b(c) - d) }) }
            VIBRANCE -> { val a = p[0] / 100f; ({ c ->
                val rr = r(c).toFloat(); val gg = g(c).toFloat(); val bb = b(c).toFloat()
                val mx = max(rr, max(gg, bb)); val mn = min(rr, min(gg, bb)); val sat = if (mx <= 0f) 0f else (mx - mn) / mx
                val f = 1f + a * (1f - sat); val y = luma(c)
                rgb(c, y + (rr - y) * f, y + (gg - y) * f, y + (bb - y) * f) }) }
            else -> ({ it })
        }
    }
    private fun r(c: Int) = (c shr 16) and 255
    private fun g(c: Int) = (c shr 8) and 255
    private fun b(c: Int) = c and 255
    private fun mixf(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun mixf(a: Int, b: Float, t: Float) = a + (b - a) * t

    /** Runs the whole stack, in order, over [px] in place (pixels with alpha 0 are left alone). */
    fun apply(stack: List<FxSpec>, px: IntArray, from: Int = 0, to: Int = px.size) {
        val maps = stack.filter { it.on }.map { map(it) }
        if (maps.isEmpty()) return
        for (i in from until to) {
            var c = px[i]; if ((c ushr 24) == 0) continue
            for (m in maps) c = m(c)
            px[i] = c
        }
    }

    fun active(stack: List<FxSpec>) = stack.any { it.on }
}
