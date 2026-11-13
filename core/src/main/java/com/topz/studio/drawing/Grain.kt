package com.topz.studio.drawing

import android.graphics.Bitmap
import kotlin.math.floor
import kotlin.math.roundToInt

/** Seamless 256 px grain textures (alpha only matters: they are multiplied into the stroke). */
object Grain {
    private const val N = 256
    private val cache = HashMap<String, Bitmap>()

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    /** Tileable value noise: u, v in 0..1, [cx] x [cy] lattice cells. */
    private fun vn(u: Float, v: Float, cx: Int, cy: Int, seed: Int): Float {
        val x = u * cx; val y = v * cy
        val xi = floor(x).toInt(); val yi = floor(y).toInt()
        var fx = x - xi; var fy = y - yi
        fx = fx * fx * (3f - 2f * fx); fy = fy * fy * (3f - 2f * fy)
        val x0 = ((xi % cx) + cx) % cx; val x1 = (x0 + 1) % cx
        val y0 = ((yi % cy) + cy) % cy; val y1 = (y0 + 1) % cy
        val a = hash(x0, y0, seed); val b = hash(x1, y0, seed)
        val c = hash(x0, y1, seed); val d = hash(x1, y1, seed)
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy
    }

    private fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v

    fun bitmap(kind: GrainKind, strength: Float, customId: String? = null): Bitmap? {
        if (kind == GrainKind.NONE || strength <= 0.01f) return null
        val q = (strength.coerceIn(0f, 1f) * 20f).roundToInt()
        if (kind == GrainKind.CUSTOM) {
            val src = TipStore.get(customId) ?: return null
            return cache.getOrPut("C$customId$q") { fromImage(src, q / 20f) }
        }
        val key = "${kind.name}$q"
        return cache.getOrPut(key) { make(kind, q / 20f) }
    }

    /** Custom grain: the image's alpha is the paint-through amount t; result alpha = 1 - s * (1 - t). */
    private fun fromImage(src: Bitmap, s: Float): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val t = (px[i] ushr 24) / 255f
            val a = 1f - s * (1f - t)
            px[i] = ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or 0x00FFFFFF
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun make(kind: GrainKind, s: Float): Bitmap {
        val px = IntArray(N * N)
        for (y in 0 until N) for (x in 0 until N) {
            val u = x / N.toFloat(); val v = y / N.toFloat()
            val t: Float = when (kind) {
                GrainKind.PAPER -> {
                    val n = 0.45f * vn(u, v, 64, 64, 1) + 0.35f * vn(u, v, 128, 128, 2) + 0.2f * vn(u, v, 256, 256, 3)
                    clamp01((n - 0.3f) / 0.5f)
                }
                GrainKind.CHARCOAL -> {
                    val n = 0.5f * vn(u, v, 48, 48, 4) + 0.3f * vn(u, v, 96, 96, 5) + 0.2f * vn(u, v, 256, 256, 6)
                    clamp01((n - 0.45f) * 4f)
                }
                GrainKind.CANVAS -> {
                    // irregular linen weave: each 4 px thread has its own random strength (no regular checkerboard)
                    val cx = x / 4; val cy = y / 4
                    val thread = if ((cx + cy) % 2 == 0) hash(cx, 0, 13) else hash(0, cy, 14)
                    val fine = 0.6f * vn(u, v, 85, 85, 7) + 0.4f * vn(u, v, 256, 256, 15)
                    clamp01(0.3f * thread + 0.7f * fine + 0.05f)
                }
                GrainKind.CRAYON -> {
                    val n = 0.6f * vn(u, v, 128, 24, 8) + 0.4f * vn(u, v, 256, 256, 9)
                    clamp01((n - 0.35f) * 3f)
                }
                GrainKind.WATER -> {
                    val n = 0.6f * vn(u, v, 8, 8, 10) + 0.3f * vn(u, v, 16, 16, 11) + 0.1f * vn(u, v, 32, 32, 12)
                    clamp01((n - 0.25f) / 0.5f)
                }
                GrainKind.NONE, GrainKind.CUSTOM -> 1f
            }
            val a = 1f - s * (1f - t)
            px[y * N + x] = ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or 0x00FFFFFF
        }
        return Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888)
    }
}
