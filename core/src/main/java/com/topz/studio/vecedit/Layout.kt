package com.topz.studio.vecedit

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A plain rectangle (document units). Pure, so the layout maths can be tested on the JVM. */
class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l; val h get() = b - t; val cx get() = (l + r) / 2f; val cy get() = (t + b) / 2f
    fun moved(dx: Float, dy: Float) = Box(l + dx, t + dy, r + dx, b + dy)
}

/** Smart guides: while an object is dragged it snaps to the edges and centres of the other objects and shows the guide lines. */
object SmartGuides {
    /** A guide line: vertical (x fixed, from y0 to y1) or horizontal (y fixed, from x0 to x1). */
    class Line(val vertical: Boolean, val pos: Float, val from: Float, val to: Float)
    class Result(val dx: Float, val dy: Float, val lines: List<Line>)

    private fun xs(r: Box) = floatArrayOf(r.l, r.cx, r.r)
    private fun ys(r: Box) = floatArrayOf(r.t, r.cy, r.b)

    /** Best shift (smallest move within [tol]) of the three anchors of [m] onto the three anchors of any rectangle in [others]. */
    private fun best(m: FloatArray, others: List<FloatArray>, tol: Float): Float? {
        var bs: Float? = null
        for (o in others) for (a in m) for (b in o) { val d = b - a; val cur = bs; if (abs(d) <= tol && (cur == null || abs(d) < abs(cur))) bs = d }
        return bs
    }

    fun snap(moving: Box, others: List<Box>, tol: Float): Result {
        if (others.isEmpty()) return Result(0f, 0f, emptyList())
        val dx = best(xs(moving), others.map { xs(it) }, tol) ?: 0f
        val dy = best(ys(moving), others.map { ys(it) }, tol) ?: 0f
        val m = moving.moved(dx, dy); val lines = ArrayList<Line>()
        val eps = 0.01f
        for (o in others) {
            for (a in xs(m)) for (b in xs(o)) if (abs(a - b) < eps) lines.add(Line(true, b, min(m.t, o.t), max(m.b, o.b)))
            for (a in ys(m)) for (b in ys(o)) if (abs(a - b) < eps) lines.add(Line(false, b, min(m.l, o.l), max(m.r, o.r)))
        }
        // merge identical lines (same axis and position) into one that spans them all
        val merged = ArrayList<Line>()
        for (ln in lines) {
            val i = merged.indexOfFirst { it.vertical == ln.vertical && abs(it.pos - ln.pos) < eps }
            if (i < 0) merged.add(ln) else { val o = merged[i]; merged[i] = Line(o.vertical, o.pos, min(o.from, ln.from), max(o.to, ln.to)) }
        }
        return Result(dx, dy, merged)
    }
}

object Layout {
    /**
     * Align to a key object: every unit moves to the key's edge or centre, the key stays where it is.
     * mode: 0 left, 1 centre horizontally, 2 right, 3 top, 4 centre vertically, 5 bottom. Returns (dx, dy) per unit.
     */
    fun alignToKey(mode: Int, units: List<Box>, key: Int): List<FloatArray> {
        if (key !in units.indices) return units.map { floatArrayOf(0f, 0f) }
        val k = units[key]
        return units.mapIndexed { i, u ->
            if (i == key) floatArrayOf(0f, 0f) else when (mode) {
                0 -> floatArrayOf(k.l - u.l, 0f); 1 -> floatArrayOf(k.cx - u.cx, 0f); 2 -> floatArrayOf(k.r - u.r, 0f)
                3 -> floatArrayOf(0f, k.t - u.t); 4 -> floatArrayOf(0f, k.cy - u.cy); else -> floatArrayOf(0f, k.b - u.b)
            }
        }
    }

    /**
     * Distribute with a fixed gap between neighbours, keeping the [key] unit where it is (the first one in reading order when
     * key < 0). Units keep their order along the axis. Returns (dx, dy) per unit, in the order given.
     */
    fun distributeSpacing(units: List<Box>, gap: Float, horizontal: Boolean, key: Int): List<FloatArray> {
        val n = units.size; val out = MutableList(n) { floatArrayOf(0f, 0f) }; if (n < 2) return out
        val order = units.indices.sortedBy { if (horizontal) units[it].cx else units[it].cy }
        val anchor = if (key in units.indices) order.indexOf(key) else 0
        fun start(i: Int) = if (horizontal) units[i].l else units[i].t
        fun end(i: Int) = if (horizontal) units[i].r else units[i].b
        fun put(i: Int, d: Float) { out[i] = if (horizontal) floatArrayOf(d, 0f) else floatArrayOf(0f, d) }
        var edge = end(order[anchor])
        for (p in anchor + 1 until n) { val i = order[p]; val d = edge + gap - start(i); put(i, d); edge = end(i) + d }
        var front = start(order[anchor])
        for (p in anchor - 1 downTo 0) { val i = order[p]; val d = front - gap - end(i); put(i, d); front = start(i) + d }
        return out
    }

    /** Next / previous index in a cycle of [count] objects (Tab / Shift+Tab). With nothing selected (current < 0) it starts at either end. */
    fun cycle(count: Int, current: Int, dir: Int): Int {
        if (count <= 0) return -1
        if (current !in 0 until count) return if (dir >= 0) 0 else count - 1
        return ((current + (if (dir >= 0) 1 else -1)) % count + count) % count
    }
}

/** Dimension tool: the lines and label that measure the distance between two points. */
object Dimension {
    /** lines: each x0,y0,x1,y1. angle in degrees in (-90, 90] so the text is never upside down. */
    class Result(val lines: List<FloatArray>, val labelX: Float, val labelY: Float, val angle: Float, val length: Float)

    fun build(ax: Float, ay: Float, bx: Float, by: Float, offset: Float, tick: Float = 1.5f, overshoot: Float = 1.5f, gap: Float = 0.8f): Result? {
        val len = hypot(bx - ax, by - ay); if (len < 1e-4f) return null
        val dx = (bx - ax) / len; val dy = (by - ay) / len; val nx = -dy; val ny = dx
        val s = if (offset >= 0f) 1f else -1f
        val pax = ax + nx * offset; val pay = ay + ny * offset; val pbx = bx + nx * offset; val pby = by + ny * offset
        val ex = nx * overshoot * s; val ey = ny * overshoot * s
        val lines = ArrayList<FloatArray>()
        lines.add(floatArrayOf(pax, pay, pbx, pby))                                                    // dimension line
        lines.add(floatArrayOf(ax, ay, pax + ex, pay + ey)); lines.add(floatArrayOf(bx, by, pbx + ex, pby + ey))   // extension lines
        val tx = (dx + nx) * tick / 2f; val ty = (dy + ny) * tick / 2f                                 // 45 degree end ticks
        lines.add(floatArrayOf(pax - tx, pay - ty, pax + tx, pay + ty)); lines.add(floatArrayOf(pbx - tx, pby - ty, pbx + tx, pby + ty))
        var ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (ang > 90f) ang -= 180f else if (ang <= -90f) ang += 180f
        val rad = Math.toRadians(ang.toDouble()); val upx = Math.sin(rad).toFloat(); val upy = -Math.cos(rad).toFloat()
        val mx = (pax + pbx) / 2f; val my = (pay + pby) / 2f
        return Result(lines, mx + upx * gap, my + upy * gap, ang, len)
    }
}

/** Connector: a line (or elbow line) joining the facing sides of two objects. */
object Connector {
    /** Returns the points of the connector, x,y pairs flat. */
    fun route(a: Box, b: Box, elbow: Boolean): FloatArray {
        val hSep = b.l >= a.r || a.l >= b.r; val vSep = b.t >= a.b || a.t >= b.b
        val horizontal = if (hSep && vSep) abs(b.cx - a.cx) >= abs(b.cy - a.cy) else hSep
        if (!hSep && !vSep) return floatArrayOf(a.cx, a.cy, b.cx, b.cy)   // overlapping: centre to centre
        return if (horizontal) {
            val sx = if (b.cx >= a.cx) a.r else a.l; val ex = if (b.cx >= a.cx) b.l else b.r
            if (!elbow || abs(a.cy - b.cy) < 1e-4f) floatArrayOf(sx, a.cy, ex, b.cy)
            else { val mx = (sx + ex) / 2f; floatArrayOf(sx, a.cy, mx, a.cy, mx, b.cy, ex, b.cy) }
        } else {
            val sy = if (b.cy >= a.cy) a.b else a.t; val ey = if (b.cy >= a.cy) b.t else b.b
            if (!elbow || abs(a.cx - b.cx) < 1e-4f) floatArrayOf(a.cx, sy, b.cx, ey)
            else { val my = (sy + ey) / 2f; floatArrayOf(a.cx, sy, a.cx, my, b.cx, my, b.cx, ey) }
        }
    }
}
