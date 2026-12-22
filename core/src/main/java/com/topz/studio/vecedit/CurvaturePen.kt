package com.topz.studio.vecedit

import kotlin.math.hypot

/** One anchor placed with the Curvature pen. A smooth anchor gets its handles from its neighbours; a corner anchor has none. */
class CAnchor(var x: Float, var y: Float, var corner: Boolean = false)

/**
 * Curvature pen: you only place points and the curve through them is worked out, no handles to drag.
 * Pure maths (no Android) so it can be tested on the JVM.
 *
 * [build] returns one FloatArray(6) per anchor: x, y, inX, inY, outX, outY. A handle equal to its anchor means "no handle" (straight).
 */
object CurvaturePen {
    fun build(a: List<CAnchor>, closed: Boolean): List<FloatArray> {
        val n = a.size
        val out = a.map { floatArrayOf(it.x, it.y, it.x, it.y, it.x, it.y) }
        if (n < 3 || (n == 2)) return out
        val ring = closed
        // 1. interior (or every, when closed) smooth anchors: tangent = bisector of the unit directions in and out,
        //    each handle is a third of the chord on its side, so uneven spacing never overshoots.
        for (i in 0 until n) {
            if (a[i].corner) continue
            if (!ring && (i == 0 || i == n - 1)) continue
            val p = a[(i - 1 + n) % n]; val q = a[(i + 1) % n]; val c = a[i]
            val d1 = hypot(c.x - p.x, c.y - p.y); val d2 = hypot(q.x - c.x, q.y - c.y)
            if (d1 < 1e-6f || d2 < 1e-6f) continue
            var tx = (c.x - p.x) / d1 + (q.x - c.x) / d2; var ty = (c.y - p.y) / d1 + (q.y - c.y) / d2
            var tl = hypot(tx, ty)
            if (tl < 1e-4f) { tx = q.x - p.x; ty = q.y - p.y; tl = hypot(tx, ty); if (tl < 1e-6f) continue }   // full reversal: fall back to the chord
            tx /= tl; ty /= tl
            val h = out[i]
            h[2] = c.x - tx * d1 / 3f; h[3] = c.y - ty * d1 / 3f
            h[4] = c.x + tx * d2 / 3f; h[5] = c.y + ty * d2 / 3f
        }
        // 2. the two ends of an open path: mirror the neighbour's handle across the chord's perpendicular bisector,
        //    which gives a symmetric, arc-like first and last segment.
        if (!ring) {
            if (!a[0].corner) endHandle(out[0], out[1], true)
            if (!a[n - 1].corner) endHandle(out[n - 1], out[n - 2], false)
        }
        return out
    }

    /** [end] gets a handle toward [nb]: reflect nb's facing handle across the bisector of the chord end-nb. */
    private fun endHandle(end: FloatArray, nb: FloatArray, isStart: Boolean) {
        val hx = if (isStart) nb[2] else nb[4]; val hy = if (isStart) nb[3] else nb[5]
        if (hx == nb[0] && hy == nb[1]) return                       // neighbour is a corner: the end stays straight
        val dx = nb[0] - end[0]; val dy = nb[1] - end[1]; val d = hypot(dx, dy); if (d < 1e-6f) return
        val ux = dx / d; val uy = dy / d; val mx = (end[0] + nb[0]) / 2f; val my = (end[1] + nb[1]) / 2f
        val vx = hx - mx; val vy = hy - my; val dot = vx * ux + vy * uy
        val rx = mx + vx - 2f * dot * ux; val ry = my + vy - 2f * dot * uy
        if (isStart) { end[4] = rx; end[5] = ry } else { end[2] = rx; end[3] = ry }
    }

    /** Point on the segment i -> i+1 of the built curve at parameter t (for previews and tests). */
    fun point(h: List<FloatArray>, i: Int, t: Float): FloatArray {
        val a = h[i]; val b = h[(i + 1) % h.size]; val u = 1f - t
        val x = u * u * u * a[0] + 3 * u * u * t * a[4] + 3 * u * t * t * b[2] + t * t * t * b[0]
        val y = u * u * u * a[1] + 3 * u * u * t * a[5] + 3 * u * t * t * b[3] + t * t * t * b[1]
        return floatArrayOf(x, y)
    }
}
