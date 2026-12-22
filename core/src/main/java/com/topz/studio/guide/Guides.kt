package com.topz.studio.guide

import com.topz.studio.shape.Pt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class SymMode(val key: String, val label: String) {
    OFF("off", "Off"),
    MIRROR_V("mirror_v", "Mirror left-right"),
    MIRROR_H("mirror_h", "Mirror top-bottom"),
    QUAD("quad", "Four-way"),
    RADIAL("radial", "Radial"),
    KALEIDO("kaleido", "Kaleidoscope");

    companion object {
        fun fromKey(k: String?): SymMode = values().firstOrNull { it.key == k } ?: OFF
    }
}

/**
 * Symmetry about a centre point. Copy 0 is the original; [map] gives where copy k of a point lands and [angle]
 * how a brush tip angle (degrees) turns with it. Pure Kotlin, so the geometry can be tested on a JVM.
 */
class Symmetry(val mode: SymMode, val cx: Float, val cy: Float, segments: Int = 6) {
    val n: Int = segments.coerceIn(MIN_SEGMENTS, MAX_SEGMENTS)

    val count: Int get() = when (mode) {
        SymMode.OFF -> 1
        SymMode.MIRROR_V, SymMode.MIRROR_H -> 2
        SymMode.QUAD -> 4
        SymMode.RADIAL -> n
        SymMode.KALEIDO -> 2 * n
    }

    private fun rot(x: Float, y: Float, deg: Float): Pt {
        val a = Math.toRadians(deg.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val dx = x - cx; val dy = y - cy
        return Pt(cx + dx * c - dy * s, cy + dx * s + dy * c)
    }

    fun map(k: Int, x: Float, y: Float): Pt = when (mode) {
        SymMode.OFF -> Pt(x, y)
        SymMode.MIRROR_V -> if (k == 0) Pt(x, y) else Pt(2 * cx - x, y)
        SymMode.MIRROR_H -> if (k == 0) Pt(x, y) else Pt(x, 2 * cy - y)
        SymMode.QUAD -> when (k) { 0 -> Pt(x, y); 1 -> Pt(2 * cx - x, y); 2 -> Pt(x, 2 * cy - y); else -> Pt(2 * cx - x, 2 * cy - y) }
        SymMode.RADIAL -> rot(x, y, 360f / n * k)
        SymMode.KALEIDO -> if (k < n) rot(x, y, 360f / n * k) else rot(2 * cx - x, y, 360f / n * (k - n))
    }

    /** Tip angle (degrees) of copy k when the original tip is at [deg]. */
    fun angle(k: Int, deg: Float): Float = when (mode) {
        SymMode.OFF -> deg
        SymMode.MIRROR_V, SymMode.MIRROR_H -> if (k == 0) deg else -deg
        SymMode.QUAD -> when (k) { 0 -> deg; 3 -> deg + 180f; else -> -deg }
        SymMode.RADIAL -> deg + 360f / n * k
        SymMode.KALEIDO -> if (k < n) deg + 360f / n * k else -deg + 360f / n * (k - n)
    }

    /** Axis lines to draw as a guide, each as x0, y0, x1, y1 reaching [reach] from the centre. */
    fun axes(reach: Float): List<FloatArray> = when (mode) {
        SymMode.OFF -> emptyList()
        SymMode.MIRROR_V -> listOf(floatArrayOf(cx, cy - reach, cx, cy + reach))
        SymMode.MIRROR_H -> listOf(floatArrayOf(cx - reach, cy, cx + reach, cy))
        SymMode.QUAD -> listOf(floatArrayOf(cx, cy - reach, cx, cy + reach), floatArrayOf(cx - reach, cy, cx + reach, cy))
        SymMode.RADIAL, SymMode.KALEIDO -> (0 until n).map { k ->
            val a = Math.toRadians(-90.0 + 360.0 / n * k)
            floatArrayOf(cx, cy, cx + reach * cos(a).toFloat(), cy + reach * sin(a).toFloat())
        }
    }

    companion object {
        const val MIN_SEGMENTS = 2
        const val MAX_SEGMENTS = 12
    }
}

enum class GridType(val key: String, val label: String) {
    OFF("off", "Off"), SQUARE("square", "Squares"), ISO("iso", "Isometric");

    companion object { fun fromKey(k: String?): GridType = values().firstOrNull { it.key == k } ?: OFF }
}

/** Line segments (x0, y0, x1, y1) of a guide grid clipped to a w x h canvas. */
object GridLines {
    const val MIN_SPACING = 8
    private const val MAX_LINES = 600

    fun lines(type: GridType, w: Float, h: Float, spacing: Float): List<FloatArray> {
        if (type == GridType.OFF || w <= 0f || h <= 0f) return emptyList()
        val s = max(MIN_SPACING.toFloat(), spacing)
        val out = ArrayList<FloatArray>()
        val families = if (type == GridType.SQUARE) listOf(0.0, 90.0) else listOf(90.0, 30.0, 150.0)
        for (f in families) family(f, w, h, s, out)
        return out
    }

    /** Parallel lines in direction [deg], [s] apart (measured across the lines), clipped to the canvas. */
    private fun family(deg: Double, w: Float, h: Float, s: Float, out: MutableList<FloatArray>) {
        val a = Math.toRadians(deg)
        val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
        val nx = -dy; val ny = dx
        val ps = floatArrayOf(0f, w * nx, h * ny, w * nx + h * ny)
        val lo = ps.min(); val hi = ps.max()
        val k0 = ceil(lo / s).toInt(); val k1 = floor(hi / s).toInt()
        if (k1 - k0 > MAX_LINES) return
        for (k in k0..k1) {
            val c = k * s
            val ox = nx * c; val oy = ny * c
            var t0 = -1e9f; var t1 = 1e9f
            // clip the line p = o + t d to 0..w, 0..h
            fun clip(o: Float, d: Float, size: Float): Boolean {
                if (abs(d) < 1e-6f) return o >= -1e-3f && o <= size + 1e-3f
                val ta = (0f - o) / d; val tb = (size - o) / d
                t0 = max(t0, min(ta, tb)); t1 = min(t1, max(ta, tb))
                return true
            }
            if (!clip(ox, dx, w) || !clip(oy, dy, h)) continue
            if (t1 - t0 < 1e-3f) continue
            out.add(floatArrayOf(ox + dx * t0, oy + dy * t0, ox + dx * t1, oy + dy * t1))
        }
    }
}

/** Everything the user sets in the drawing-guides dialog. */
class DrawingGuides(
    var sym: SymMode = SymMode.OFF,
    var segments: Int = 6,
    var grid: GridType = GridType.OFF,
    var gridSpacing: Int = 64,
    var showLines: Boolean = true,
    var ruler: RulerType = RulerType.OFF
) {
    /** Symmetry about the middle of a w x h canvas, or null when off. */
    fun symmetry(w: Int, h: Int): Symmetry? = if (sym == SymMode.OFF) null else Symmetry(sym, w / 2f, h / 2f, segments)

    val active: Boolean get() = sym != SymMode.OFF || grid != GridType.OFF || ruler != RulerType.OFF

    fun summary(): String {
        val parts = ArrayList<String>()
        if (sym != SymMode.OFF) parts.add(if (sym == SymMode.RADIAL || sym == SymMode.KALEIDO) "${sym.label} $segments" else sym.label)
        if (grid != GridType.OFF) parts.add(grid.label + " grid")
        if (ruler != RulerType.OFF) parts.add(ruler.label + " ruler")
        return if (parts.isEmpty()) "Off" else parts.joinToString(" + ")
    }

    fun toMap(): Map<String, String> = mapOf(
        "sym" to sym.key, "segments" to segments.toString(), "grid" to grid.key, "gridSpacing" to gridSpacing.toString(), "show" to showLines.toString(), "ruler" to ruler.key
    )

    companion object {
        val SPACINGS = listOf(16, 32, 64, 128, 256)

        fun fromMap(m: Map<String, String?>): DrawingGuides {
            val d = DrawingGuides()
            return DrawingGuides(
                sym = SymMode.fromKey(m["sym"]),
                segments = (m["segments"]?.trim()?.toIntOrNull() ?: d.segments).coerceIn(Symmetry.MIN_SEGMENTS, Symmetry.MAX_SEGMENTS),
                grid = GridType.fromKey(m["grid"]),
                gridSpacing = m["gridSpacing"]?.trim()?.toIntOrNull()?.let { v -> SPACINGS.minByOrNull { abs(it - v) } } ?: d.gridSpacing,
                showLines = m["show"]?.trim()?.lowercase()?.let { it == "true" || it == "1" } ?: d.showLines,
                ruler = RulerType.fromKey(m["ruler"])
            )
        }
    }
}
