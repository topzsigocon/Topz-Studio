package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import java.util.Random
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import com.topz.studio.guide.Symmetry

private const val TILE = 128

internal fun grab(src: Bitmap, r: Rect): Bitmap {
    val b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
    Canvas(b).drawBitmap(src, r, Rect(0, 0, r.width(), r.height()), null)
    return b
}

/** Undo data of one operation: the 128px tiles of the layer as they were before it (swapped on undo/redo). */
class TileEntry(private val layer: PaintLayer, private val tiles: HashMap<Int, Bitmap>) : HistoryEntry {
    private val cols = (layer.w + TILE - 1) / TILE
    private val replace = Paint().apply { blendMode = BlendMode.SRC }

    override val bytes: Long get() { var t = 0L; for (b in tiles.values) t += b.byteCount.toLong(); return t }

    private fun rectOf(key: Int): Rect {
        val tx = key % cols; val ty = key / cols
        return Rect(tx * TILE, ty * TILE, min(layer.w, (tx + 1) * TILE), min(layer.h, (ty + 1) * TILE))
    }

    private fun swap() {
        val c = Canvas(layer.bmp)
        for (e in tiles.entries) {
            val r = rectOf(e.key)
            val current = grab(layer.bmp, r)
            c.drawBitmap(e.value, r.left.toFloat(), r.top.toFloat(), replace)
            e.setValue(current)
        }
    }

    override fun undo() = swap()
    override fun redo() = swap()
}

/** Copy-on-write recorder: saves each tile the first time something touches it. */
internal class TileRecorder(private val layer: PaintLayer, private val enabled: Boolean = true) {
    private val cols = (layer.w + TILE - 1) / TILE
    private val rows = (layer.h + TILE - 1) / TILE
    private val saved = HashMap<Int, Bitmap>()

    fun touch(l: Float, t: Float, r: Float, b: Float) {
        if (!enabled) return
        val tx0 = max(0, floor(l / TILE).toInt()); val tx1 = min(cols - 1, floor(r / TILE).toInt())
        val ty0 = max(0, floor(t / TILE).toInt()); val ty1 = min(rows - 1, floor(b / TILE).toInt())
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val key = ty * cols + tx
            if (!saved.containsKey(key)) {
                val rect = Rect(tx * TILE, ty * TILE, min(layer.w, (tx + 1) * TILE), min(layer.h, (ty + 1) * TILE))
                saved[key] = grab(layer.bmp, rect)
            }
        }
    }

    /** Draw the saved ("before") pixels that lie inside [r] back into [c] (which must draw into the layer). */
    fun restore(c: Canvas, r: Rect, p: Paint) {
        if (r.isEmpty) return
        val tx0 = max(0, r.left / TILE); val tx1 = min(cols - 1, (r.right - 1) / TILE)
        val ty0 = max(0, r.top / TILE); val ty1 = min(rows - 1, (r.bottom - 1) / TILE)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            val bmp = saved[ty * cols + tx] ?: continue
            val tl = tx * TILE; val tt = ty * TILE
            val il = max(r.left, tl); val iT = max(r.top, tt)
            val ir = min(r.right, tl + bmp.width); val ib = min(r.bottom, tt + bmp.height)
            if (ir <= il || ib <= iT) continue
            c.drawBitmap(bmp, Rect(il - tl, iT - tt, ir - tl, ib - tt), Rect(il, iT, ir, ib), p)
        }
    }

    fun finish(): HistoryEntry? = if (saved.isEmpty()) null else TileEntry(layer, saved)
}

/** What a stroke may use besides its layer: the shared stroke buffer and the active selection. */
class StrokeSurface(val buffer: Bitmap?, val selection: Selection?)

/**
 * Paints one stroke into a layer.
 *  - stabilization (input lag filter), streamline (pressure smoothing) and quadratic path smoothing
 *  - spacing-based dabs with pressure -> size / opacity, tilt shading, roundness, angle, scatter, jitter
 *  - stroke buffer: dabs accumulate in a buffer that is composited at the brush opacity, so overlaps do not
 *    exceed the opacity (flow = per dab strength); grain textures and the selection mask are applied at composite time
 *  - wet colour mixing, eraser (DST_OUT), alpha lock (SRC_ATOP), pixel brush and smudge (carried pickup)
 * Without a buffer (huge canvases) dabs go straight into the layer and the opacity acts per dab.
 */
class StrokeRenderer(
    private val layer: PaintLayer,
    private val brush: Brush,
    color: Int,
    surface: StrokeSurface = StrokeSurface(null, null),
    /** Paint mirrored / rotated copies of every dab (not for smudge). */
    private val symmetry: Symmetry? = null,
    /** Clone stamp: the source is this far from where the dab lands (canvas pixels). */
    private val cloneDx: Float = 0f,
    private val cloneDy: Float = 0f,
    /** False when a vector brush layer is only being re-rendered: no undo tiles and nothing is recorded. */
    history: Boolean = true,
    /** Fixed seed of the random grain offset, so a replayed stroke looks the same. */
    grainSeed: Long? = null
) {
    private val rec = TileRecorder(layer, history)
    private val strokeColor = color
    private val seed: Long = grainSeed ?: System.nanoTime()
    /** Input samples of the stroke (x, y, pressure, tilt, azimuth), kept when the layer is a vector brush layer. */
    private val track: ArrayList<Float>? = if (history && layer.vb != null) ArrayList(512) else null
    private val sel: Selection? = surface.selection?.takeIf { it.active }
    /** Smudge and retouch dabs work directly on the layer pixels (no stroke buffer, no tip image). */
    private val direct = brush.smudge || brush.retouch > 0
    private val buf: Bitmap? = if (direct) null else surface.buffer
    private val layerCanvas = Canvas(layer.bmp)
    private val dst: Canvas = Canvas(buf ?: layer.bmp)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(7)
    private val grainOx: Float
    private val grainOy: Float
    private val base: Int = if (brush.eraser) Color.BLACK else (color or 0xFF000000.toInt())
    private var cur: Int = base
    private var filterColor = 0
    private var hasFilter = false
    private val hd = brush.hardness.coerceIn(0f, 0.98f)
    private val tipBmp: Bitmap? = if (!brush.pixel && !direct) TipStore.get(brush.tipId) else null
    private val tipRect = RectF(-1f, -1f, 1f, 1f)
    private val soft: RadialGradient? =
        if (tipBmp == null && brush.hardness < 0.98f && !brush.pixel && !direct)
            RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, Color.WHITE, 0x00FFFFFF), floatArrayOf(0f, hd, 1f), Shader.TileMode.CLAMP)
        else null

    private val grainBmp: Bitmap? = if (buf != null) Grain.bitmap(brush.grain, brush.grainStrength, brush.grainId) else null
    private val grainShader: BitmapShader? = grainBmp?.let { BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    private val grainPaint = Paint().apply { blendMode = BlendMode.DST_IN }
    private val srcPaint = Paint().apply { blendMode = BlendMode.SRC }
    private val inPaint = Paint().apply { blendMode = BlendMode.DST_IN }
    private val clearPaint = Paint().apply { blendMode = BlendMode.CLEAR }
    private val comp = Paint()
    private val gm = Matrix()
    private var tmp: Bitmap? = null

    // path state
    private var sx = 0f; private var sy = 0f; private var sp = 1f; private var st = 0f
    private var px = 0f; private var py = 0f          // last filtered point (control point of the next curve)
    private var mx = 0f; private var my = 0f          // last midpoint (start of the next curve)
    private var wx = 0f; private var wy = 0f; private var wp = 1f; private var wt = 0f
    private var carry = 0f
    private var started = false
    private var lastDir = 0f
    private var travel = 0f

    private val dirty = Rect(); private var hasDirty = false
    private val all = Rect(); private var hasAll = false
    private var pendingComposited = false

    // smudge state
    private var sS = 0
    private var pick: Bitmap? = null
    private var next: Bitmap? = null
    private var curB: Bitmap? = null
    private var stamp: Bitmap? = null
    private var pickReady = false
    private val maskPaint = Paint().apply { blendMode = BlendMode.DST_IN }
    private val carryPaint = Paint()
    private val maskShader = RadialGradient(
        0f, 0f, 1f, intArrayOf(Color.WHITE, Color.WHITE, 0x00FFFFFF),
        floatArrayOf(0f, min(brush.hardness.coerceIn(0f, 1f), 0.97f), 1f), Shader.TileMode.CLAMP
    )

    init {
        if (brush.grainRandom) {
            val g = Random(seed)
            grainOx = g.nextFloat() * 256f; grainOy = g.nextFloat() * 256f
        } else { grainOx = 0f; grainOy = 0f }
        paint.shader = soft
        if (brush.pixel) paint.isAntiAlias = false
        if (tipBmp != null) paint.isFilterBitmap = true
        paint.blendMode = when {
            buf != null -> BlendMode.SRC_OVER
            brush.eraser -> BlendMode.DST_OUT
            layer.alphaLock -> BlendMode.SRC_ATOP
            else -> BlendMode.SRC_OVER
        }
    }

    // ---- dabs ----------------------------------------------------------------

    private fun curve(p: Float): Float =
        if (brush.pressureCurve == 1f) p else p.coerceIn(0f, 1f).pow(brush.pressureCurve.coerceIn(0.3f, 3f))

    private fun diameter(p: Float): Float {
        val f = if (brush.pressureSize) brush.minSize + (1f - brush.minSize) * curve(p) else 1f
        return max(1f, brush.size * f)
    }

    private fun mark(l: Float, t: Float, r: Float, b: Float) {
        val il = max(0, floor(l).toInt()); val iTop = max(0, floor(t).toInt())
        val ir = min(layer.w, ceil(r).toInt()); val ib = min(layer.h, ceil(b).toInt())
        if (ir <= il || ib <= iTop) return
        if (hasDirty) dirty.union(il, iTop, ir, ib) else { dirty.set(il, iTop, ir, ib); hasDirty = true }
        if (hasAll) all.union(il, iTop, ir, ib) else { all.set(il, iTop, ir, ib); hasAll = true }
        pendingComposited = false
    }

    private fun lerp(a: Int, b: Int, k: Float): Int = (a + (b - a) * k).roundToInt().coerceIn(0, 255)

    private fun applyColor(c: Int = cur) {
        if (soft != null || tipBmp != null) {
            if (!hasFilter || filterColor != c) {
                paint.colorFilter = PorterDuffColorFilter(c or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN)
                filterColor = c; hasFilter = true
            }
        } else {
            paint.color = c
        }
    }

    /** One placed dab, kept so the end of the stroke can be redrawn smaller (end taper). */
    private class Placed(val x: Float, val y: Float, val d: Float, val round: Float, val ang: Float, val a: Float, val color: Int, val travel: Float)
    private val placed = ArrayList<Placed>()
    private val recordDabs = brush.taperEnd > 0f && buf != null && !brush.pixel && !direct

    private fun drawDab(x: Float, y: Float, d: Float, round: Float, ang: Float, a: Float, color: Int) {
        val r = d / 2f
        applyColor(color)
        paint.alpha = (255f * a.coerceIn(0.004f, 1f)).roundToInt().coerceIn(1, 255)
        val ext = r + 2f
        rec.touch(x - ext, y - ext, x + ext, y + ext)
        dst.save()
        dst.translate(x, y)
        dst.rotate(ang)
        dst.scale(r, r * round)
        if (tipBmp != null) dst.drawBitmap(tipBmp, null, tipRect, paint) else dst.drawCircle(0f, 0f, 1f, paint)
        dst.restore()
        mark(x - ext, y - ext, x + ext, y + ext)
    }

    /** Redraw the last part of the stroke with shrinking dabs. Only for buffered strokes of normal brushes. */
    private fun applyEndTaper() {
        val b = buf ?: return
        if (!recordDabs || placed.isEmpty()) return
        val total = travel
        val len = max(1f, brush.taperEnd * brush.size * 8f)
        val from = total - len
        var k0 = placed.size
        for (i in placed.indices) if (placed[i].travel >= from) { k0 = i; break }
        if (k0 >= placed.size) return
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var bt = -Float.MAX_VALUE
        for (i in k0 until placed.size) {
            val q = placed[i]; val e = q.d / 2f + 2f
            if (q.x - e < l) l = q.x - e
            if (q.y - e < t) t = q.y - e
            if (q.x + e > r) r = q.x + e
            if (q.y + e > bt) bt = q.y + e
        }
        val area = Rect(max(0, floor(l).toInt()), max(0, floor(t).toInt()), min(layer.w, ceil(r).toInt()), min(layer.h, ceil(bt).toInt()))
        if (area.isEmpty) return
        dst.save()
        dst.clipRect(area)
        dst.drawRect(area, clearPaint)
        for (i in placed.indices) {
            val q = placed[i]; val e = q.d / 2f + 2f
            if (q.x + e < area.left || q.x - e > area.right || q.y + e < area.top || q.y - e > area.bottom) continue
            var d = q.d
            if (i >= k0) d *= 0.1f + 0.9f * ((total - q.travel) / len).coerceIn(0f, 1f)
            drawDab(q.x, q.y, d, q.round, q.ang, q.a, q.color)
        }
        dst.restore()
        if (hasDirty) dirty.union(area) else { dirty.set(area); hasDirty = true }
        pendingComposited = false
    }

    /** Wet mixing: the dab colour drifts towards the canvas colour under the brush and slowly recovers. */
    private fun mixColor(x: Float, y: Float, r: Float) {
        var sa = 0; var sr = 0; var sg = 0; var sb = 0
        val o = r * 0.5f
        for (k in 0 until 5) {
            val qx = (x + (if (k == 1) o else if (k == 2) -o else 0f)).toInt()
            val qy = (y + (if (k == 3) o else if (k == 4) -o else 0f)).toInt()
            if (qx < 0 || qy < 0 || qx >= layer.w || qy >= layer.h) continue
            val c = layer.bmp.getPixel(qx, qy)
            val ca = c ushr 24
            sa += ca; sr += ((c shr 16) and 255) * ca; sg += ((c shr 8) and 255) * ca; sb += (c and 255) * ca
        }
        if (sa > 255) {
            val k = brush.mix * 0.3f
            cur = Color.rgb(
                lerp(Color.red(cur), sr / sa, k), lerp(Color.green(cur), sg / sa, k), lerp(Color.blue(cur), sb / sa, k)
            )
        }
        cur = Color.rgb(
            lerp(Color.red(cur), Color.red(base), 0.03f), lerp(Color.green(cur), Color.green(base), 0.03f),
            lerp(Color.blue(cur), Color.blue(base), 0.03f)
        )
    }

    private fun dab(x0: Float, y0: Float, p: Float, t: Float, az: Float, dirDeg: Float) {
        if (brush.eraser && layer.alphaLock) return     // erasing would break the alpha lock
        var d = diameter(p)
        if (brush.taperStart > 0f) {
            val len = max(1f, brush.taperStart * brush.size * 8f)
            d *= 0.1f + 0.9f * (travel / len).coerceIn(0f, 1f)
        }
        if (brush.sizeJitter > 0f) d *= 1f - brush.sizeJitter * rnd.nextFloat()
        var round = brush.roundness.coerceIn(0.05f, 1f)
        var ang = brush.angle + (if (brush.angleFollow) dirDeg else 0f)
        if (brush.angleJitter > 0f) ang += (rnd.nextFloat() - 0.5f) * 360f * brush.angleJitter
        var a = brush.flow * (if (brush.pressureOpacity) curve(p) else 1f)
        if (brush.opacityJitter > 0f) a *= 1f - brush.opacityJitter * rnd.nextFloat()
        if (brush.tilt > 0f && t > 0.05f) {
            val s = sin(t)
            d *= 1f + brush.tilt * s * 1.8f
            round = max(0.15f, round * (1f - 0.55f * brush.tilt * s))
            ang = Math.toDegrees(az.toDouble()).toFloat()
            a *= 1f - 0.45f * brush.tilt * s
        }
        var x = x0; var y = y0
        if (brush.scatter > 0f) {
            x += (rnd.nextFloat() - 0.5f) * 2f * brush.scatter * d
            y += (rnd.nextFloat() - 0.5f) * 2f * brush.scatter * d
        }
        if (brush.retouch > 0) { retouchDab(x, y, d, p); return }
        if (brush.smudge) { smudgeDab(x, y, d, round, ang, p); return }
        val symm = symmetry?.takeIf { it.count > 1 }
        if (brush.pixel) {
            pixelDab(x, y, d, a)
            if (symm != null) for (k in 1 until symm.count) { val q = symm.map(k, x, y); pixelDab(q.x, q.y, d, a) }
            return
        }
        if (brush.mix > 0f && !brush.eraser) mixColor(x, y, d / 2f)
        if (recordDabs) placed.add(Placed(x, y, d, round, ang, a, cur, travel))
        drawDab(x, y, d, round, ang, a, cur)
        if (symm != null) for (k in 1 until symm.count) {
            val q = symm.map(k, x, y); val an = symm.angle(k, ang)
            if (recordDabs) placed.add(Placed(q.x, q.y, d, round, an, a, cur, travel))
            drawDab(q.x, q.y, d, round, an, a, cur)
        }
    }

    private fun pixelDab(x: Float, y: Float, d: Float, a: Float) {
        val s = max(1, d.roundToInt())
        val gx = floor(x / s) * s; val gy = floor(y / s) * s
        applyColor()
        paint.alpha = (255f * a.coerceIn(0.004f, 1f)).roundToInt().coerceIn(1, 255)
        rec.touch(gx, gy, gx + s, gy + s)
        dst.drawRect(gx, gy, gx + s, gy + s, paint)
        mark(gx, gy, gx + s, gy + s)
    }

    private var cloneSnap: Bitmap? = null

    /** One retouch dab: read the pixels under the dab, change them with [Retouch.apply], write them back. */
    private fun retouchDab(x: Float, y: Float, d: Float, p: Float) {
        val r = max(1f, d / 2f)
        val bw = layer.bmp.width; val bh = layer.bmp.height
        val x0 = max(0, floor(x - r).toInt()); val y0 = max(0, floor(y - r).toInt())
        val x1 = min(bw, ceil(x + r).toInt() + 1); val y1 = min(bh, ceil(y + r).toInt() + 1)
        val w = x1 - x0; val h = y1 - y0
        if (w <= 0 || h <= 0) return
        rec.touch(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat())
        val px = IntArray(w * h)
        layer.bmp.getPixels(px, 0, w, x0, y0, w, h)
        val selPx = sel?.mask?.let { m -> IntArray(w * h).also { m.getPixels(it, 0, w, x0, y0, w, h) } }
        var src: IntArray? = null
        if (brush.retouch == Retouch.CLONE) {
            // the source is read from a copy of the layer taken when the first dab lands, so the stroke never clones itself
            val snap = cloneSnap ?: layer.bmp.copy(Bitmap.Config.ARGB_8888, false).also { cloneSnap = it }
            val ox = Math.round(x0 - cloneDx); val oy = Math.round(y0 - cloneDy)
            src = IntArray(w * h)
            val sx0 = max(0, ox); val sy0 = max(0, oy); val sx1 = min(bw, ox + w); val sy1 = min(bh, oy + h)
            if (sx1 > sx0 && sy1 > sy0) {
                val row = IntArray(sx1 - sx0)
                for (yy in sy0 until sy1) {
                    snap.getPixels(row, 0, row.size, sx0, yy, row.size, 1)
                    System.arraycopy(row, 0, src, (yy - oy) * w + (sx0 - ox), row.size)
                }
            }
        }
        val strength = (brush.opacity.coerceIn(0.02f, 1f) * (if (brush.pressureOpacity) p else 1f)).let {
            if (brush.retouch == Retouch.CLONE) it else it * 0.35f   // the tone tools build up over many dabs
        }
        Retouch.apply(brush.retouch, px, w, h, x - x0, y - y0, r, brush.hardness, strength, selPx, src, layer.alphaLock)
        layer.bmp.setPixels(px, 0, w, x0, y0, w, h)
        mark(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat())
    }

    private fun smudgeDab(x: Float, y: Float, d0: Float, round: Float, ang: Float, p: Float) {
        if (sS == 0) {
            sS = min(ceil(brush.size * 2.2f).toInt() + 6, 1600)
            pick = Bitmap.createBitmap(sS, sS, Bitmap.Config.ARGB_8888)
            next = Bitmap.createBitmap(sS, sS, Bitmap.Config.ARGB_8888)
            curB = Bitmap.createBitmap(sS, sS, Bitmap.Config.ARGB_8888)
            stamp = Bitmap.createBitmap(sS, sS, Bitmap.Config.ARGB_8888)
        }
        val s = sS
        val r = min(d0, s - 6f) / 2f
        val x0 = floor(x - s / 2f).toInt(); val y0 = floor(y - s / 2f).toInt()
        rec.touch(x0.toFloat(), y0.toFloat(), (x0 + s).toFloat(), (y0 + s).toFloat())
        val cb = curB ?: return
        cb.eraseColor(0)
        Canvas(cb).drawBitmap(layer.bmp, -x0.toFloat(), -y0.toFloat(), null)
        val pk = pick ?: return
        if (!pickReady) { Canvas(pk).drawBitmap(cb, 0f, 0f, srcPaint); pickReady = true; return }
        val stB = stamp ?: return
        Canvas(stB).drawBitmap(pk, 0f, 0f, srcPaint)
        gm.reset()
        gm.postScale(r, r * round)
        gm.postRotate(ang)
        gm.postTranslate(x - x0, y - y0)
        maskShader.setLocalMatrix(gm)
        maskPaint.shader = maskShader
        val sc = Canvas(stB)
        sc.drawRect(0f, 0f, s.toFloat(), s.toFloat(), maskPaint)
        sel?.mask?.let { sc.drawBitmap(it, -x0.toFloat(), -y0.toFloat(), inPaint) }
        val strength = brush.opacity.coerceIn(0.02f, 1f) * (if (brush.pressureOpacity) p else 1f)
        comp.alpha = (255f * strength).roundToInt().coerceIn(1, 255)
        comp.blendMode = if (layer.alphaLock) BlendMode.SRC_ATOP else BlendMode.SRC_OVER
        layerCanvas.drawBitmap(stB, x0.toFloat(), y0.toFloat(), comp)
        // carry: the pickup keeps most of its colour and slowly takes up what is under the brush
        val nx = next ?: return
        val nc = Canvas(nx)
        nc.drawBitmap(cb, 0f, 0f, srcPaint)
        carryPaint.alpha = (255f * (0.6f + 0.39f * brush.opacity.coerceIn(0f, 1f))).roundToInt().coerceIn(1, 255)
        nc.drawBitmap(pk, 0f, 0f, carryPaint)
        pick = nx; next = pk
        mark(x0.toFloat(), y0.toFloat(), (x0 + s).toFloat(), (y0 + s).toFloat())
    }

    // ---- path ------------------------------------------------------------------

    private fun walk(x: Float, y: Float, p: Float, t: Float, az: Float) {
        val dx = x - wx; val dy = y - wy
        val d = hypot(dx, dy)
        if (d < 0.01f) return
        lastDir = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val step = max(0.75f, diameter((p + wp) / 2f) * brush.spacing)
        var pos = step - carry
        val t0 = travel
        while (pos <= d) {
            val k = pos / d
            travel = t0 + pos
            dab(wx + dx * k, wy + dy * k, wp + (p - wp) * k, wt + (t - wt) * k, az, lastDir)
            pos += step
        }
        carry = d - (pos - step)
        travel = t0 + d
        wx = x; wy = y; wp = p; wt = t
    }

    private fun quad(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, p: Float, t: Float, az: Float) {
        val len = hypot(cx - x0, cy - y0) + hypot(x1 - cx, y1 - cy)
        val n = ceil(len / 3f).toInt().coerceIn(1, 24)
        for (i in 1..n) {
            val k = i / n.toFloat(); val u = 1f - k
            walk(u * u * x0 + 2f * u * k * cx + k * k * x1, u * u * y0 + 2f * u * k * cy + k * k * y1, p, t, az)
        }
    }

    private fun feed(x: Float, y: Float, p: Float, t: Float, az: Float) {
        val nmx = (px + x) / 2f; val nmy = (py + y) / 2f
        quad(mx, my, px, py, nmx, nmy, p, t, az)
        px = x; py = y; mx = nmx; my = nmy
    }

    fun begin(x: Float, y: Float, p: Float, tilt: Float = 0f, az: Float = 0f) {
        sx = x; sy = y; sp = p; st = tilt
        px = x; py = y; mx = x; my = y
        wx = x; wy = y; wp = p; wt = tilt
        carry = 0f; started = true
        track?.let { it.clear(); sample(it, x, y, p, tilt, az) }
        dab(x, y, p, tilt, az, 0f)
    }

    private fun sample(t: ArrayList<Float>, x: Float, y: Float, p: Float, tilt: Float, az: Float) { t.add(x); t.add(y); t.add(p); t.add(tilt); t.add(az) }

    fun move(x: Float, y: Float, p: Float, tilt: Float = 0f, az: Float = 0f) {
        if (!started) return
        track?.let { sample(it, x, y, p, tilt, az) }
        val k = 1f - brush.smoothing.coerceIn(0f, 0.92f)
        sx += (x - sx) * k; sy += (y - sy) * k
        val ks = 1f - brush.streamline.coerceIn(0f, 0.9f)
        sp += (p - sp) * ks; st += (tilt - st) * ks
        feed(sx, sy, sp, st, az)
    }

    /** Finish at the raw end point (catches up with the stabilized position) and return the undo entry. */
    fun end(x: Float, y: Float, p: Float, tilt: Float = 0f, az: Float = 0f): HistoryEntry? {
        if (started) {
            track?.let { sample(it, x, y, p, tilt, az) }
            quad(mx, my, px, py, x, y, p, tilt, az)
            applyEndTaper()
            if (buf != null && hasDirty) { recomposite(Rect(dirty)); pendingComposited = true }
        }
        return capture(finish())
    }

    /** On a vector brush layer the finished stroke is recorded, and its undo step carries it. */
    private fun capture(entry: HistoryEntry?): HistoryEntry? {
        val t = track ?: return entry
        val vb = layer.vb ?: return entry
        if (entry == null || t.size < 2 * VBMath.STRIDE) return entry
        val st = VStroke(brush.copy(), strokeColor or 0xFF000000.toInt(), brush.eraser, t.toFloatArray(), seed, symmetry)
        vb.strokes.add(st)
        return VStrokeEntry(layer, entry, st)
    }

    fun finish(): HistoryEntry? {
        started = false
        val b = buf
        if (b != null && hasAll) Canvas(b).drawRect(all, clearPaint)
        hasAll = false
        tmp?.recycle(); tmp = null
        placed.clear()
        pick?.recycle(); next?.recycle(); curB?.recycle(); stamp?.recycle()
        pick = null; next = null; curB = null; stamp = null
        cloneSnap?.recycle(); cloneSnap = null
        return rec.finish()
    }

    // ---- compositing -----------------------------------------------------------

    private fun tmpFor(w: Int, h: Int): Bitmap {
        var t = tmp
        if (t == null || t.width < w || t.height < h) {
            t?.recycle()
            t = Bitmap.createBitmap(min(layer.w, max(w, 64)), min(layer.h, max(h, 64)), Bitmap.Config.ARGB_8888)
            tmp = t
        }
        return t
    }

    /** Layer := saved "before" pixels + stroke buffer (with grain and selection) at the stroke opacity. */
    private fun recomposite(r: Rect) {
        val b = buf ?: return
        rec.restore(layerCanvas, r, srcPaint)
        comp.alpha = (255f * brush.opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        comp.blendMode = when {
            brush.eraser -> BlendMode.DST_OUT
            layer.alphaLock -> BlendMode.SRC_ATOP
            else -> BlendMode.SRC_OVER
        }
        val selMask = sel?.mask
        if (grainShader == null && selMask == null) {
            layerCanvas.drawBitmap(b, r, r, comp)
            return
        }
        val rw = r.width(); val rh = r.height()
        val t = tmpFor(rw, rh)
        val tc = Canvas(t)
        val to = Rect(0, 0, rw, rh)
        tc.drawBitmap(b, r, to, srcPaint)
        if (grainShader != null) {
            val gs = brush.grainScale.coerceIn(0.25f, 8f)
            gm.reset()
            gm.setScale(gs, gs)
            if (brush.grainAngle != 0f) gm.postRotate(brush.grainAngle)
            gm.postTranslate(grainOx - r.left.toFloat(), grainOy - r.top.toFloat())
            grainShader.setLocalMatrix(gm)
            grainPaint.shader = grainShader
            tc.drawRect(0f, 0f, rw.toFloat(), rh.toFloat(), grainPaint)
        }
        if (selMask != null) tc.drawBitmap(selMask, r, to, inPaint)
        layerCanvas.drawBitmap(t, to, r, comp)
    }

    /** Pixels changed since the last call (clamped to the layer), already composited into the layer, or null. */
    fun takeDirty(): Rect? {
        if (!hasDirty) return null
        val r = Rect(dirty); hasDirty = false
        if (buf != null && !pendingComposited) recomposite(r)
        pendingComposited = false
        return r
    }
}
