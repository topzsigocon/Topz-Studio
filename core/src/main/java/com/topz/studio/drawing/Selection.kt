package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

/**
 * The active selection: an ARGB mask (white, alpha = coverage) the size of the canvas.
 * Painting, filling, smudging and clearing only affect the selected area.
 */
class Selection(val w: Int, val h: Int) {
    enum class Mode { REPLACE, ADD, SUBTRACT }

    var mask: Bitmap? = null
        private set
    /** Outline of the selection when it is one single vector shape (rectangle, ellipse, lasso). */
    var outline: Path? = null
        private set

    val active: Boolean get() = mask != null

    /** A copy of the selection for undo: the coverage as an 8-bit alpha bitmap plus the outline. */
    class Snapshot(val alpha: Bitmap?, val outline: Path?) {
        val bytes: Long get() = alpha?.byteCount?.toLong() ?: 0L
    }

    fun capture(): Snapshot = Snapshot(mask?.extractAlpha(), outline?.let { Path(it) })

    fun restore(s: Snapshot) {
        clear()
        val a = s.alpha
        if (a != null) {
            val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(m).drawBitmap(a, 0f, 0f, Paint().apply { color = Color.WHITE })
            mask = m
        }
        outline = s.outline?.let { Path(it) }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private fun ensure(): Bitmap {
        var m = mask
        if (m == null) { m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); mask = m }
        return m
    }

    private fun prepare(mode: Mode): Canvas {
        val hadMask = mask != null
        val m = ensure()
        if (mode == Mode.REPLACE || !hadMask) { m.eraseColor(0); outline = null }
        else outline = null          // a combined selection no longer has one simple outline
        paint.blendMode = if (mode == Mode.SUBTRACT && hadMask) BlendMode.DST_OUT else BlendMode.SRC_OVER
        return Canvas(m)
    }

    fun setPath(path: Path, mode: Mode) {
        val first = mask == null || mode == Mode.REPLACE
        val c = prepare(mode)
        paint.isAntiAlias = true
        c.drawPath(path, paint)
        if (first && mode != Mode.SUBTRACT) outline = Path(path)
        dropIfBlank(mode)
    }

    fun setRegion(r: FloodRegion, mode: Mode) {
        val c = prepare(mode)
        paint.isAntiAlias = false
        r.draw(c, paint)
        paint.isAntiAlias = true
        dropIfBlank(mode)
    }

    /** Selection from a coverage picture [a] (aw x ah, 0..255 per pixel) stretched to the canvas with smooth edges. */
    fun setAlpha(a: ByteArray, aw: Int, ah: Int, mode: Mode) {
        require(aw > 0 && ah > 0 && a.size >= aw * ah) { "bad coverage size" }
        val px = IntArray(aw * ah) { ((a[it].toInt() and 255) shl 24) or 0xFFFFFF }
        val src = Bitmap.createBitmap(px, aw, ah, Bitmap.Config.ARGB_8888)
        val c = prepare(mode)
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE; blendMode = if (mode == Mode.SUBTRACT && mask != null) BlendMode.DST_OUT else BlendMode.SRC_OVER }
        c.drawBitmap(src, null, android.graphics.Rect(0, 0, w, h), p)
        src.recycle()
        outline = null
        dropIfBlank(Mode.SUBTRACT)
    }

    fun selectAll() {
        val p = Path().apply { addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW) }
        setPath(p, Mode.REPLACE)
    }

    fun invert() {
        val m = mask ?: return
        val n = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(n)
        c.drawColor(Color.WHITE)
        val p = Paint().apply { blendMode = BlendMode.DST_OUT }
        c.drawBitmap(m, 0f, 0f, p)
        m.recycle()
        mask = n; outline = null
        dropIfBlank(Mode.SUBTRACT)
    }

    private fun dropIfBlank(mode: Mode) {
        if (mode != Mode.SUBTRACT) return
        val a = toBooleanArray()
        if (a == null || a.none { it }) clear()
    }

    fun clear() { mask?.recycle(); mask = null; outline = null }

    /** True where the pixel is at least half selected, or null when there is no selection. */
    fun toBooleanArray(): BooleanArray? {
        val m = mask ?: return null
        val px = IntArray(w * h)
        m.getPixels(px, 0, w, 0, 0, w, h)
        return BooleanArray(w * h) { (px[it] ushr 24) > 127 }
    }

    /** Erase the selected pixels of [layer]. Returns the undo entry. */
    fun clearPixels(layer: PaintLayer): HistoryEntry? {
        val m = mask ?: return null
        val rec = TileRecorder(layer)
        rec.touch(0f, 0f, layer.w.toFloat(), layer.h.toFloat())
        val p = Paint().apply { blendMode = BlendMode.DST_OUT }
        Canvas(layer.bmp).drawBitmap(m, 0f, 0f, p)
        return rec.finish()
    }
}
