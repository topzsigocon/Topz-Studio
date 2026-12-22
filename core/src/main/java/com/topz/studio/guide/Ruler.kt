package com.topz.studio.guide

import com.topz.studio.shape.Pt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class RulerType(val key: String, val label: String) {
    OFF("off", "Off"), LINE("line", "Straight"), CIRCLE("circle", "Circle"), ELLIPSE("ellipse", "Ellipse");

    companion object { fun fromKey(k: String?): RulerType = values().firstOrNull { it.key == k } ?: OFF }
}

/**
 * A drawing ruler: strokes that start near it are forced onto it. Immutable; [drag] and [move] return a changed copy.
 * Pure Kotlin so the geometry can be tested on a JVM.
 */
sealed class Ruler {
    abstract val type: RulerType
    /** The point on the ruler a pen at (x, y) is held to. */
    abstract fun project(x: Float, y: Float): Pt
    /** Handle positions in canvas coordinates (what the user drags to place the ruler). */
    abstract fun handles(): List<Pt>
    abstract fun drag(h: Int, x: Float, y: Float): Ruler
    abstract fun move(dx: Float, dy: Float): Ruler

    fun distance(x: Float, y: Float): Float { val p = project(x, y); return hypot(x - p.x, y - p.y) }

    /** Index of the handle within [within] of (x, y), nearest first, or -1. */
    fun nearestHandle(x: Float, y: Float, within: Float): Int {
        var best = -1; var bd = within
        handles().forEachIndexed { i, p -> val d = hypot(x - p.x, y - p.y); if (d <= bd) { bd = d; best = i } }
        return best
    }

    /** Infinite straight line through [a] and [b]. */
    class Line(val a: Pt, val b: Pt) : Ruler() {
        override val type get() = RulerType.LINE
        override fun project(x: Float, y: Float): Pt {
            val dx = b.x - a.x; val dy = b.y - a.y
            val l2 = dx * dx + dy * dy
            if (l2 < 1e-6f) return a
            val t = ((x - a.x) * dx + (y - a.y) * dy) / l2
            return Pt(a.x + t * dx, a.y + t * dy)
        }
        override fun handles() = listOf(a, b)
        override fun drag(h: Int, x: Float, y: Float): Ruler {
            val p = Pt(x, y)
            val n = if (h == 0) Line(p, b) else Line(a, p)
            return if (hypot(n.b.x - n.a.x, n.b.y - n.a.y) < 1f) this else n
        }
        override fun move(dx: Float, dy: Float) = Line(Pt(a.x + dx, a.y + dy), Pt(b.x + dx, b.y + dy))
    }

    class Circle(val c: Pt, val r: Float) : Ruler() {
        override val type get() = RulerType.CIRCLE
        override fun project(x: Float, y: Float): Pt {
            val vx = x - c.x; val vy = y - c.y
            val m = hypot(vx, vy)
            return if (m < 1e-4f) Pt(c.x + r, c.y) else Pt(c.x + vx / m * r, c.y + vy / m * r)
        }
        override fun handles() = listOf(c, Pt(c.x + r, c.y))
        override fun drag(h: Int, x: Float, y: Float): Ruler =
            if (h == 0) Circle(Pt(x, y), r) else Circle(c, max(MIN_R, hypot(x - c.x, y - c.y)))
        override fun move(dx: Float, dy: Float) = Circle(Pt(c.x + dx, c.y + dy), r)
    }

    /** Ellipse with half-axes [rx] (along angle [rot], radians) and [ry] (across it). */
    class Ellipse(val c: Pt, val rx: Float, val ry: Float, val rot: Float) : Ruler() {
        override val type get() = RulerType.ELLIPSE
        override fun project(x: Float, y: Float): Pt {
            val ca = cos(rot); val sa = sin(rot)
            val dx = x - c.x; val dy = y - c.y
            var nu = (dx * ca + dy * sa) / rx; var nv = (-dx * sa + dy * ca) / ry
            val m = hypot(nu, nv)
            if (m < 1e-6f) { nu = 1f; nv = 0f } else { nu /= m; nv /= m }
            val u = nu * rx; val v = nv * ry
            return Pt(c.x + u * ca - v * sa, c.y + u * sa + v * ca)
        }
        override fun handles(): List<Pt> {
            val ca = cos(rot); val sa = sin(rot)
            return listOf(c, Pt(c.x + rx * ca, c.y + rx * sa), Pt(c.x - ry * sa, c.y + ry * ca))
        }
        override fun drag(h: Int, x: Float, y: Float): Ruler = when (h) {
            0 -> Ellipse(Pt(x, y), rx, ry, rot)
            1 -> Ellipse(c, max(MIN_R, hypot(x - c.x, y - c.y)), ry, atan2(y - c.y, x - c.x))
            else -> Ellipse(c, rx, max(MIN_R, hypot(x - c.x, y - c.y)), rot)
        }
        override fun move(dx: Float, dy: Float) = Ellipse(Pt(c.x + dx, c.y + dy), rx, ry, rot)
    }

    companion object {
        const val MIN_R = 6f

        /** A sensible starting ruler for a w x h canvas, or null for OFF. */
        fun default(t: RulerType, w: Int, h: Int): Ruler? {
            val cx = w / 2f; val cy = h / 2f; val m = min(w, h).toFloat()
            return when (t) {
                RulerType.OFF -> null
                RulerType.LINE -> Line(Pt(w * 0.2f, cy), Pt(w * 0.8f, cy))
                RulerType.CIRCLE -> Circle(Pt(cx, cy), m * 0.3f)
                RulerType.ELLIPSE -> Ellipse(Pt(cx, cy), w * 0.35f, h * 0.2f, 0f)
            }
        }
    }
}
