package com.topz.studio.vecedit

import kotlin.math.abs
import kotlin.math.sqrt

/** "Select same" and "Select by colour" logic, on plain data so it can be tested without Android. */
object SelectOps {
    enum class Mode { FILL, STROKE, FILL_AND_STROKE, STROKE_WIDTH, OPACITY, KIND, LAYER, ANY_COLOUR }

    /** What matters about an object when comparing: a null fill / stroke means "none". */
    class Sig(val fill: Int?, val stroke: Int?, val strokeW: Float, val alpha: Float, val kind: Int, val layer: Int)

    /** Perceptual-ish RGB distance (the "redmean" approximation), 0 = identical, 1 = black against white. */
    fun distance(a: Int, b: Int): Float {
        val r1 = (a shr 16) and 255; val g1 = (a shr 8) and 255; val b1 = a and 255
        val r2 = (b shr 16) and 255; val g2 = (b shr 8) and 255; val b2 = b and 255
        val rm = (r1 + r2) / 2f; val dr = (r1 - r2).toFloat(); val dg = (g1 - g2).toFloat(); val db = (b1 - b2).toFloat()
        val d = sqrt((2f + rm / 256f) * dr * dr + 4f * dg * dg + (2f + (255f - rm) / 256f) * db * db)
        return (d / 765f).coerceIn(0f, 1f)
    }

    /** Same colour within [tol] (0..1); two "none" values match, "none" never matches a colour. */
    fun same(a: Int?, b: Int?, tol: Float): Boolean = if (a == null || b == null) a == null && b == null else distance(a, b) <= tol + 1e-6f

    fun matches(ref: Sig, o: Sig, mode: Mode, tol: Float): Boolean = when (mode) {
        Mode.FILL -> same(ref.fill, o.fill, tol)
        Mode.STROKE -> same(ref.stroke, o.stroke, tol)
        Mode.FILL_AND_STROKE -> same(ref.fill, o.fill, tol) && same(ref.stroke, o.stroke, tol)
        Mode.STROKE_WIDTH -> o.stroke != null && ref.stroke != null && abs(ref.strokeW - o.strokeW) <= 0.005f + tol * 2f
        Mode.OPACITY -> abs(ref.alpha - o.alpha) <= 0.01f + tol
        Mode.KIND -> ref.kind == o.kind
        Mode.LAYER -> ref.layer == o.layer
        Mode.ANY_COLOUR -> false
    }

    /** Indices of every object that matches [ref] under [mode]. */
    fun selectSame(all: List<Sig>, ref: Sig, mode: Mode, tol: Float): List<Int> = all.indices.filter { matches(ref, all[it], mode, tol) }

    /** Indices of objects whose fill or outline is within [tol] of [colour]. */
    fun selectByColour(all: List<Sig>, colour: Int, tol: Float): List<Int> =
        all.indices.filter { val s = all[it]; (s.fill != null && distance(s.fill, colour) <= tol + 1e-6f) || (s.stroke != null && distance(s.stroke, colour) <= tol + 1e-6f) }

    /** Indices not in [chosen], in order. */
    fun invert(total: Int, chosen: Collection<Int>): List<Int> { val s = chosen.toHashSet(); return (0 until total).filter { it !in s } }
}
