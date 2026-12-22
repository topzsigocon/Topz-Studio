package com.topz.studio.vecedit

import kotlin.math.*

/**
 * Variable-width strokes (the Width tool). A profile is a list of width points: position along the path as a
 * fraction 0..1 of its length, and the full stroke width there. Between points the width eases smoothly; on an
 * open path the two ends stay at the base width unless a point sits on them. Pure maths, no Android.
 */
object WidthProfile {
    /** A flattened centre line. For a closed path the last point is NOT a repeat of the first. */
    class Line(val x: FloatArray, val y: FloatArray, val closed: Boolean) {
        val n get() = x.size
        val cum: FloatArray = FloatArray(x.size).also { c ->
            for (i in 1 until x.size) c[i] = c[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        }
        val total: Float = if (x.size < 2) 0f else cum[x.size - 1] + if (closed) hypot(x[0] - x[x.size - 1], y[0] - y[y.size - 1]) else 0f
        fun segLen(i: Int): Float = if (i < n - 1) cum[i + 1] - cum[i] else total - cum[n - 1]
    }

    /** nodes: one FloatArray(6) per node (x,y,inX,inY,outX,outY); a handle equal to its anchor means straight. */
    fun flatten(nodes: List<FloatArray>, closed: Boolean, step: Float): Line? {
        val n = nodes.size; if (n < 2) return null
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        val segs = if (closed) n else n - 1
        for (i in 0 until segs) {
            val a = nodes[i]; val b = nodes[(i + 1) % n]
            val straight = a[4] == a[0] && a[5] == a[1] && b[2] == b[0] && b[3] == b[1]
            val ctrl = hypot(a[4] - a[0], a[5] - a[1]) + hypot(b[2] - a[4], b[3] - a[5]) + hypot(b[0] - b[2], b[1] - b[3])
            val k = if (straight) 1 else ceil(ctrl / max(step, 0.01f)).toInt().coerceIn(2, 64)
            for (j in 0 until k) {
                val t = j / k.toFloat(); val u = 1f - t
                xs.add(u * u * u * a[0] + 3 * u * u * t * a[4] + 3 * u * t * t * b[2] + t * t * t * b[0])
                ys.add(u * u * u * a[1] + 3 * u * u * t * a[5] + 3 * u * t * t * b[3] + t * t * t * b[1])
            }
        }
        if (!closed) { xs.add(nodes[n - 1][0]); ys.add(nodes[n - 1][1]) }
        // drop repeated points
        val fx = ArrayList<Float>(); val fy = ArrayList<Float>()
        for (i in xs.indices) if (fx.isEmpty() || hypot(xs[i] - fx.last(), ys[i] - fy.last()) > 1e-5f) { fx.add(xs[i]); fy.add(ys[i]) }
        if (closed && fx.size > 1 && hypot(fx[0] - fx.last(), fy[0] - fy.last()) <= 1e-5f) { fx.removeAt(fx.size - 1); fy.removeAt(fy.size - 1) }
        if (fx.size < 2) return null
        return Line(fx.toFloatArray(), fy.toFloatArray(), closed)
    }

    private fun ease(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    /** Full width at fraction [f]. [pos] must be sorted ascending; an empty profile means the base width everywhere. */
    fun widthAt(f: Float, pos: FloatArray, w: FloatArray, base: Float, closed: Boolean): Float {
        val m = pos.size; if (m == 0) return base
        if (closed) {
            if (m == 1) return w[0]
            val x = ((f % 1f) + 1f) % 1f
            var i = 0; while (i < m && pos[i] <= x) i++
            val a = (i - 1 + m) % m; val b = i % m
            val pa = pos[a]; var pb = pos[b]; var xx = x
            if (pb <= pa) pb += 1f; if (xx < pa) xx += 1f
            val span = pb - pa; return if (span < 1e-6f) w[a] else w[a] + (w[b] - w[a]) * ease((xx - pa) / span)
        }
        val ps = ArrayList<Float>(m + 2); val ws = ArrayList<Float>(m + 2)
        if (pos[0] > 0f) { ps.add(0f); ws.add(base) }
        for (k in 0 until m) { ps.add(pos[k]); ws.add(w[k]) }
        if (pos[m - 1] < 1f) { ps.add(1f); ws.add(base) }
        val x = f.coerceIn(0f, 1f)
        for (k in 0 until ps.size - 1) if (x <= ps[k + 1]) {
            val span = ps[k + 1] - ps[k]; return if (span < 1e-6f) ws[k + 1] else ws[k] + (ws[k + 1] - ws[k]) * ease((x - ps[k]) / span)
        }
        return ws.last()
    }

    /** Position and unit left-normal of the centre line at fraction [f]. Returns x, y, nx, ny. */
    fun frame(l: Line, f: Float): FloatArray {
        val d = (if (l.closed) ((f % 1f) + 1f) % 1f else f.coerceIn(0f, 1f)) * l.total
        var i = 0; while (i < l.n - 1 && l.cum[i + 1] < d) i++
        if (!l.closed && i >= l.n - 1) i = l.n - 2
        val j = (i + 1) % l.n; val sl = l.segLen(i); val t = if (sl < 1e-9f) 0f else ((d - l.cum[i]) / sl).coerceIn(0f, 1f)
        val dx = l.x[j] - l.x[i]; val dy = l.y[j] - l.y[i]; val dl = hypot(dx, dy).let { if (it < 1e-9f) 1f else it }
        return floatArrayOf(l.x[i] + dx * t, l.y[i] + dy * t, -dy / dl, dx / dl)
    }

    /** Closest point of the centre line to (px,py): returns [fraction, distance]. */
    fun nearest(l: Line, px: Float, py: Float): FloatArray {
        var bd = Float.MAX_VALUE; var bf = 0f
        val segs = if (l.closed) l.n else l.n - 1
        for (i in 0 until segs) {
            val j = (i + 1) % l.n; val dx = l.x[j] - l.x[i]; val dy = l.y[j] - l.y[i]; val l2 = dx * dx + dy * dy
            val t = if (l2 < 1e-12f) 0f else (((px - l.x[i]) * dx + (py - l.y[i]) * dy) / l2).coerceIn(0f, 1f)
            val d = hypot(px - (l.x[i] + dx * t), py - (l.y[i] + dy * t))
            if (d < bd) { bd = d; bf = (l.cum[i] + sqrt(l2) * t) / max(l.total, 1e-9f) }
        }
        return floatArrayOf(bf, bd)
    }

    /** Insert or move a width point: keeps [pos] sorted. Returns the new arrays (pos, w) and the index of the point. */
    fun put(pos: FloatArray, w: FloatArray, f: Float, width: Float, closed: Boolean): Triple<FloatArray, FloatArray, Int> {
        var fr = if (closed) ((f % 1f) + 1f) % 1f else f.coerceIn(0f, 1f)
        if (!closed) { if (fr < 0.015f) fr = 0f else if (fr > 0.985f) fr = 1f }
        val p = pos.toMutableList(); val v = w.toMutableList()
        val near = p.indices.minByOrNull { abs(p[it] - fr) }
        if (near != null && abs(p[near] - fr) < 0.012f) { v[near] = width; return Triple(p.toFloatArray(), v.toFloatArray(), near) }
        var at = 0; while (at < p.size && p[at] < fr) at++
        p.add(at, fr); v.add(at, width)
        return Triple(p.toFloatArray(), v.toFloatArray(), at)
    }

    /** Index of the width point within [tol] (fraction) of [f], or -1. */
    fun pointNear(pos: FloatArray, f: Float, tol: Float, closed: Boolean): Int {
        var best = -1; var bd = tol
        for (i in pos.indices) { var d = abs(pos[i] - f); if (closed) d = min(d, 1f - d); if (d <= bd) { bd = d; best = i } }
        return best
    }

    fun remove(pos: FloatArray, w: FloatArray, idx: Int): Pair<FloatArray, FloatArray> {
        val p = pos.toMutableList(); val v = w.toMutableList(); p.removeAt(idx); v.removeAt(idx); return p.toFloatArray() to v.toFloatArray()
    }

    /**
     * The filled outline of the stroke as closed loops (flat x,y pairs). Fill them with the non-zero rule.
     * [cap]: 0 round, 1 square, 2 butt (same codes as the stroke caps). [join]: 0 round, otherwise bevel.
     */
    fun outline(l: Line, pos: FloatArray, w: FloatArray, base: Float, cap: Int, join: Int): List<FloatArray> {
        val n = l.n; if (n < 2 || l.total <= 0f) return emptyList()
        val half = FloatArray(n) { max(0.005f, widthAt(l.cum[it] / l.total, pos, w, base, l.closed) / 2f) }
        // unit direction of every segment (segment i runs from point i to i+1; for open paths the last has none)
        val segCount = if (l.closed) n else n - 1
        val dx = FloatArray(segCount); val dy = FloatArray(segCount)
        for (i in 0 until segCount) { val j = (i + 1) % n; val a = hypot(l.x[j] - l.x[i], l.y[j] - l.y[i]).let { if (it < 1e-9f) 1f else it }; dx[i] = (l.x[j] - l.x[i]) / a; dy[i] = (l.y[j] - l.y[i]) / a }
        val left = ArrayList<Float>(); val right = ArrayList<Float>()
        fun addSide(side: ArrayList<Float>, s: Float, i: Int, nx0: Float, ny0: Float, nx1: Float, ny1: Float, h: Float) {
            val cross = dx[(i - 1 + segCount) % segCount] * dy[i % segCount] - dy[(i - 1 + segCount) % segCount] * dx[i % segCount]
            val dot = nx0 * nx1 + ny0 * ny1
            if (dot > 0.9f) {   // nearly straight: a single mitred point (at most ~3% longer than the half width)
                val mx = nx0 + nx1; val my = ny0 + ny1; val ml = hypot(mx, my).let { if (it < 1e-6f) 1f else it }
                val k = 1f / sqrt((1f + dot) / 2f)
                side.add(l.x[i] + mx / ml * h * k * s); side.add(l.y[i] + my / ml * h * k * s)
            } else if (join == 0 && s * cross < 0f) {   // outer side of a sharp turn: round fan
                val a0 = atan2(ny0 * s, nx0 * s); var a1 = atan2(ny1 * s, nx1 * s); var da = a1 - a0
                while (da > PI) da -= (2 * PI).toFloat(); while (da < -PI) da += (2 * PI).toFloat()
                val steps = max(1, ceil(abs(da) / 0.35f).toInt())
                for (k in 0..steps) { val a = a0 + da * k / steps; side.add(l.x[i] + cos(a) * h); side.add(l.y[i] + sin(a) * h) }
            } else {
                side.add(l.x[i] + nx0 * h * s); side.add(l.y[i] + ny0 * h * s)
                side.add(l.x[i] + nx1 * h * s); side.add(l.y[i] + ny1 * h * s)
            }
        }
        for (i in 0 until n) {
            val h = half[i]
            if (!l.closed && i == 0) { val nx = -dy[0]; val ny = dx[0]; left.add(l.x[0] + nx * h); left.add(l.y[0] + ny * h); right.add(l.x[0] - nx * h); right.add(l.y[0] - ny * h); continue }
            if (!l.closed && i == n - 1) { val s = segCount - 1; val nx = -dy[s]; val ny = dx[s]; left.add(l.x[i] + nx * h); left.add(l.y[i] + ny * h); right.add(l.x[i] - nx * h); right.add(l.y[i] - ny * h); continue }
            val p = (i - 1 + segCount) % segCount; val q = i % segCount
            val nx0 = -dy[p]; val ny0 = dx[p]; val nx1 = -dy[q]; val ny1 = dx[q]
            addSide(left, 1f, i, nx0, ny0, nx1, ny1, h); addSide(right, -1f, i, nx0, ny0, nx1, ny1, h)
        }
        if (l.closed) return listOf(left.toFloatArray(), reversePairs(right))
        val loop = ArrayList<Float>(left)
        capPoints(loop, l.x[n - 1], l.y[n - 1], dx[segCount - 1], dy[segCount - 1], half[n - 1], cap)
        loop.addAll(reversePairs(right).toList())
        capPoints(loop, l.x[0], l.y[0], -dx[0], -dy[0], half[0], cap)
        return listOf(loop.toFloatArray())
    }

    /** Cap at an end point whose outward direction is (ox, oy): goes from the left side round to the right side. */
    private fun capPoints(out: ArrayList<Float>, x: Float, y: Float, ox: Float, oy: Float, h: Float, cap: Int) {
        // left normal is (-oy, ox) when moving along +o; at the start (o reversed) the roles swap but the sweep is symmetric
        val nx = -oy; val ny = ox
        when (cap) {
            0 -> for (k in 1..7) { val th = PI * k / 8; out.add(x + (nx * cos(th) + ox * sin(th)).toFloat() * h); out.add(y + (ny * cos(th) + oy * sin(th)).toFloat() * h) }
            1 -> { out.add(x + nx * h + ox * h); out.add(y + ny * h + oy * h); out.add(x - nx * h + ox * h); out.add(y - ny * h + oy * h) }
            else -> {}
        }
    }

    private fun reversePairs(a: List<Float>): FloatArray {
        val r = FloatArray(a.size); var k = 0
        for (i in a.size / 2 - 1 downTo 0) { r[k++] = a[i * 2]; r[k++] = a[i * 2 + 1] }
        return r
    }
}
