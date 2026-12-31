package com.topz.studio.subject

import kotlin.math.max
import kotlin.math.min

/**
 * Pure maths around the offline "Select subject" model (U²-Netp, 320 x 320 in, one 320 x 320 saliency map out).
 * No Android classes, so it is unit-tested on the JVM and checked against the real model file.
 */
object SubjectMask {
    const val SIZE = 320
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /** Longest side of the picture handed to [prepare]; bigger canvases are shrunk first (the model only sees 320 px anyway). */
    const val WORK_SIDE = 640

    /** ARGB pixels (any size) -> NCHW float tensor 1 x 3 x 320 x 320, the way rembg feeds u2netp: resize, divide by the brightest value, subtract mean, divide by std. Transparent pixels count as white paper. */
    fun prepare(px: IntArray, w: Int, h: Int): FloatArray {
        require(w > 0 && h > 0 && px.size >= w * h) { "bad picture size" }
        val plane = SIZE * SIZE
        val out = FloatArray(3 * plane)
        val rgb = FloatArray(3 * plane)
        // area-average when shrinking, bilinear when enlarging
        val sx = w.toFloat() / SIZE; val sy = h.toFloat() / SIZE
        for (y in 0 until SIZE) {
            val y0f = y * sy; val y1f = (y + 1) * sy
            for (x in 0 until SIZE) {
                val x0f = x * sx; val x1f = (x + 1) * sx
                var r = 0f; var g = 0f; var b = 0f; var wt = 0f
                if (sx <= 1f || sy <= 1f) {
                    val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (w - 1).toFloat()); val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (h - 1).toFloat())
                    val ix = fx.toInt(); val iy = fy.toInt(); val tx = fx - ix; val ty = fy - iy
                    val ix2 = min(ix + 1, w - 1); val iy2 = min(iy + 1, h - 1)
                    fun add(p: Int, k: Float) { val a = (p ushr 24) / 255f; r += k * (((p shr 16) and 255) * a + 255f * (1 - a)); g += k * (((p shr 8) and 255) * a + 255f * (1 - a)); b += k * ((p and 255) * a + 255f * (1 - a)); wt += k }
                    add(px[iy * w + ix], (1 - tx) * (1 - ty)); add(px[iy * w + ix2], tx * (1 - ty)); add(px[iy2 * w + ix], (1 - tx) * ty); add(px[iy2 * w + ix2], tx * ty)
                } else {
                    val xa = x0f.toInt(); val xb = max(xa + 1, min(w, Math.ceil(x1f.toDouble()).toInt()))
                    val ya = y0f.toInt(); val yb = max(ya + 1, min(h, Math.ceil(y1f.toDouble()).toInt()))
                    for (yy in ya until yb) for (xx in xa until xb) {
                        val p = px[yy * w + xx]; val a = (p ushr 24) / 255f
                        r += ((p shr 16) and 255) * a + 255f * (1 - a); g += ((p shr 8) and 255) * a + 255f * (1 - a); b += (p and 255) * a + 255f * (1 - a); wt += 1f
                    }
                }
                val i = y * SIZE + x
                rgb[i] = r / wt; rgb[plane + i] = g / wt; rgb[2 * plane + i] = b / wt
            }
        }
        var mx = 1f
        for (v in rgb) if (v > mx) mx = v
        for (c in 0 until 3) for (i in 0 until plane) out[c * plane + i] = (rgb[c * plane + i] / mx - MEAN[c]) / STD[c]
        return out
    }

    /** Model output (320 x 320, any range) -> coverage 0..255 at the picture size w x h (min-max stretch, then bilinear enlargement). */
    fun finish(pred: FloatArray, w: Int, h: Int): ByteArray {
        require(pred.size >= SIZE * SIZE) { "bad model output" }
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (i in 0 until SIZE * SIZE) { val v = pred[i]; if (v < lo) lo = v; if (v > hi) hi = v }
        val range = hi - lo
        val out = ByteArray(w * h)
        if (range < 1e-6f) return out
        val sx = SIZE.toFloat() / w; val sy = SIZE.toFloat() / h
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (SIZE - 1).toFloat()); val iy = fy.toInt(); val ty = fy - iy; val iy2 = min(iy + 1, SIZE - 1)
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (SIZE - 1).toFloat()); val ix = fx.toInt(); val tx = fx - ix; val ix2 = min(ix + 1, SIZE - 1)
                val v = (pred[iy * SIZE + ix] * (1 - tx) + pred[iy * SIZE + ix2] * tx) * (1 - ty) + (pred[iy2 * SIZE + ix] * (1 - tx) + pred[iy2 * SIZE + ix2] * tx) * ty
                out[y * w + x] = (((v - lo) / range).coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
            }
        }
        return out
    }

    /** Hard cut at [threshold] (1..254): values at or above become 255, the rest 0. */
    fun threshold(a: ByteArray, threshold: Int): ByteArray = ByteArray(a.size) { if ((a[it].toInt() and 255) >= threshold) 255.toByte() else 0 }

    /** Grows (r > 0) or shrinks (r < 0) a mask by |r| pixels (square structuring element, two passes). */
    fun grow(a: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r == 0) return a.copyOf()
        val dil = r > 0; val k = Math.abs(r)
        val tmp = ByteArray(a.size); val out = ByteArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = if (dil) 0 else 255
            for (xx in max(0, x - k)..min(w - 1, x + k)) { val v = a[y * w + xx].toInt() and 255; m = if (dil) max(m, v) else min(m, v) }
            tmp[y * w + x] = m.toByte()
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = if (dil) 0 else 255
            for (yy in max(0, y - k)..min(h - 1, y + k)) { val v = tmp[yy * w + x].toInt() and 255; m = if (dil) max(m, v) else min(m, v) }
            out[y * w + x] = m.toByte()
        }
        return out
    }

    /** Soft edge: box blur of radius [r] (two passes, so a hard edge becomes a ramp about 2r + 1 pixels wide). */
    fun feather(a: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return a.copyOf()
        fun pass(src: ByteArray, horizontal: Boolean): ByteArray {
            val dst = ByteArray(src.size)
            for (y in 0 until h) for (x in 0 until w) {
                var s = 0; var n = 0
                if (horizontal) for (xx in max(0, x - r)..min(w - 1, x + r)) { s += src[y * w + xx].toInt() and 255; n++ }
                else for (yy in max(0, y - r)..min(h - 1, y + r)) { s += src[yy * w + x].toInt() and 255; n++ }
                dst[y * w + x] = (s / n).toByte()
            }
            return dst
        }
        return pass(pass(a, true), false)
    }

    /** Whole refinement: cut at [threshold] percent, grow / shrink by [growPx], then soften by [featherPx]. */
    fun refine(coverage: ByteArray, w: Int, h: Int, thresholdPercent: Int, growPx: Int, featherPx: Int): ByteArray {
        val t = (thresholdPercent.coerceIn(1, 99) * 255 / 100).coerceIn(1, 254)
        return feather(grow(threshold(coverage, t), w, h, growPx), w, h, featherPx)
    }

    /** Share of the picture covered (0..1); used to tell the user when nothing or everything was found. */
    fun coverage(a: ByteArray): Float { var s = 0L; for (v in a) s += v.toInt() and 255; return if (a.isEmpty()) 0f else s / (255f * a.size) }
}
