package com.topz.studio.shape

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

class Pt(val x: Float, val y: Float)

/** A perfect shape that a hand-drawn stroke was recognised as (QuickShape). */
sealed class Shape {
    class Line(val a: Pt, val b: Pt) : Shape()
    /** [rot] = angle in radians of the rx axis. */
    class Ellipse(val c: Pt, val rx: Float, val ry: Float, val rot: Float) : Shape()
    /** Rectangle: [w] along the [rot] direction, [h] across it. */
    class Rect(val c: Pt, val w: Float, val h: Float, val rot: Float) : Shape()
    /** Closed polygon with 3 or 4 corners. */
    class Poly(val pts: List<Pt>) : Shape()
}

/**
 * Turns a rough stroke into a line, ellipse / circle, rectangle, triangle or quadrilateral.
 * Pure Kotlin, so every rule can be tested on a JVM. Returns null when the stroke is not clearly one of them
 * (the stroke is then left as drawn).
 */
object ShapeRecognizer {
    private const val DEG = (PI / 180.0).toFloat()

    fun recognize(xs: FloatArray, ys: FloatArray, n: Int, minLen: Float): Shape? {
        if (n < 8 || n > xs.size || n > ys.size) return null
        var len = 0.0
        var minX = xs[0]; var maxX = xs[0]; var minY = ys[0]; var maxY = ys[0]
        for (i in 1 until n) {
            len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]).toDouble()
            minX = min(minX, xs[i]); maxX = max(maxX, xs[i]); minY = min(minY, ys[i]); maxY = max(maxY, ys[i])
        }
        if (len < minLen) return null
        val diag = hypot(maxX - minX, maxY - minY)
        if (diag < 1e-3f) return null
        val gap = hypot(xs[n - 1] - xs[0], ys[n - 1] - ys[0])
        if (gap > 0.2 * len) return lineOf(xs, ys, n, len, gap)
        // a closed stroke often overshoots its start: cut it where it comes back closest to the start
        var cut = n; var best = Float.MAX_VALUE; var run = 0.0
        for (i in 1 until n) {
            run += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]).toDouble()
            if (run < 0.5 * len) continue
            val d = hypot(xs[i] - xs[0], ys[i] - ys[0])
            if (d < best) { best = d; cut = i + 1 }
        }
        var clen = 0.0
        for (i in 1 until cut) clen += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]).toDouble()
        if (cut < 8 || clen < minLen) return null
        return closedOf(xs, ys, cut, clen, diag)
    }

    private fun lineOf(xs: FloatArray, ys: FloatArray, n: Int, len: Double, chord: Float): Shape? {
        if (chord < 1e-3f || len > 1.12 * chord) return null
        val x0 = xs[0]; val y0 = ys[0]
        val ux = (xs[n - 1] - x0) / chord; val uy = (ys[n - 1] - y0) / chord
        var dev = 0f
        for (i in 0 until n) dev = max(dev, abs((xs[i] - x0) * uy - (ys[i] - y0) * ux))
        if (dev > 0.06f * chord) return null
        var ang = atan2(uy, ux)
        val q = round(ang / (PI / 2).toFloat()) * (PI / 2).toFloat()
        if (abs(ang - q) < 4 * DEG) ang = q
        return Shape.Line(Pt(x0, y0), Pt(x0 + chord * cos(ang), y0 + chord * sin(ang)))
    }

    /** [m] points evenly spaced along the polyline (arc length). */
    private fun resample(xs: FloatArray, ys: FloatArray, n: Int, len: Double, m: Int): Pair<FloatArray, FloatArray> {
        val rx = FloatArray(m); val ry = FloatArray(m)
        val step = len / (m - 1)
        var seg = 1; var acc = 0.0
        rx[0] = xs[0]; ry[0] = ys[0]
        var segLen = hypot(xs[1] - xs[0], ys[1] - ys[0]).toDouble()
        for (k in 1 until m) {
            val target = k * step
            while (seg < n - 1 && acc + segLen < target) { acc += segLen; seg++; segLen = hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1]).toDouble() }
            val t = if (segLen < 1e-9) 1.0 else ((target - acc) / segLen).coerceIn(0.0, 1.0)
            rx[k] = (xs[seg - 1] + (xs[seg] - xs[seg - 1]) * t).toFloat()
            ry[k] = (ys[seg - 1] + (ys[seg] - ys[seg - 1]) * t).toFloat()
        }
        return rx to ry
    }

    private fun closedOf(xs: FloatArray, ys: FloatArray, n: Int, len: Double, diag: Float): Shape? {
        val (px, py) = resample(xs, ys, n, len, 128)
        polygonOf(px, py, diag)?.let { return it }
        return ellipseOf(px, py)
    }

    private fun turn(a: Pt, b: Pt, c: Pt): Float {
        val ux = b.x - a.x; val uy = b.y - a.y; val vx = c.x - b.x; val vy = c.y - b.y
        return abs(atan2(ux * vy - uy * vx, ux * vx + uy * vy))
    }

    private fun polygonOf(px: FloatArray, py: FloatArray, diag: Float): Shape? {
        val idx = rdp(px, py, 0.04f * diag)
        val v = ArrayList<Pt>()
        for (i in idx) v.add(Pt(px[i], py[i]))
        if (v.size > 1 && hypot(v.last().x - v[0].x, v.last().y - v[0].y) < 0.15f * diag) v.removeAt(v.size - 1)
        while (v.size > 3) {
            var worst = -1; var wt = Float.MAX_VALUE
            for (i in v.indices) {
                val t = turn(v[(i + v.size - 1) % v.size], v[i], v[(i + 1) % v.size])
                if (t < wt) { wt = t; worst = i }
            }
            if (wt < 28 * DEG) v.removeAt(worst) else break
        }
        if (v.size == 3) return Shape.Poly(v)
        if (v.size != 4) return null
        for (i in 0 until 4) {
            val t = turn(v[(i + 3) % 4], v[i], v[(i + 1) % 4])
            if (t < 68 * DEG || t > 112 * DEG) return Shape.Poly(v)
        }
        val d1x = v[1].x - v[0].x; val d1y = v[1].y - v[0].y
        val d2x = v[2].x - v[3].x; val d2y = v[2].y - v[3].y
        var rot = atan2(d1y + d2y, d1x + d2x)
        var w = (hypot(d1x, d1y) + hypot(d2x, d2y)) / 2f
        var h = (hypot(v[2].x - v[1].x, v[2].y - v[1].y) + hypot(v[3].x - v[0].x, v[3].y - v[0].y)) / 2f
        if (h > w) { val t = w; w = h; h = t; rot += PI.toFloat() / 2 }   // long side first
        while (rot > PI / 2) rot -= PI.toFloat()
        while (rot <= -PI / 2) rot += PI.toFloat()
        if (abs(rot) < 6 * DEG) rot = 0f
        else if (abs(abs(rot) - PI.toFloat() / 2) < 6 * DEG) rot = PI.toFloat() / 2
        val cx = v.sumOf { it.x.toDouble() }.toFloat() / 4f; val cy = v.sumOf { it.y.toDouble() }.toFloat() / 4f
        return Shape.Rect(Pt(cx, cy), w, h, rot)
    }

    private fun ellipseOf(px: FloatArray, py: FloatArray): Shape? {
        val m = px.size
        var mx = 0.0; var my = 0.0
        for (i in 0 until m) { mx += px[i]; my += py[i] }
        mx /= m; my /= m
        var sxx = 0.0; var sxy = 0.0; var syy = 0.0
        for (i in 0 until m) { val dx = px[i] - mx; val dy = py[i] - my; sxx += dx * dx; sxy += dx * dy; syy += dy * dy }
        // the principal axis gives the direction; the half-ranges along both axes give the exact radii
        val ang = 0.5 * atan2(2 * sxy, sxx - syy)
        val ca = cos(ang).toFloat(); val sa = sin(ang).toFloat()
        var u0 = Float.MAX_VALUE; var u1 = -Float.MAX_VALUE; var v0 = Float.MAX_VALUE; var v1 = -Float.MAX_VALUE
        for (i in 0 until m) {
            val u = px[i] * ca + py[i] * sa; val w = -px[i] * sa + py[i] * ca
            u0 = min(u0, u); u1 = max(u1, u); v0 = min(v0, w); v1 = max(v1, w)
        }
        var rx = (u1 - u0) / 2f; var ry = (v1 - v0) / 2f
        val cu = (u0 + u1) / 2f; val cv = (v0 + v1) / 2f
        if (rx < ry) { // keep rx as the long axis
            val t = rx; rx = ry; ry = t
        }
        if (rx < 1e-3f || ry < 0.08f * rx) return null
        // residual of every point against the fitted ellipse (in its own axes)
        val longIsU = (u1 - u0) >= (v1 - v0)
        var sum = 0f; var worst = 0f
        for (i in 0 until m) {
            val u = px[i] * ca + py[i] * sa - cu; val w = -px[i] * sa + py[i] * ca - cv
            val d = abs((if (longIsU) hypot(u / rx, w / ry) else hypot(u / ry, w / rx)) - 1f)
            sum += d; worst = max(worst, d)
        }
        if (sum / m > 0.10f || worst > 0.28f) return null
        val c = Pt(cu * ca - cv * sa, cu * sa + cv * ca)
        if (abs(rx - ry) <= 0.12f * rx) { val r = (rx + ry) / 2f; return Shape.Ellipse(c, r, r, 0f) }
        var rot = if (longIsU) ang.toFloat() else (ang + PI / 2).toFloat()
        while (rot > PI / 2) rot -= PI.toFloat()
        while (rot <= -PI / 2) rot += PI.toFloat()
        if (abs(rot) < 6 * DEG) rot = 0f
        else if (abs(abs(rot) - PI.toFloat() / 2) < 6 * DEG) rot = PI.toFloat() / 2
        return Shape.Ellipse(c, rx, ry, rot)
    }

    /** Ramer-Douglas-Peucker; returns the indices kept (always includes first and last). */
    private fun rdp(px: FloatArray, py: FloatArray, eps: Float): List<Int> {
        val n = px.size
        val keep = BooleanArray(n); keep[0] = true; keep[n - 1] = true
        val stack = ArrayList<IntArray>(); stack.add(intArrayOf(0, n - 1))
        while (stack.isNotEmpty()) {
            val seg = stack.removeAt(stack.size - 1)
            val a = seg[0]; val b = seg[1]
            var far = -1; var fd = eps
            for (i in a + 1 until b) { val d = distSeg(px[i], py[i], px[a], py[a], px[b], py[b]); if (d > fd) { fd = d; far = i } }
            if (far >= 0) { keep[far] = true; stack.add(intArrayOf(a, far)); stack.add(intArrayOf(far, b)) }
        }
        return (0 until n).filter { keep[it] }
    }

    private fun distSeg(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-9f) return hypot(x - ax, y - ay)
        val t = (((x - ax) * dx + (y - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(x - (ax + t * dx), y - (ay + t * dy))
    }

    /** What a second finger does: line snaps to a 45 degree step, ellipse becomes a circle, rectangle a square. */
    fun constrain(s: Shape): Shape = when (s) {
        is Shape.Line -> {
            val dx = s.b.x - s.a.x; val dy = s.b.y - s.a.y
            val len = hypot(dx, dy)
            val q = round(atan2(dy, dx) / (PI / 4).toFloat()) * (PI / 4).toFloat()
            Shape.Line(s.a, Pt(s.a.x + len * cos(q), s.a.y + len * sin(q)))
        }
        is Shape.Ellipse -> { val r = (s.rx + s.ry) / 2f; Shape.Ellipse(s.c, r, r, 0f) }
        is Shape.Rect -> { val m = (s.w + s.h) / 2f; Shape.Rect(s.c, m, m, s.rot) }
        is Shape.Poly -> s
    }

    /** Points along the shape, about [step] apart, ready to be painted as one stroke. Closed shapes end where they start. */
    fun outline(s: Shape, step: Float = 2f): List<Pt> {
        val st = max(0.5f, step)
        return when (s) {
            is Shape.Line -> samplePoly(listOf(s.a, s.b), st)
            is Shape.Ellipse -> {
                val per = PI * (3 * (s.rx + s.ry) - sqrt((3 * s.rx + s.ry) * (s.rx + 3 * s.ry)))
                val cnt = ceil(per / st).toInt().coerceIn(24, 3000)
                val ca = cos(s.rot); val sa = sin(s.rot)
                (0..cnt).map { k ->
                    val t = 2 * PI * k / cnt
                    val ex = s.rx * cos(t); val ey = s.ry * sin(t)
                    Pt((s.c.x + ex * ca - ey * sa).toFloat(), (s.c.y + ex * sa + ey * ca).toFloat())
                }
            }
            is Shape.Rect -> {
                val ca = cos(s.rot); val sa = sin(s.rot)
                fun at(ux: Float, uy: Float) = Pt(s.c.x + ux * ca - uy * sa, s.c.y + ux * sa + uy * ca)
                val hw = s.w / 2f; val hh = s.h / 2f
                val c = listOf(at(-hw, -hh), at(hw, -hh), at(hw, hh), at(-hw, hh))
                samplePoly(c + c[0], st)
            }
            is Shape.Poly -> samplePoly(s.pts + s.pts[0], st)
        }
    }

    private fun samplePoly(p: List<Pt>, step: Float): List<Pt> {
        val out = ArrayList<Pt>(); out.add(p[0])
        for (i in 1 until p.size) {
            val a = p[i - 1]; val b = p[i]
            val k = max(1, ceil(hypot(b.x - a.x, b.y - a.y) / step).toInt())
            for (j in 1..k) out.add(Pt(a.x + (b.x - a.x) * j / k, a.y + (b.y - a.y) * j / k))
        }
        return out
    }
}
