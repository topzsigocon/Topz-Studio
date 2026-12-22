package com.topz.studio.vecedit

/**
 * Shape Builder support: as the finger drags across overlapping shapes, work out which regions ("faces") it touched.
 * A face is identified by its signature = the set of shapes that cover it. Pure maths, no Android.
 */
object FaceSampler {
    /** Region touched by the drag: the shapes covering it (sorted indices) and a few sample points inside it. */
    class Face(val sig: List<Int>) { val px = ArrayList<Float>(); val py = ArrayList<Float>() }

    /** Even-odd test against a flat x,y polygon. */
    fun inside(poly: FloatArray, x: Float, y: Float): Boolean {
        var c = false; val n = poly.size / 2; var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i * 2]; val yi = poly[i * 2 + 1]; val xj = poly[j * 2]; val yj = poly[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    /** Signature of a point (indices of the polygons that contain it). */
    fun signature(polys: List<FloatArray>, x: Float, y: Float): List<Int> = polys.indices.filter { inside(polys[it], x, y) }

    /**
     * [drag] is the finger path as flat x,y pairs. It is walked at about [step] spacing; every point that lies in at
     * least one shape counts. Faces come back in the order first touched.
     */
    fun touched(polys: List<FloatArray>, drag: FloatArray, step: Float): List<Face> {
        val faces = LinkedHashMap<List<Int>, Face>(); val n = drag.size / 2; if (n == 0) return emptyList()
        fun visit(x: Float, y: Float) {
            val sig = signature(polys, x, y); if (sig.isEmpty()) return
            val f = faces.getOrPut(sig) { Face(sig) }
            if (f.px.size < 12 && (f.px.isEmpty() || f.px.indices.none { kotlin.math.hypot(f.px[it] - x, f.py[it] - y) < step * 2f })) { f.px.add(x); f.py.add(y) }
        }
        visit(drag[0], drag[1])
        for (i in 1 until n) {
            val x0 = drag[(i - 1) * 2]; val y0 = drag[(i - 1) * 2 + 1]; val x1 = drag[i * 2]; val y1 = drag[i * 2 + 1]
            val len = kotlin.math.hypot(x1 - x0, y1 - y0); val k = kotlin.math.max(1, kotlin.math.ceil(len / kotlin.math.max(step, 0.01f)).toInt())
            for (s in 1..k) visit(x0 + (x1 - x0) * s / k, y0 + (y1 - y0) * s / k)
        }
        return faces.values.toList()
    }
}
