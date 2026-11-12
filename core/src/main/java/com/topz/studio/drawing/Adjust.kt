package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Maps one non-premultiplied ARGB pixel to another (alpha is normally left alone). */
fun interface PixelMap { fun map(c: Int): Int }

sealed class AdjustOp {
    class Pixel(val m: PixelMap) : AdjustOp()
    /** Gaussian-like blur (three box passes) or, with [sharpen], an unsharp mask of strength [amount]. */
    class Blur(val radius: Int, val sharpen: Boolean, val amount: Float) : AdjustOp()
}

/** Colour adjustments and filters. All of them work on one layer, inside the selection when there is one. */
object Adjust {
    const val BLUR_MAX_PIXELS = 10_000_000L

    private fun lutMap(lut: IntArray) = PixelMap { c ->
        (c and 0xFF000000.toInt()) or (lut[(c shr 16) and 255] shl 16) or (lut[(c shr 8) and 255] shl 8) or lut[c and 255]
    }

    /** [b], [c]: -100..100. */
    fun brightnessContrast(b: Int, c: Int): PixelMap {
        val cc = c.coerceIn(-100, 100) * 2.55f
        val f = (259f * (cc + 255f)) / (255f * (259f - cc))
        val bb = b.coerceIn(-100, 100) * 2.55f
        return lutMap(IntArray(256) { (f * (it - 128) + 128f + bb).roundToInt().coerceIn(0, 255) })
    }

    /** Levels: [black], [white] 0..255, [gammaPct] 10..500 (100 = unchanged, above 100 brightens midtones). */
    fun levels(black: Int, white: Int, gammaPct: Int): PixelMap {
        val bl = black.coerceIn(0, 254); val wh = white.coerceIn(bl + 1, 255)
        val g = 1f / (gammaPct.coerceIn(10, 500) / 100f)
        return lutMap(IntArray(256) {
            val t = ((it - bl).toFloat() / (wh - bl)).coerceIn(0f, 1f)
            (t.pow(g) * 255f).roundToInt().coerceIn(0, 255)
        })
    }

    fun invert(): PixelMap = lutMap(IntArray(256) { 255 - it })

    /** Hue rotation in degrees, saturation -100..100, lightness -100..100. */
    fun hsl(hue: Int, sat: Int, light: Int): PixelMap {
        val a = Math.toRadians(hue.toDouble())
        val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
        val s = 1f + sat.coerceIn(-100, 100) / 100f
        val l = light.coerceIn(-100, 100) / 100f
        return PixelMap { c ->
            val r = ((c shr 16) and 255).toFloat(); val g = ((c shr 8) and 255).toFloat(); val b = (c and 255).toFloat()
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val i = 0.596f * r - 0.274f * g - 0.322f * b
            val q = 0.211f * r - 0.523f * g + 0.312f * b
            val i2 = i * cs - q * sn; val q2 = i * sn + q * cs
            var r2 = y + 0.956f * i2 + 0.621f * q2
            var g2 = y - 0.272f * i2 - 0.647f * q2
            var b2 = y - 1.106f * i2 + 1.703f * q2
            val y2 = 0.299f * r2 + 0.587f * g2 + 0.114f * b2
            r2 = y2 + (r2 - y2) * s; g2 = y2 + (g2 - y2) * s; b2 = y2 + (b2 - y2) * s
            if (l > 0f) { r2 += (255f - r2) * l; g2 += (255f - g2) * l; b2 += (255f - b2) * l }
            else { r2 *= 1f + l; g2 *= 1f + l; b2 *= 1f + l }
            (c and 0xFF000000.toInt()) or
                (r2.roundToInt().coerceIn(0, 255) shl 16) or (g2.roundToInt().coerceIn(0, 255) shl 8) or b2.roundToInt().coerceIn(0, 255)
        }
    }

    internal fun premul(px: IntArray) {
        for (i in px.indices) {
            val c = px[i]; val a = c ushr 24
            if (a == 255) continue
            if (a == 0) { px[i] = 0; continue }
            px[i] = (a shl 24) or ((((c shr 16) and 255) * a + 127) / 255 shl 16) or ((((c shr 8) and 255) * a + 127) / 255 shl 8) or
                (((c and 255) * a + 127) / 255)
        }
    }

    internal fun unpremul(px: IntArray) {
        for (i in px.indices) {
            val c = px[i]; val a = c ushr 24
            if (a == 255 || a == 0) continue
            px[i] = (a shl 24) or (min(255, ((c shr 16) and 255) * 255 / a) shl 16) or (min(255, ((c shr 8) and 255) * 255 / a) shl 8) or
                min(255, (c and 255) * 255 / a)
        }
    }

    /** Horizontal box blur of radius [r] (edges repeat). */
    internal fun blurH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[row + min(max(i, 0), w - 1)]
                sa += p ushr 24; sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
            }
            for (x in 0 until w) {
                dst[row + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[row + min(x + r + 1, w - 1)]; val rem = src[row + max(x - r, 0)]
                sa += (add ushr 24) - (rem ushr 24)
                sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }

    internal fun blurV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[min(max(i, 0), h - 1) * w + x]
                sa += p ushr 24; sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[min(y + r + 1, h - 1) * w + x]; val rem = src[max(y - r, 0) * w + x]
                sa += (add ushr 24) - (rem ushr 24)
                sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }

    internal fun mix(o: Int, n: Int, cov: Int): Int {
        if (cov <= 0) return o
        if (cov >= 255) return n
        fun ch(sh: Int) = ((((o ushr sh) and 255) * (255 - cov) + ((n ushr sh) and 255) * cov + 127) / 255) shl sh
        return ch(24) or ch(16) or ch(8) or ch(0)
    }
}

/**
 * An adjustment being previewed on a layer. [apply] can be called again and again with new settings (it always
 * starts from the original pixels); then either [commit] (returns the undo entry) or [cancel].
 */
class AdjustSession(private val doc: PaintDocument, private val layer: PaintLayer) {
    private val w = layer.w
    private val h = layer.h
    private val rec = TileRecorder(layer)
    private val full = Rect(0, 0, w, h)
    private val restorePaint = Paint().apply { blendMode = BlendMode.SRC }
    private val sel = doc.selection.takeIf { it.active }?.mask
    private var applied = false

    init { rec.touch(0f, 0f, w.toFloat(), h.toFloat()) }

    fun apply(op: AdjustOp) {
        rec.restore(Canvas(layer.bmp), full, restorePaint)
        applied = true
        when (op) {
            is AdjustOp.Pixel -> pixel(op.m)
            is AdjustOp.Blur -> blur(op)
        }
    }

    private fun pixel(m: PixelMap) {
        val rows = max(1, 262144 / w)
        val px = IntArray(w * rows)
        val sp = if (sel != null) IntArray(w * rows) else null
        var y = 0
        while (y < h) {
            val n = min(rows, h - y)
            layer.bmp.getPixels(px, 0, w, 0, y, w, n)
            if (sp != null) sel?.getPixels(sp, 0, w, 0, y, w, n)
            for (i in 0 until w * n) {
                val o = px[i]
                if ((o ushr 24) == 0) continue
                val r = m.map(o)
                px[i] = if (sp == null) r else Adjust.mix(o, r, sp[i] ushr 24)
            }
            layer.bmp.setPixels(px, 0, w, 0, y, w, n)
            y += n
        }
    }

    private fun blur(op: AdjustOp.Blur) {
        if (w.toLong() * h > Adjust.BLUR_MAX_PIXELS) throw IllegalStateException("Canvas too large for this filter")
        val n = w * h
        val px = IntArray(n)
        layer.bmp.getPixels(px, 0, w, 0, 0, w, h)
        Adjust.premul(px)
        val orig = if (op.sharpen || sel != null) px.copyOf() else null
        val tmp = IntArray(n)
        val r = max(1, (op.radius.coerceIn(1, 100) * 0.6f).toInt())
        repeat(3) { Adjust.blurH(px, tmp, w, h, r); Adjust.blurV(tmp, px, w, h, r) }
        if (op.sharpen && orig != null) {
            val k = op.amount
            for (i in 0 until n) {
                val o = orig[i]; val b = px[i]
                val a = o ushr 24
                val or0 = (o shr 16) and 255; val og = (o shr 8) and 255; val ob = o and 255
                val nr = (or0 + k * (or0 - ((b shr 16) and 255))).roundToInt().coerceIn(0, a)
                val ng = (og + k * (og - ((b shr 8) and 255))).roundToInt().coerceIn(0, a)
                val nb = (ob + k * (ob - (b and 255))).roundToInt().coerceIn(0, a)
                px[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        if (sel != null && orig != null) {
            val rows = max(1, 262144 / w)
            val sp = IntArray(w * rows)
            var y = 0
            while (y < h) {
                val rn = min(rows, h - y)
                sel.getPixels(sp, 0, w, 0, y, w, rn)
                for (i in 0 until w * rn) { val idx = y * w + i; px[idx] = Adjust.mix(orig[idx], px[idx], sp[i] ushr 24) }
                y += rn
            }
        }
        Adjust.unpremul(px)
        layer.bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    /** Keep the result: the undo entry, or null when nothing was applied. */
    fun commit(): HistoryEntry? = if (applied) rec.finish() else null

    fun cancel() { rec.restore(Canvas(layer.bmp), full, restorePaint) }
}

/**
 * Move / scale / rotate / flip the pixels of a layer (the selected pixels when there is a selection).
 * The pixels are lifted out of the layer into [floating]; [commit] draws them back with the current transform.
 */
class TransformSession private constructor(
    private val doc: PaintDocument,
    val layer: PaintLayer,
    val floating: Bitmap,
    val bounds: Rect,
    private val rec: TileRecorder,
    val hadSelection: Boolean
) {
    var tx = 0f
    var ty = 0f
    var scale = 1f
    var rot = 0f
    var flipH = false
    var flipV = false

    /** Maps floating-bitmap coordinates to canvas coordinates. */
    fun matrix(): Matrix {
        val m = Matrix()
        val bw = bounds.width().toFloat(); val bh = bounds.height().toFloat()
        m.postTranslate(-bw / 2f, -bh / 2f)
        m.postScale((if (flipH) -1f else 1f) * scale, (if (flipV) -1f else 1f) * scale)
        m.postRotate(rot)
        m.postTranslate(bounds.exactCenterX() + tx, bounds.exactCenterY() + ty)
        return m
    }

    fun commit(): HistoryEntry? {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val c = Canvas(layer.bmp)
        c.save(); c.concat(matrix()); c.drawBitmap(floating, 0f, 0f, p); c.restore()
        val e = rec.finish()
        floating.recycle()
        return e
    }

    /** Put everything back as it was before the lift. */
    fun cancel() {
        rec.finish()?.undo()
        floating.recycle()
    }

    companion object {
        /** Lift the pixels. Returns null when there is nothing to transform. */
        fun begin(doc: PaintDocument, layer: PaintLayer): TransformSession? {
            val w = layer.w; val h = layer.h
            val sel = doc.selection.takeIf { it.active }?.mask
            var b = Rect(0, 0, w, h)
            if (sel != null) {
                var l = w; var t = h; var r = -1; var bt = -1
                val row = IntArray(w)
                for (y in 0 until h) {
                    sel.getPixels(row, 0, w, 0, y, w, 1)
                    var x0 = -1; var x1 = -1
                    for (x in 0 until w) if ((row[x] ushr 24) > 0) { if (x0 < 0) x0 = x; x1 = x }
                    if (x0 >= 0) { if (x0 < l) l = x0; if (x1 > r) r = x1; if (y < t) t = y; bt = y }
                }
                if (r < 0) return null
                b = Rect(l, t, r + 1, bt + 1)
            }
            val rec = TileRecorder(layer)
            rec.touch(0f, 0f, w.toFloat(), h.toFloat())
            val fl = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888)
            val fc = Canvas(fl)
            fc.drawBitmap(layer.bmp, -b.left.toFloat(), -b.top.toFloat(), null)
            val inP = Paint().apply { blendMode = BlendMode.DST_IN }
            if (sel != null) fc.drawBitmap(sel, -b.left.toFloat(), -b.top.toFloat(), inP)
            val lc = Canvas(layer.bmp)
            if (sel != null) lc.drawBitmap(sel, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_OUT })
            else lc.drawColor(0, BlendMode.CLEAR)
            return TransformSession(doc, layer, fl, b, rec, sel != null)
        }
    }
}
