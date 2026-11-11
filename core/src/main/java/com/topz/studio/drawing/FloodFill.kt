package com.topz.studio.drawing

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs

/** A region found by [FloodFill.region]: horizontal runs (y, left, right) and their bounding box. */
class FloodRegion(val runs: IntArray, val used: Int, val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
    fun draw(c: Canvas, p: Paint) {
        var i = 0
        while (i < used) {
            val y = runs[i]; val l = runs[i + 1]; val r = runs[i + 2]
            c.drawRect(l.toFloat(), y.toFloat(), (r + 1).toFloat(), (y + 1).toFloat(), p)
            i += 3
        }
    }
}

/** Scanline flood fill on one layer (colour similarity within a tolerance): paint bucket and magic wand. */
object FloodFill {
    const val MAX_PIXELS = 36_000_000L

    private class IntStack {
        var a = IntArray(1024)
        var n = 0
        fun push(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun pop(): Int = a[--n]
    }

    private fun near(a: Int, b: Int, t: Int): Boolean =
        abs((a ushr 24) - (b ushr 24)) <= t &&
            abs(((a shr 16) and 255) - ((b shr 16) and 255)) <= t &&
            abs(((a shr 8) and 255) - ((b shr 8) and 255)) <= t &&
            abs((a and 255) - (b and 255)) <= t

    /** Region of similar colour around ([sx],[sy]); pixels where [allowed] is false are never included. */
    fun region(layer: PaintLayer, sx: Int, sy: Int, tolerance: Int, allowed: BooleanArray?): FloodRegion? {
        val w = layer.w; val h = layer.h
        if (sx !in 0 until w || sy !in 0 until h || w.toLong() * h > MAX_PIXELS) return null
        if (allowed != null && !allowed[sy * w + sx]) return null
        val px = IntArray(w * h)
        layer.bmp.getPixels(px, 0, w, 0, 0, w, h)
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
        return FloodRegion(runs.a, runs.n, minX, minY, maxX, maxY)
    }

    /**
     * Fill the region around ([sx],[sy]) with [color] (opaque). Returns the undo entry, or null when
     * nothing changed or the canvas is too large. With alpha lock the fill keeps each pixel's alpha.
     */
    fun fill(layer: PaintLayer, sx: Int, sy: Int, color: Int, tolerance: Int, allowed: BooleanArray? = null): HistoryEntry? {
        val reg = region(layer, sx, sy, tolerance, allowed) ?: return null
        val rec = TileRecorder(layer)
        rec.touch(reg.minX.toFloat(), reg.minY.toFloat(), (reg.maxX + 1).toFloat(), (reg.maxY + 1).toFloat())
        val paint = Paint().apply {
            isAntiAlias = false
            this.color = color or 0xFF000000.toInt()
            blendMode = if (layer.alphaLock) BlendMode.SRC_ATOP else BlendMode.SRC
        }
        reg.draw(Canvas(layer.bmp), paint)
        return rec.finish()
    }
}
