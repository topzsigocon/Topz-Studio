package com.topz.studio.timelapse

/** Pure helpers for the MP4 time-lapse export (no Android classes, unit-tested on the JVM). */
object VideoMath {
    /** Hardware H.264 encoders are happiest with sizes that are multiples of 16. */
    fun align16(n: Int): Int = ((maxOf(n, 16) + 15) / 16) * 16

    /** Presentation time of frame [index] in microseconds. */
    fun ptsUs(index: Long, fps: Int): Long = index * 1_000_000L / fps

    /** Bit rate for a picture of w x h at [fps]: about 0.2 bits per pixel, kept between 0.8 and 8 Mbit/s. */
    fun bitRate(w: Int, h: Int, fps: Int): Int = (w.toLong() * h * fps / 5).coerceIn(800_000L, 8_000_000L).toInt()

    /** How many times the last frame is shown so the finished picture stays for [holdMs] milliseconds. */
    fun holdFrames(holdMs: Int, fps: Int): Int = maxOf(1, holdMs * fps / 1000)

    /**
     * How many times each picture is shown so that [n] pictures fill about [target] frames (a short drawing with few
     * steps then gets a slower video instead of a very short one). At least 1; at most [maxRepeat] (1 s at 24 fps).
     */
    fun repeatPerFrame(target: Int, n: Int, maxRepeat: Int = 24): Int =
        if (n <= 0) 1 else (target / n).coerceIn(1, maxRepeat)

    class Yuv(val y: ByteArray, val u: ByteArray, val v: ByteArray)

    /**
     * ARGB pixels (w and h must be even) -> planar YUV 4:2:0 (BT.601, limited range), the chroma being the
     * average of each 2 x 2 block. Transparent pixels count as white.
     */
    fun toYuv420(px: IntArray, w: Int, h: Int): Yuv {
        require(w % 2 == 0 && h % 2 == 0 && px.size >= w * h) { "size must be even" }
        val y = ByteArray(w * h); val cw = w / 2; val u = ByteArray(cw * (h / 2)); val v = ByteArray(cw * (h / 2))
        for (j in 0 until h) for (i in 0 until w) {
            val p = px[j * w + i]; val a = (p ushr 24)
            val r = flat((p shr 16) and 255, a); val g = flat((p shr 8) and 255, a); val b = flat(p and 255, a)
            y[j * w + i] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(16, 235).toByte()
        }
        for (j in 0 until h / 2) for (i in 0 until cw) {
            var rs = 0; var gs = 0; var bs = 0
            for (dj in 0..1) for (di in 0..1) {
                val p = px[(2 * j + dj) * w + 2 * i + di]; val a = (p ushr 24)
                rs += flat((p shr 16) and 255, a); gs += flat((p shr 8) and 255, a); bs += flat(p and 255, a)
            }
            val r = rs / 4; val g = gs / 4; val b = bs / 4
            u[j * cw + i] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(16, 240).toByte()
            v[j * cw + i] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(16, 240).toByte()
        }
        return Yuv(y, u, v)
    }

    private fun flat(c: Int, a: Int): Int = (c * a + 255 * (255 - a)) / 255
}
