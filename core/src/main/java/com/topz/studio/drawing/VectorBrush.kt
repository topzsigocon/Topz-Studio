package com.topz.studio.drawing

import com.topz.studio.guide.Symmetry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One recorded stroke of a vector brush layer: the brush it used, its colour and every input sample
 * (x, y, pressure, tilt, azimuth). Replaying the samples through the same brush engine paints the same stroke,
 * so the layer can be re-rendered after the strokes were scaled, recoloured or given another brush.
 * A stroke is never changed in place: edits make new strokes, so lists of strokes can be shared by undo steps.
 */
class VStroke(val brush: Brush, val color: Int, val eraser: Boolean, val pts: FloatArray, val seed: Long, val sym: Symmetry?) {
    val count: Int get() = pts.size / VBMath.STRIDE
    val bytes: Long get() = pts.size * 4L + 160L
}

/** The strokes of a vector brush layer, oldest first. */
class VBrush(val strokes: MutableList<VStroke> = ArrayList()) {
    fun copy() = VBrush(ArrayList(strokes))     // the strokes themselves are immutable
    val bytes: Long get() { var t = 0L; for (s in strokes) t += s.bytes; return t }
}

/** Pure geometry for vector brush strokes (no Android classes, so it is unit tested on a JVM). */
object VBMath {
    const val STRIDE = 5
    const val MAX_SIZE = 1000f

    /** left, top, right, bottom of all sample points, or null when there are none. */
    fun bounds(list: List<VStroke>): FloatArray? {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        var any = false
        for (s in list) for (i in 0 until s.count) {
            val x = s.pts[i * STRIDE]; val y = s.pts[i * STRIDE + 1]
            l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y); any = true
        }
        return if (any) floatArrayOf(l, t, r, b) else null
    }

    /** Scale about the middle of all strokes, rotate (degrees) and move. Null when symmetry strokes would have to be rotated. */
    fun transformAll(list: List<VStroke>, scale: Float, rotDeg: Float, dx: Float, dy: Float): List<VStroke>? {
        if (list.isEmpty()) return list
        if (rotDeg != 0f && list.any { it.sym != null }) return null
        val b = bounds(list) ?: return list
        val px = (b[0] + b[2]) / 2f; val py = (b[1] + b[3]) / 2f
        val rad = Math.toRadians(rotDeg.toDouble()); val c = cos(rad).toFloat(); val sn = sin(rad).toFloat()
        return list.map { st ->
            val p = st.pts.copyOf()
            for (i in 0 until st.count) {
                val o = i * STRIDE
                val rx = (p[o] - px) * scale; val ry = (p[o + 1] - py) * scale
                p[o] = px + rx * c - ry * sn + dx
                p[o + 1] = py + rx * sn + ry * c + dy
                p[o + 4] += rad.toFloat()
            }
            val sym = st.sym?.let { Symmetry(it.mode, px + (it.cx - px) * scale + dx, py + (it.cy - py) * scale + dy, it.n) }
            VStroke(st.brush.copy(size = (st.brush.size * scale).coerceIn(1f, MAX_SIZE), angle = st.brush.angle + rotDeg), st.color, st.eraser, p, st.seed, sym)
        }
    }

    /** The same strokes on a canvas scaled by [k] (used to render a quick, smaller preview). */
    fun scaleCanvas(list: List<VStroke>, k: Float): List<VStroke> = list.map { st ->
        val p = st.pts.copyOf()
        for (i in 0 until st.count) { p[i * STRIDE] *= k; p[i * STRIDE + 1] *= k }
        VStroke(st.brush.copy(size = (st.brush.size * k).coerceAtLeast(0.3f)), st.color, st.eraser, p, st.seed, st.sym?.let { Symmetry(it.mode, it.cx * k, it.cy * k, it.n) })
    }

    /** Thicker / thinner lines: only the brush sizes change. */
    fun scaleSizes(list: List<VStroke>, f: Float): List<VStroke> =
        list.map { VStroke(it.brush.copy(size = (it.brush.size * f).coerceIn(1f, MAX_SIZE)), it.color, it.eraser, it.pts, it.seed, it.sym) }

    /** Every painted stroke gets [color] (erasing strokes are kept as they are). */
    fun recolor(list: List<VStroke>, color: Int): List<VStroke> =
        list.map { if (it.eraser) it else VStroke(it.brush, color or 0xFF000000.toInt(), false, it.pts, it.seed, it.sym) }

    /** Every stroke is drawn with [b] instead, keeping its own size and colour. */
    fun restyle(list: List<VStroke>, b: Brush): List<VStroke> =
        list.map { VStroke(b.copy(size = it.brush.size, eraser = false, smudge = false, retouch = 0, builtIn = false), it.color, it.eraser, it.pts, it.seed, it.sym) }

    private fun segDist(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val vx = bx - ax; val vy = by - ay; val l2 = vx * vx + vy * vy
        if (l2 < 1e-9f) return hypot(x - ax, y - ay)
        val t = (((x - ax) * vx + (y - ay) * vy) / l2).coerceIn(0f, 1f)
        return hypot(x - (ax + t * vx), y - (ay + t * vy))
    }

    /** Distance from (x, y) to the path of one stroke. */
    fun distance(s: VStroke, x: Float, y: Float): Float {
        val n = s.count
        if (n == 0) return Float.MAX_VALUE
        if (n == 1) return hypot(x - s.pts[0], y - s.pts[1])
        var best = Float.MAX_VALUE
        for (i in 0 until n - 1) {
            val o = i * STRIDE
            best = min(best, segDist(x, y, s.pts[o], s.pts[o + 1], s.pts[o + STRIDE], s.pts[o + STRIDE + 1]))
        }
        return best
    }

    /** Index of the topmost stroke whose line (half its brush size plus [tol]) covers the point, or -1. */
    fun hit(list: List<VStroke>, x: Float, y: Float, tol: Float): Int {
        for (i in list.indices.reversed()) if (distance(list[i], x, y) <= list[i].brush.size / 2f + tol) return i
        return -1
    }

    fun encode(p: FloatArray): String {
        val bb = ByteBuffer.allocate(p.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in p) bb.putFloat(f)
        return Base64.getEncoder().encodeToString(bb.array())
    }

    /** Null for text that is not a whole number of samples or holds NaN / infinite numbers. */
    fun decode(s: String): FloatArray? {
        val bytes = try { Base64.getDecoder().decode(s) } catch (e: IllegalArgumentException) { return null }
        if (bytes.isEmpty() || bytes.size % (4 * STRIDE) != 0) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(bytes.size / 4)
        for (i in out.indices) { val f = bb.getFloat(); if (f.isNaN() || f.isInfinite()) return null; out[i] = f }
        return out
    }
}
