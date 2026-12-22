package com.topz.studio.drawing

import android.graphics.BlendMode
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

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

/** Flood fill on one layer: paint bucket and magic wand. The colours can be read from another picture (reference layer, flattened image). */
object FloodFill {
    const val MAX_PIXELS = 36_000_000L

    /**
     * Region of similar colour around ([sx],[sy]), grown by [expand] pixels. The colours come from [source]
     * (same size as the layer; the layer's own pixels when null).
     */
    fun region(layer: PaintLayer, sx: Int, sy: Int, tolerance: Int, allowed: BooleanArray?, source: Bitmap? = null, expand: Int = 0): FloodRegion? {
        val w = layer.w; val h = layer.h
        if (sx !in 0 until w || sy !in 0 until h || w.toLong() * h > MAX_PIXELS) return null
        val bmp = if (source != null && source.width == w && source.height == h) source else layer.bmp
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val r = FloodCore.region(px, w, h, sx, sy, tolerance, allowed) ?: return null
        val g = if (expand > 0) FloodCore.expand(r, w, h, expand.coerceAtMost(32), allowed) else r
        return FloodRegion(g.runs, g.used, g.minX, g.minY, g.maxX, g.maxY)
    }

    /**
     * Fill the region around ([sx],[sy]) with [color] (opaque). Returns the undo entry, or null when
     * nothing changed or the canvas is too large. With alpha lock the fill keeps each pixel's alpha.
     */
    fun fill(layer: PaintLayer, sx: Int, sy: Int, color: Int, tolerance: Int, allowed: BooleanArray? = null, source: Bitmap? = null, expand: Int = 0): HistoryEntry? {
        val reg = region(layer, sx, sy, tolerance, allowed, source, expand) ?: return null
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
