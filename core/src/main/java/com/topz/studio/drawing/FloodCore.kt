package com.topz.studio.drawing

import kotlin.math.abs

/** Horizontal runs (y, left, right) of a region and their bounding box. Pure data, no Android types. */
class Runs(val runs: IntArray, val used: Int, val minX: Int, val minY: Int, val maxX: Int, val maxY: Int)

/**
 * The flood-fill maths on a plain array of ARGB pixels (so it can be tested on a JVM and can read ANY pixel source:
 * the layer itself, a reference layer or the flattened picture).
 */
object FloodCore {
    private class IntStack {
        var a = IntArray(1024)
        var n = 0
        fun push(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun pop(): Int = a[--n]
    }

    fun near(a: Int, b: Int, t: Int): Boolean =
        abs((a ushr 24) - (b ushr 24)) <= t &&
            abs(((a shr 16) and 255) - ((b shr 16) and 255)) <= t &&
            abs(((a shr 8) and 255) - ((b shr 8) and 255)) <= t &&
            abs((a and 255) - (b and 255)) <= t

    /** Region of similar colour around ([sx],[sy]) in [px] (w x h); pixels where [allowed] is false are never included. */
    fun region(px: IntArray, w: Int, h: Int, sx: Int, sy: Int, tolerance: Int, allowed: BooleanArray?): Runs? {
        if (w <= 0 || h <= 0 || px.size < w * h || sx !in 0 until w || sy !in 0 until h) return null
        if (allowed != null && !allowed[sy * w + sx]) return null
        val target = px[sy * w + sx]
        val t = tolerance.coerceIn(0, 255)
        val seen = BooleanArray(w * h)
        val stack = IntStack()
        val runs = IntStack()
        stack.push(sy * w + sx)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        while (stack.n > 0) {
            val p = stack.pop()
            if (seen[p] || (allowed != null && !allowed[p]) || !near(px[p], target, t)) continue
            val y = p / w; val x = p % w; val row = y * w
            var l = x
            while (l > 0 && !seen[row + l - 1] && (allowed == null || allowed[row + l - 1]) && near(px[row + l - 1], target, t)) l--
            var r = x
            while (r < w - 1 && !seen[row + r + 1] && (allowed == null || allowed[row + r + 1]) && near(px[row + r + 1], target, t)) r++
            for (i in l..r) seen[row + i] = true
            runs.push(y); runs.push(l); runs.push(r)
            if (l < minX) minX = l
            if (r > maxX) maxX = r
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            for (k in 0..1) {
                val ny = if (k == 0) y - 1 else y + 1
                if (ny < 0 || ny >= h) continue
                val nrow = ny * w
                var i = l
                while (i <= r) {
                    val q = nrow + i
                    if (!seen[q] && (allowed == null || allowed[q]) && near(px[q], target, t)) {
                        stack.push(q)
                        while (i <= r && !seen[nrow + i] && (allowed == null || allowed[nrow + i]) && near(px[nrow + i], target, t)) i++
                    } else i++
                }
            }
        }
        if (maxX < 0) return null
        return Runs(runs.a, runs.n, minX, minY, maxX, maxY)
    }

    fun toMask(r: Runs, w: Int, h: Int): BooleanArray {
        val m = BooleanArray(w * h)
        var i = 0
        while (i < r.used) {
            val row = r.runs[i] * w
            for (x in r.runs[i + 1]..r.runs[i + 2]) m[row + x] = true
            i += 3
        }
        return m
    }

    fun fromMask(m: BooleanArray, w: Int, h: Int): Runs? {
        val runs = IntStack()
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            var x = 0
            while (x < w) {
                if (!m[row + x]) { x++; continue }
                val l = x
                while (x < w && m[row + x]) x++
                val r = x - 1
                runs.push(y); runs.push(l); runs.push(r)
                if (l < minX) minX = l
                if (r > maxX) maxX = r
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return if (maxX < 0) null else Runs(runs.a, runs.n, minX, minY, maxX, maxY)
    }

    /**
     * Grow a region by [n] pixels in every direction (a square reach), so a fill under line art covers the soft edge of the lines.
     * Never grows into pixels where [allowed] is false.
     */
    fun expand(r: Runs, w: Int, h: Int, n: Int, allowed: BooleanArray?): Runs {
        if (n <= 0) return r
        val src = toMask(r, w, h)
        val a = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var last = -1_000_000
            for (x in 0 until w) { if (src[row + x]) last = x; if (x - last <= n) a[row + x] = true }
            var next = 1_000_000
            for (x in w - 1 downTo 0) { if (src[row + x]) next = x; if (next - x <= n) a[row + x] = true }
        }
        val b = BooleanArray(w * h)
        for (x in 0 until w) {
            var last = -1_000_000
            for (y in 0 until h) { if (a[y * w + x]) last = y; if (y - last <= n) b[y * w + x] = true }
            var next = 1_000_000
            for (y in h - 1 downTo 0) { if (a[y * w + x]) next = y; if (next - y <= n) b[y * w + x] = true }
        }
        if (allowed != null) for (i in b.indices) if (!allowed[i]) b[i] = false
        return fromMask(b, w, h) ?: r
    }
}
