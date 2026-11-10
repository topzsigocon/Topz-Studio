package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Brush parameters. size is the diameter in canvas pixels; opacity / hardness / smoothing are 0..1. */
data class Brush(
    var name: String,
    var size: Float = 12f,
    var opacity: Float = 1f,
    var hardness: Float = 0.8f,
    var spacing: Float = 0.1f,          // fraction of the diameter between two dabs
    var pressureSize: Boolean = true,
    var pressureOpacity: Boolean = false,
    var minSize: Float = 0.2f,          // size at zero pressure, fraction of `size`
    var smoothing: Float = 0.2f,        // stabilization: 0 = raw input, 0.92 = very smooth
    var eraser: Boolean = false
)

object BrushLibrary {
    val presets: List<Brush> = listOf(
        Brush("Pencil", size = 6f, opacity = 0.9f, hardness = 0.85f, spacing = 0.06f, minSize = 0.3f, smoothing = 0.15f),
        Brush("Ink Pen", size = 10f, opacity = 1f, hardness = 1f, spacing = 0.05f, minSize = 0.2f, smoothing = 0.45f),
        Brush("Marker", size = 28f, opacity = 0.7f, hardness = 0.9f, spacing = 0.1f, pressureSize = false, smoothing = 0.2f),
        Brush("Soft Airbrush", size = 90f, opacity = 0.2f, hardness = 0f, spacing = 0.07f, pressureSize = false, pressureOpacity = true, smoothing = 0.25f)
    )
}

private const val TILE = 128

internal fun grab(src: Bitmap, r: Rect): Bitmap {
    val b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
    Canvas(b).drawBitmap(src, r, Rect(0, 0, r.width(), r.height()), null)
    return b
}

/** Undo data of one stroke: the 128px tiles of the layer as they were before the stroke (swapped on undo/redo). */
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

/** Copy-on-write recorder: saves each tile the first time a dab touches it. */
internal class TileRecorder(private val layer: PaintLayer) {
    private val cols = (layer.w + TILE - 1) / TILE
    private val rows = (layer.h + TILE - 1) / TILE
    private val saved = HashMap<Int, Bitmap>()

    fun touch(l: Float, t: Float, r: Float, b: Float) {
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

    fun finish(): HistoryEntry? = if (saved.isEmpty()) null else TileEntry(layer, saved)
}

/**
 * Paints one stroke into a layer: stabilization, spacing-based dab placement,
 * pressure-driven size / opacity, soft round dabs, eraser (DST_OUT) and alpha lock (SRC_ATOP).
 * Note: opacity acts per dab (flow); overlapping dabs build up density.
 */
class StrokeRenderer(private val layer: PaintLayer, private val brush: Brush, color: Int) {
    private val rec = TileRecorder(layer)
    private val canvas = Canvas(layer.bmp)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val shader: RadialGradient
    private val skip = brush.eraser && layer.alphaLock
    private var lx = 0f; private var ly = 0f; private var lp = 1f
    private var sx = 0f; private var sy = 0f
    private var carry = 0f
    private var started = false
    private val dirty = Rect()
    private var hasDirty = false

    init {
        val c = if (brush.eraser) Color.BLACK else (color or 0xFF000000.toInt())
        val hd = brush.hardness.coerceIn(0f, 0.98f)
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(c, c, c and 0x00FFFFFF), floatArrayOf(0f, hd, 1f), Shader.TileMode.CLAMP)
        paint.blendMode = when {
            brush.eraser -> BlendMode.DST_OUT
            layer.alphaLock -> BlendMode.SRC_ATOP
            else -> BlendMode.SRC_OVER
        }
    }

    private fun radius(p: Float): Float {
        val f = if (brush.pressureSize) brush.minSize + (1f - brush.minSize) * p else 1f
        return max(0.5f, brush.size / 2f * f)
    }

    private fun dab(x: Float, y: Float, p: Float) {
        if (skip) return
        val r = radius(p)
        val a = brush.opacity * (if (brush.pressureOpacity) p else 1f)
        rec.touch(x - r - 1, y - r - 1, x + r + 1, y + r + 1)
        matrix.setScale(r, r)
        matrix.postTranslate(x, y)
        shader.setLocalMatrix(matrix)
        paint.shader = shader
        paint.alpha = (255 * a).roundToInt().coerceIn(1, 255)
        canvas.drawCircle(x, y, r, paint)
        val l = max(0, floor(x - r - 1).toInt()); val t = max(0, floor(y - r - 1).toInt())
        val rr = min(layer.w, ceil(x + r + 1).toInt()); val bb = min(layer.h, ceil(y + r + 1).toInt())
        if (rr > l && bb > t) { if (hasDirty) dirty.union(l, t, rr, bb) else { dirty.set(l, t, rr, bb); hasDirty = true } }
    }

    private fun segment(x: Float, y: Float, p: Float) {
        val dx = x - lx; val dy = y - ly
        val d = hypot(dx, dy)
        if (d < 0.01f) return
        val step = max(0.75f, radius((p + lp) / 2f) * 2f * brush.spacing)
        var pos = step - carry
        while (pos <= d) {
            val t = pos / d
            dab(lx + dx * t, ly + dy * t, lp + (p - lp) * t)
            pos += step
        }
        carry = d - (pos - step)
        lx = x; ly = y; lp = p
    }

    fun begin(x: Float, y: Float, p: Float) {
        sx = x; sy = y; lx = x; ly = y; lp = p; carry = 0f; started = true
        dab(x, y, p)
    }

    fun move(x: Float, y: Float, p: Float) {
        if (!started) return
        val k = 1f - brush.smoothing.coerceIn(0f, 0.92f)
        sx += (x - sx) * k; sy += (y - sy) * k
        segment(sx, sy, p)
    }

    /** Finish at the raw end point (catches up with the stabilized position) and return the undo entry. */
    fun end(x: Float, y: Float, p: Float): HistoryEntry? {
        if (started) segment(x, y, p)
        return finish()
    }

    fun finish(): HistoryEntry? { started = false; return rec.finish() }

    /** Pixels changed since the last call (clamped to the layer), or null. */
    fun takeDirty(): Rect? {
        if (!hasDirty) return null
        val r = Rect(dirty); hasDirty = false
        return r
    }
}
