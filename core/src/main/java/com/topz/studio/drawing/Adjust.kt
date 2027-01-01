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

    /** Curves: a lookup table per colour channel, then the master (RGB) table on top. */
    fun curves(master: IntArray, r: IntArray, g: IntArray, b: IntArray): PixelMap {
        val lr = IntArray(256) { master[r[it]] }; val lg = IntArray(256) { master[g[it]] }; val lb = IntArray(256) { master[b[it]] }
        return PixelMap { c ->
            (c and 0xFF000000.toInt()) or (lr[(c shr 16) and 255] shl 16) or (lg[(c shr 8) and 255] shl 8) or lb[c and 255]
        }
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

    /** Run [body] over [0, n) split into a few chunks on parallel threads. */
    internal fun parallel(n: Int, body: (Int, Int) -> Unit) {
        val t = min(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)
        if (t == 1 || n < 64) { body(0, n); return }
        val chunk = (n + t - 1) / t
        val threads = ArrayList<Thread>()
        var err: Throwable? = null
        for (i in 0 until t) {
            val a = i * chunk; val b = min(n, a + chunk)
            if (a >= b) break
            val th = Thread { try { body(a, b) } catch (e: Throwable) { err = e } }
            th.start(); threads.add(th)
        }
        for (th in threads) th.join()
        err?.let { throw it }
    }

    /** Horizontal box blur of radius [r] (edges repeat), rows in parallel. */
    internal fun blurH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        val inv = 65536 / div + 1
        parallel(h) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * w
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (i in -r..r) {
                    val p = src[row + min(max(i, 0), w - 1)]
                    sa += p ushr 24; sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
                }
                for (x in 0 until w) {
                    dst[row + x] = (((sa * inv) ushr 16) shl 24) or (((sr * inv) ushr 16) shl 16) or (((sg * inv) ushr 16) shl 8) or ((sb * inv) ushr 16)
                    val add = src[row + min(x + r + 1, w - 1)]; val rem = src[row + max(x - r, 0)]
                    sa += (add ushr 24) - (rem ushr 24)
                    sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                    sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                    sb += (add and 255) - (rem and 255)
                }
            }
        }
    }

    /** Vertical box blur: sweeps whole rows (cache friendly), column slabs in parallel. */
    internal fun blurV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        val inv = 65536 / div + 1
        parallel(w) { x0, x1 ->
            val n = x1 - x0
            val sa = IntArray(n); val sr = IntArray(n); val sg = IntArray(n); val sb = IntArray(n)
            for (i in -r..r) {
                val row = min(max(i, 0), h - 1) * w + x0
                for (k in 0 until n) {
                    val p = src[row + k]
                    sa[k] += p ushr 24; sr[k] += (p shr 16) and 255; sg[k] += (p shr 8) and 255; sb[k] += p and 255
                }
            }
            for (y in 0 until h) {
                val o = y * w + x0
                val addRow = min(y + r + 1, h - 1) * w + x0
                val remRow = max(y - r, 0) * w + x0
                for (k in 0 until n) {
                    dst[o + k] = (((sa[k] * inv) ushr 16) shl 24) or (((sr[k] * inv) ushr 16) shl 16) or (((sg[k] * inv) ushr 16) shl 8) or ((sb[k] * inv) ushr 16)
                    val add = src[addRow + k]; val rem = src[remRow + k]
                    sa[k] += (add ushr 24) - (rem ushr 24)
                    sr[k] += ((add shr 16) and 255) - ((rem shr 16) and 255)
                    sg[k] += ((add shr 8) and 255) - ((rem shr 8) and 255)
                    sb[k] += (add and 255) - (rem and 255)
                }
            }
        }
    }

    /**
     * Blur (three box passes) or, with [sharpen], unsharp mask of strength [amount] on non-premultiplied pixels [px] of size [bw] x [bh].
     * [coverage] (0..255 per pixel, or null) limits the change to a selection. Works in place and returns [px].
     */
    fun blurPixels(px: IntArray, bw: Int, bh: Int, radius: Int, sharpen: Boolean, amount: Float, coverage: ByteArray?): IntArray {
        premul(px)
        val keep = if (sharpen || coverage != null) px.copyOf() else null
        val tmp = IntArray(px.size)
        val r = max(1, (radius.coerceIn(1, 100) * 0.6f).toInt())
        repeat(3) { blurH(px, tmp, bw, bh, r); blurV(tmp, px, bw, bh, r) }
        if (sharpen && keep != null) {
            val k = amount
            for (i in px.indices) {
                val o = keep[i]; val b = px[i]
                val a = o ushr 24
                val or0 = (o shr 16) and 255; val og = (o shr 8) and 255; val ob = o and 255
                val nr = (or0 + k * (or0 - ((b shr 16) and 255))).roundToInt().coerceIn(0, a)
                val ng = (og + k * (og - ((b shr 8) and 255))).roundToInt().coerceIn(0, a)
                val nb = (ob + k * (ob - (b and 255))).roundToInt().coerceIn(0, a)
                px[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        if (coverage != null && keep != null) {
            for (i in px.indices) px[i] = mix(keep[i], px[i], coverage[i].toInt() and 255)
        }
        unpremul(px)
        return px
    }

    internal fun mix(o: Int, n: Int, cov: Int): Int {
        if (cov <= 0) return o
        if (cov >= 255) return n
        fun ch(sh: Int) = ((((o ushr sh) and 255) * (255 - cov) + ((n ushr sh) and 255) * cov + 127) / 255) shl sh
        return ch(24) or ch(16) or ch(8) or ch(0)
    }
}

/** Pixels computed by [AdjustSession.compute]: the full layer, or a smaller preview of it. */
class AdjustResult(val px: IntArray, val w: Int, val h: Int)

/**
 * An adjustment being previewed on a layer.
 *
 * [compute] does the heavy work from cached copies of the original pixels and may run on a background thread;
 * [show] puts a result onto the layer and must run on the UI thread. Blur-type previews are computed on a
 * smaller copy of the layer so that sliders stay responsive; the final result ([compute] with preview = false)
 * is always full resolution. Finish with [commit] (the undo entry) or [cancel].
 */
class AdjustSession(private val doc: PaintDocument, private val layer: PaintLayer) {
    private val w = layer.w
    private val h = layer.h
    private val rec = TileRecorder(layer)
    private val full = Rect(0, 0, w, h)
    private val restorePaint = Paint().apply { blendMode = BlendMode.SRC }
    private val sel = doc.selection.takeIf { it.active }?.mask
    private val orig = IntArray(w * h)
    private val cov: ByteArray?
    private var applied = false
    private var pvTmp: Bitmap? = null

    /** Preview reduction for blur-type filters (1 = full size). */
    private val div = if (w.toLong() * h <= 1_500_000L) 1 else min(6, Math.ceil(Math.sqrt(w.toDouble() * h / 800_000.0)).toInt())
    private val sw = max(1, w / div)
    private val sh = max(1, h / div)
    @Volatile private var smallPx: IntArray? = null

    init {
        rec.touch(0f, 0f, w.toFloat(), h.toFloat())
        layer.bmp.getPixels(orig, 0, w, 0, 0, w, h)
        if (sel != null) {
            val c = ByteArray(w * h)
            val row = IntArray(w)
            for (y in 0 until h) {
                sel.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) c[y * w + x] = (row[x] ushr 24).toByte()
            }
            cov = c
        } else cov = null
    }

    private fun covAt(i: Int): Int = (cov!![i].toInt() and 255)

    /** Average of div x div blocks (in premultiplied space) as a smaller non-premultiplied copy. */
    private fun small(): IntArray {
        smallPx?.let { return it }
        val out = IntArray(sw * sh)
        val n = div * div
        for (y in 0 until sh) for (x in 0 until sw) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (yy in 0 until div) {
                val row = (y * div + yy).coerceAtMost(h - 1) * w
                for (xx in 0 until div) {
                    val p = orig[row + (x * div + xx).coerceAtMost(w - 1)]
                    val pa = p ushr 24
                    a += pa; r += ((p shr 16) and 255) * pa; g += ((p shr 8) and 255) * pa; b += (p and 255) * pa
                }
            }
            out[y * sw + x] = if (a == 0) 0 else ((a / n) shl 24) or ((r / a) shl 16) or ((g / a) shl 8) or (b / a)
        }
        smallPx = out
        return out
    }

    /** Compute the result of [op]. Safe to call off the UI thread (it never touches the layer). */
    fun compute(op: AdjustOp, preview: Boolean): AdjustResult = when (op) {
        is AdjustOp.Pixel -> {
            val out = orig.copyOf()
            for (i in out.indices) {
                val o = out[i]
                if ((o ushr 24) == 0) continue
                val r = op.m.map(o)
                out[i] = if (cov == null) r else Adjust.mix(o, r, covAt(i))
            }
            AdjustResult(out, w, h)
        }
        is AdjustOp.Blur -> {
            if (w.toLong() * h > Adjust.BLUR_MAX_PIXELS) throw IllegalStateException("Canvas too large for this filter")
            if (preview && div > 1 && !op.sharpen) blur(small().copyOf(), sw, sh, max(1, op.radius / div), op, null)
            else blur(orig.copyOf(), w, h, op.radius, op, cov)
        }
    }

    private fun blur(px: IntArray, bw: Int, bh: Int, radius: Int, op: AdjustOp.Blur, coverage: ByteArray?): AdjustResult =
        AdjustResult(Adjust.blurPixels(px, bw, bh, radius, op.sharpen, op.amount, coverage), bw, bh)

    /** Result of a whole recorded Action on the layer (same size as the layer; geometry steps are skipped). Safe off the UI thread. */
    fun computeAction(steps: List<ActionStep>): AdjustResult {
        val out = ActionRunner.run(steps, orig.copyOf(), w, h, cov, geometry = false)
        return AdjustResult(out.px, out.w, out.h)
    }

    /** Put a result on the layer (UI thread). */
    fun show(r: AdjustResult) {
        applied = true
        if (r.w == w && r.h == h) {
            layer.bmp.setPixels(r.px, 0, w, 0, 0, w, h)
            return
        }
        // reduced preview: restore the original, then draw the smaller picture over it (inside the selection)
        rec.restore(Canvas(layer.bmp), full, restorePaint)
        val sb = Bitmap.createBitmap(r.px, r.w, r.h, Bitmap.Config.ARGB_8888)
        val dstRect = Rect(0, 0, w, h)
        val c = Canvas(layer.bmp)
        val up = Paint(Paint.FILTER_BITMAP_FLAG)
        if (sel == null) {
            up.blendMode = BlendMode.SRC
            c.drawBitmap(sb, null, dstRect, up)
        } else {
            var t = pvTmp
            if (t == null) { t = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); pvTmp = t }
            val tc = Canvas(t)
            tc.drawColor(0, BlendMode.CLEAR)
            tc.drawBitmap(sb, null, dstRect, up)
            tc.drawBitmap(sel, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_IN })
            c.drawBitmap(sel, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_OUT })
            c.drawBitmap(t, 0f, 0f, null)
        }
        sb.recycle()
    }

    private fun free() { pvTmp?.recycle(); pvTmp = null }

    /** Keep the result: the undo entry, or null when nothing was applied. */
    fun commit(): HistoryEntry? { free(); return if (applied) rec.finish() else null }

    fun cancel() { free(); rec.restore(Canvas(layer.bmp), full, restorePaint) }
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
            // The soft edge of a selection used to leave (1 - coverage) of the subject behind as a faint ghost outline once the
            // pixels were moved. The inner half of the soft edge is now taken out completely (coverage x 2, capped); only the outer half,
            // which is mostly background, keeps a share.
            if (sel != null) lc.drawBitmap(sel, 0f, 0f, Paint().apply {
                blendMode = BlendMode.DST_OUT
                colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 2f, 0f)))
            })
            else lc.drawColor(0, BlendMode.CLEAR)
            return TransformSession(doc, layer, fl, b, rec, sel != null)
        }
    }
}
