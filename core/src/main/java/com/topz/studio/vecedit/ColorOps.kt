package com.topz.studio.vecedit

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Colour maths for Recolor and global colours (ARGB ints, alpha is always kept). Pure, so it is tested on the JVM. */
object ColorOps {
    /** [hue 0..360, saturation 0..1, value 0..1] */
    fun hsv(c: Int): FloatArray {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when {
            d < 1e-6f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return floatArrayOf(if (h < 0f) h + 360f else h, if (mx < 1e-6f) 0f else d / mx, mx)
    }

    fun fromHsv(h: Float, s: Float, v: Float, alpha: Int): Int {
        val hh = ((h % 360f) + 360f) % 360f; val ss = s.coerceIn(0f, 1f); val vv = v.coerceIn(0f, 1f)
        val c = vv * ss; val x = c * (1f - abs((hh / 60f) % 2f - 1f)); val m = vv - c
        val (r, g, b) = when ((hh / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** Shift hue by [dh] degrees and add [ds] to saturation and [dv] to brightness (both -1..1). */
    fun shift(c: Int, dh: Float, ds: Float, dv: Float): Int {
        val a = c ushr 24; val p = hsv(c)
        return fromHsv(p[0] + dh, p[1] + ds, p[2] + dv, a)
    }

    fun gray(c: Int): Int {
        val a = c ushr 24; val y = (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (y shl 16) or (y shl 8) or y
    }

    fun invert(c: Int): Int = (c and 0xFF000000.toInt()) or (c.inv() and 0xFFFFFF)

    /** The most used colours first, at most [max] of them. */
    fun distinct(colors: List<Int>, max: Int): List<Int> {
        val count = LinkedHashMap<Int, Int>(); for (c in colors) count[c] = (count[c] ?: 0) + 1
        return count.entries.sortedByDescending { it.value }.take(max).map { it.key }
    }

    /**
     * A global colour [id] changed from [old] to [new]. For one colour slot of an object (its value and the swatch it was tied to):
     * if it is tied to this swatch and still has the old colour it follows the change; if it was recoloured since, the tie is dropped.
     */
    fun retarget(value: Int?, ref: Int, id: Int, old: Int, new: Int): Pair<Int?, Int> {
        if (ref != id) return value to ref
        return if (value == old) new to ref else value to 0
    }
}
