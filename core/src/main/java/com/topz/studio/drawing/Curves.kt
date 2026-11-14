package com.topz.studio.drawing

/** Tone curves: a smooth, monotone curve through control points, turned into a 256-entry lookup table. */
object Curves {
    /**
     * [xs] strictly ascending (0..255), [ys] 0..255, at least 2 points. Monotone cubic (Fritsch-Carlson) so a curve
     * through rising points never overshoots; outside the first / last point the curve stays flat.
     */
    fun lut(xs: FloatArray, ys: FloatArray): IntArray {
        val n = xs.size
        require(n >= 2 && ys.size == n)
        val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / maxOf(1e-6f, xs[it + 1] - xs[it]) }
        val m = FloatArray(n)
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for (k in 1 until n - 1) m[k] = if (d[k - 1] * d[k] <= 0f) 0f else (d[k - 1] + d[k]) / 2f
        for (k in 0 until n - 1) {
            if (d[k] == 0f) { m[k] = 0f; m[k + 1] = 0f; continue }
            val a = m[k] / d[k]; val b = m[k + 1] / d[k]
            val s = a * a + b * b
            if (s > 9f) { val t = 3f / kotlin.math.sqrt(s); m[k] = t * a * d[k]; m[k + 1] = t * b * d[k] }
        }
        val out = IntArray(256)
        var seg = 0
        for (x in 0..255) {
            val fx = x.toFloat()
            val y = when {
                fx <= xs[0] -> ys[0]
                fx >= xs[n - 1] -> ys[n - 1]
                else -> {
                    while (seg < n - 2 && fx > xs[seg + 1]) seg++
                    val h = xs[seg + 1] - xs[seg]
                    val t = (fx - xs[seg]) / h
                    val t2 = t * t; val t3 = t2 * t
                    (2 * t3 - 3 * t2 + 1) * ys[seg] + (t3 - 2 * t2 + t) * h * m[seg] +
                        (-2 * t3 + 3 * t2) * ys[seg + 1] + (t3 - t2) * h * m[seg + 1]
                }
            }
            out[x] = Math.round(y).coerceIn(0, 255)
        }
        return out
    }
}
