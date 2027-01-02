package com.topz.studio.drawing

/** Writes healed pixels into a layer and returns the undo step. */
object HealOps {
    fun commit(layer: PaintLayer, x0: Int, y0: Int, w: Int, h: Int, pixels: IntArray): HistoryEntry? {
        val rec = TileRecorder(layer)
        rec.touch(x0.toFloat(), y0.toFloat(), (x0 + w).toFloat(), (y0 + h).toFloat())
        layer.bmp.setPixels(pixels, 0, w, x0, y0, w, h)
        return rec.finish()
    }
}
