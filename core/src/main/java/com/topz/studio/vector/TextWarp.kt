package com.topz.studio.vector

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Live text warps (bend the text without turning it into curves). A warp maps every point of the text's outline;
 * the box (l, t, w, h) is the frame of the text, [amt] runs from -1 to 1. Pure maths, unit tested on a JVM.
 */
object TextWarp {
    const val NONE = 0; const val ARC = 1; const val CIRCLE = 2; const val ARCH = 3; const val BULGE = 4
    const val WAVE = 5; const val FLAG = 6; const val RISE = 7; const val SQUEEZE = 8; const val FISHEYE = 9
    val NAMES = listOf("None", "Arc", "Circle", "Arch", "Bulge", "Wave", "Flag", "Rise", "Squeeze", "Fisheye")

    /** Writes the warped position of (x, y) into out[0], out[1]. */
    fun map(type: Int, amt: Float, x: Float, y: Float, l: Float, t: Float, w: Float, h: Float, out: FloatArray) {
        val a = amt.coerceIn(-1f, 1f)
        if (type == NONE || a == 0f || w <= 1e-6f || h <= 1e-6f) { out[0] = x; out[1] = y; return }
        val u = (x - l) / w; val v = (y - t) / h
        val cx = l + w / 2f; val cy = t + h / 2f
        var nx = x; var ny = y
        when (type) {
            ARC, CIRCLE -> {
                // the middle line of the text keeps its length and becomes an arc (Arc: up to half a circle, Circle: up to a whole one);
                // positive bends the ends down (letters stand on the outside), negative bends them up
                val sweep = abs(a) * (if (type == ARC) PI else 2.0 * PI).toFloat()
                val rad = w / sweep
                val phi = (u - 0.5f) * sweep
                val half = sin(phi / 2f)
                if (a > 0f) {
                    val d = (0.5f - v) * h
                    val r = max(rad + d, 0f)
                    nx = cx + r * sin(phi); ny = cy + 2f * rad * half * half - d * cos(phi)
                } else {
                    val d = (v - 0.5f) * h
                    val r = max(rad + d, 0f)
                    nx = cx + r * sin(phi); ny = cy - 2f * rad * half * half + d * cos(phi)
                }
            }
            ARCH -> ny = y - a * w * 0.25f * sin(PI.toFloat() * u)
            BULGE -> ny = cy + (y - cy) * max(1f + a * sin(PI.toFloat() * u), 0.05f)
            WAVE -> ny = y + a * h * 0.5f * sin(4f * PI.toFloat() * u)
            FLAG -> ny = y + a * h * 0.6f * sin(2f * PI.toFloat() * u)
            RISE -> ny = cy + (y - cy) * max(1f + a * (u - 0.5f) * 1.6f, 0.05f)
            SQUEEZE -> nx = cx + (x - cx) * max(1f - a * 0.7f * sin(PI.toFloat() * v), 0.05f)
            FISHEYE -> {
                val dx = (x - cx) / (w / 2f); val dy = (y - cy) / (h / 2f)
                val rr = dx * dx + dy * dy
                val f = if (rr < 1f) 1f + a * 0.8f * (1f - rr) else 1f
                nx = cx + (x - cx) * f; ny = cy + (y - cy) * f
            }
        }
        out[0] = nx; out[1] = ny
    }

    /** Polygon points (x, y pairs) mapped in place. */
    fun mapAll(type: Int, amt: Float, pts: FloatArray, l: Float, t: Float, w: Float, h: Float) {
        val o = FloatArray(2)
        var i = 0
        while (i + 1 < pts.size) { map(type, amt, pts[i], pts[i + 1], l, t, w, h, o); pts[i] = o[0]; pts[i + 1] = o[1]; i += 2 }
    }
}
