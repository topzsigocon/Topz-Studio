package com.topz.studio.timelapse

import java.io.OutputStream

/**
 * Minimal animated GIF89a encoder (looping, full-size frames, a fixed 3-3-2 colour palette with ordered dithering).
 * Pure Kotlin, no Android types, so it is tested on the JVM by decoding the result with javax.imageio.
 */
class GifWriter(private val w: Int, private val h: Int, private val out: OutputStream, private val defaultDelayCs: Int = 8, loop: Boolean = true) {
    private var frames = 0
    private var finished = false

    init {
        require(w in 1..65535 && h in 1..65535) { "bad size" }
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        le16(w); le16(h)
        out.write(0x00); out.write(0); out.write(0)          // no global colour table
        if (loop) {
            out.write(0x21); out.write(0xFF); out.write(11); out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3); out.write(1); le16(0); out.write(0)
        }
    }

    val frameCount get() = frames

    /** [argb] has w*h pixels, row by row. Transparent pixels are drawn on white. [delayCs] is in hundredths of a second. */
    fun addFrame(argb: IntArray, delayCs: Int = defaultDelayCs) {
        check(!finished) { "finished" }
        require(argb.size == w * h) { "frame size" }
        out.write(0x21); out.write(0xF9); out.write(4); out.write(0x04)   // graphic control: dispose = leave in place, no transparency
        le16(delayCs.coerceIn(1, 65535)); out.write(0); out.write(0)
        out.write(0x2C); le16(0); le16(0); le16(w); le16(h)
        out.write(0x80 or 7)                                               // local colour table, 256 entries
        for (i in 0 until 256) { out.write(PAL_R[i]); out.write(PAL_G[i]); out.write(PAL_B[i]) }
        out.write(8)                                                       // LZW minimum code size
        val idx = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val c = argb[y * w + x]
            val a = c ushr 24
            var r = (c shr 16) and 255; var g = (c shr 8) and 255; var b = c and 255
            if (a < 255) { r = (r * a + 255 * (255 - a)) / 255; g = (g * a + 255 * (255 - a)) / 255; b = (b * a + 255 * (255 - a)) / 255 }
            val d = BAYER[(y and 3) * 4 + (x and 3)]                       // -8..7
            r = (r + d * 2).coerceIn(0, 255); g = (g + d * 2).coerceIn(0, 255); b = (b + d * 4).coerceIn(0, 255)
            idx[y * w + x] = (((r * 7 + 127) / 255 shl 5) or ((g * 7 + 127) / 255 shl 2) or ((b * 3 + 127) / 255)).toByte()
        }
        lzw(idx)
        frames++
    }

    fun finish() { if (!finished) { out.write(0x3B); out.flush(); finished = true } }

    private fun le16(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }

    // ---- LZW ---------------------------------------------------------------
    private val keys = IntArray(HASH); private val vals = IntArray(HASH)
    private var cur = 0; private var nbits = 0
    private val block = ByteArray(255); private var blen = 0

    private fun put(byte: Int) { block[blen++] = byte.toByte(); if (blen == 255) flushBlock() }
    private fun flushBlock() { if (blen > 0) { out.write(blen); out.write(block, 0, blen); blen = 0 } }
    private fun emit(code: Int, size: Int) {
        cur = cur or (code shl nbits); nbits += size
        while (nbits >= 8) { put(cur and 255); cur = cur ushr 8; nbits -= 8 }
    }

    private fun lzw(idx: ByteArray) {
        cur = 0; nbits = 0; blen = 0
        val clear = 256; val eoi = 257
        var size = 9; var next = 258
        java.util.Arrays.fill(keys, -1)
        emit(clear, size)
        var prefix = idx[0].toInt() and 255
        for (i in 1 until idx.size) {
            val k = idx[i].toInt() and 255
            val key = (prefix shl 8) or k
            var slot = (key * 40503) and (HASH - 1)
            var found = -1
            while (keys[slot] != -1) { if (keys[slot] == key) { found = vals[slot]; break }; slot = (slot + 1) and (HASH - 1) }
            if (found >= 0) { prefix = found; continue }
            emit(prefix, size)
            if (next < 4096) {
                keys[slot] = key; vals[slot] = next
                if (next == (1 shl size) && size < 12) size++
                next++
            } else {
                emit(clear, size)
                java.util.Arrays.fill(keys, -1)
                size = 9; next = 258
            }
            prefix = k
        }
        emit(prefix, size)
        // the decoder adds one more entry after this code, which can raise its code size before it reads the end code
        if (next < 4096 && next == (1 shl size) && size < 12) size++
        emit(eoi, size)
        if (nbits > 0) { put(cur and 255); cur = 0; nbits = 0 }
        flushBlock()
        out.write(0)
    }

    companion object {
        private const val HASH = 16384
        private val BAYER = intArrayOf(-8, 0, -6, 2, 4, -4, 6, -2, -5, 3, -7, 1, 7, -1, 5, -3)
        val PAL_R = IntArray(256) { (it shr 5) * 255 / 7 }
        val PAL_G = IntArray(256) { ((it shr 2) and 7) * 255 / 7 }
        val PAL_B = IntArray(256) { (it and 3) * 255 / 3 }
    }
}

/** Frame bookkeeping for the time-lapse (pure, tested). */
object TimelapseMath {
    /** [count] frames reduced to at most [max], evenly spread; the first and the last are always kept. */
    fun sample(count: Int, max: Int): IntArray {
        if (count <= 0) return IntArray(0)
        if (max <= 1) return intArrayOf(count - 1)
        if (count <= max) return IntArray(count) { it }
        return IntArray(max) { Math.round(it.toDouble() * (count - 1) / (max - 1)).toInt() }
    }

    /** Size that fits [w] x [h] inside [maxSide] (never enlarged, always at least 1, even numbers not required). */
    fun fit(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
        val m = maxOf(w, h)
        if (m <= maxSide) return w to h
        val s = maxSide.toDouble() / m
        return maxOf(1, Math.round(w * s).toInt()) to maxOf(1, Math.round(h * s).toInt())
    }

    /** Indices to keep when a full store of [count] frames is thinned: every second one, always keeping the last. */
    fun thin(count: Int): IntArray {
        if (count <= 2) return IntArray(count) { it }
        val keep = (0 until count step 2).toMutableList()
        if (keep.last() != count - 1) keep.add(count - 1)
        return keep.toIntArray()
    }

    /** Number of frames an export of about [seconds] seconds holds at [fps] frames per second. */
    fun framesFor(seconds: Int, fps: Int) = (seconds * fps).coerceAtLeast(2)
}
