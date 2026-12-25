package com.topz.studio.timelapse

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Random

/**
 * Round-trip tests for the GIF encoder. The Android unit-test classpath has no javax.imageio, so the result is
 * decoded with a small independent GIF decoder written here (also cross-checked once against the JDK decoder).
 */
class GifWriterTest {
    private class Decoded(val w: Int, val h: Int, val frames: List<IntArray>, val delays: List<Int>, val looping: Boolean)

    private fun le16(b: ByteArray, p: Int) = (b[p].toInt() and 255) or ((b[p + 1].toInt() and 255) shl 8)

    private fun decode(b: ByteArray): Decoded {
        assertTrue("signature", String(b, 0, 6, Charsets.US_ASCII) == "GIF89a")
        val w = le16(b, 6); val h = le16(b, 8)
        var p = 13
        if ((b[10].toInt() and 0x80) != 0) p += 3 * (1 shl ((b[10].toInt() and 7) + 1))
        val frames = ArrayList<IntArray>(); val delays = ArrayList<Int>()
        var delay = 0; var looping = false
        while (p < b.size) {
            when (b[p].toInt() and 255) {
                0x21 -> {
                    val label = b[p + 1].toInt() and 255
                    if (label == 0xF9) delay = le16(b, p + 4)
                    if (label == 0xFF && String(b, p + 3, 11, Charsets.US_ASCII) == "NETSCAPE2.0") looping = true
                    p += 2
                    while ((b[p].toInt() and 255) != 0) p += (b[p].toInt() and 255) + 1
                    p++
                }
                0x2C -> {
                    val iw = le16(b, p + 5); val ih = le16(b, p + 7); val packed = b[p + 9].toInt() and 255
                    p += 10
                    val pal = IntArray(256)
                    if ((packed and 0x80) != 0) {
                        val n = 1 shl ((packed and 7) + 1)
                        for (i in 0 until n) pal[i] = 0xFF000000.toInt() or ((b[p + i * 3].toInt() and 255) shl 16) or ((b[p + i * 3 + 1].toInt() and 255) shl 8) or (b[p + i * 3 + 2].toInt() and 255)
                        p += n * 3
                    }
                    val minCode = b[p].toInt() and 255; p++
                    val data = ByteArrayOutputStream()
                    while ((b[p].toInt() and 255) != 0) { val n = b[p].toInt() and 255; data.write(b, p + 1, n); p += n + 1 }
                    p++
                    val idx = lzwDecode(data.toByteArray(), minCode, iw * ih)
                    frames.add(IntArray(iw * ih) { pal[idx[it]] }); delays.add(delay)
                }
                0x3B -> return Decoded(w, h, frames, delays, looping)
                else -> throw AssertionError("unexpected block ${b[p]} at $p")
            }
        }
        throw AssertionError("no trailer")
    }

    private fun lzwDecode(data: ByteArray, minCode: Int, count: Int): IntArray {
        val clear = 1 shl minCode; val eoi = clear + 1
        val prefix = IntArray(4096); val suffix = IntArray(4096)
        val out = IntArray(count); var o = 0
        var size = minCode + 1; var next = eoi + 1; var old = -1
        var bitPos = 0
        val tmp = IntArray(4097)
        fun read(): Int {
            var v = 0
            for (i in 0 until size) {
                val byteIx = bitPos shr 3
                if (byteIx >= data.size) return eoi
                v = v or ((((data[byteIx].toInt() and 255) shr (bitPos and 7)) and 1) shl i); bitPos++
            }
            return v
        }
        fun expand(code: Int): Int {                      // writes the string of [code] into tmp (reversed) and returns its length
            var c = code; var n = 0
            while (c >= clear + 2) { tmp[n++] = suffix[c]; c = prefix[c] }
            tmp[n++] = c
            return n
        }
        while (o < count) {
            val code = read()
            if (code == clear) { size = minCode + 1; next = eoi + 1; old = -1; continue }
            if (code == eoi) break
            if (old == -1) { out[o++] = code; old = code; continue }
            val n: Int
            val first: Int
            if (code < next) { n = expand(code); first = tmp[n - 1] }
            else { // the code that is being defined right now: string(old) + its own first letter
                val m = expand(old); first = tmp[m - 1]
                for (i in m downTo 1) tmp[i] = tmp[i - 1]
                tmp[0] = first; n = m + 1
            }
            for (i in n - 1 downTo 0) if (o < count) out[o++] = tmp[i]
            if (next < 4096) {
                prefix[next] = old; suffix[next] = first; next++
                if (next == (1 shl size) && size < 12) size++
            }
            old = code
        }
        return out
    }

    private fun encode(w: Int, h: Int, frames: List<IntArray>, delay: Int = 8): ByteArray {
        val bos = ByteArrayOutputStream(); val g = GifWriter(w, h, bos, delay)
        frames.forEach { g.addFrame(it) }; g.finish(); return bos.toByteArray()
    }

    private fun near(a: Int, b: Int, tol: Int) = Math.abs(((a shr 16) and 255) - ((b shr 16) and 255)) <= tol && Math.abs(((a shr 8) and 255) - ((b shr 8) and 255)) <= tol && Math.abs((a and 255) - (b and 255)) <= tol

    @Test fun headerAndFrames() {
        val w = 16; val h = 8
        val red = IntArray(w * h) { 0xFFFF0000.toInt() }; val blue = IntArray(w * h) { 0xFF0000FF.toInt() }
        val bytes = encode(w, h, listOf(red, blue))
        assertTrue("trailer", bytes.last() == 0x3B.toByte())
        val d = decode(bytes)
        assertTrue("size in header", d.w == w && d.h == h)
        assertTrue("two frames: ${d.frames.size}", d.frames.size == 2)
        assertTrue("red frame", near(d.frames[0][3 * w + 3], 0xFFFF0000.toInt(), 2))
        assertTrue("blue frame", near(d.frames[1][5 * w + 10], 0xFF0000FF.toInt(), 2))
    }

    @Test fun delayAndLoopAreWritten() {
        val d = decode(encode(4, 4, listOf(IntArray(16) { -1 }, IntArray(16) { -1 }), delay = 25))
        assertTrue("delay 25: ${d.delays}", d.delays == listOf(25, 25))
        assertTrue("looping extension present", d.looping)
        val bos = ByteArrayOutputStream(); val g = GifWriter(4, 4, bos, 8)
        g.addFrame(IntArray(16) { -1 }, 100); g.addFrame(IntArray(16) { -1 }, 150); g.finish()
        assertTrue("per-frame delay", decode(bos.toByteArray()).delays == listOf(100, 150))
        assertTrue("frame count", g.frameCount == 2)
    }

    @Test fun noisyAndLargeFramesSurviveTheCompressor() {
        // random noise fills and resets the LZW table many times; a variety of sizes hits the code-size boundaries
        val rnd = Random(5)
        for ((w, h) in listOf(1 to 1, 2 to 1, 3 to 3, 17 to 13, 64 to 64, 100 to 75, 200 to 120)) {
            val px = IntArray(w * h) { 0xFF000000.toInt() or rnd.nextInt(0x1000000) }
            val d = decode(encode(w, h, listOf(px)))
            val img = d.frames[0]
            var worst = 0
            for (i in 0 until w * h) {
                val a = img[i]; val b = px[i]
                worst = maxOf(worst, Math.abs(((a shr 16) and 255) - ((b shr 16) and 255)), Math.abs(((a shr 8) and 255) - ((b shr 8) and 255)), Math.abs((a and 255) - (b and 255)))
            }
            assertTrue("${w}x$h decodes and stays within the palette error: worst $worst", d.w == w && d.h == h && img.size == w * h && worst <= 90)
        }
    }

    @Test fun flatAreasPatternsAndTransparency() {
        val w = 90; val h = 60
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (x < 45) 0xFF20A040.toInt() else if ((x + y) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        px[0] = 0x00FF0000
        val img = decode(encode(w, h, listOf(px))).frames[0]
        assertTrue("flat green", near(img[30 * w + 20], 0xFF20A040.toInt(), 40))
        assertTrue("transparent pixel shows white", near(img[0], 0xFFFFFFFF.toInt(), 8))
        val a = img[30 * w + 60]; val b = img[30 * w + 61]
        assertTrue("checker keeps both extremes", (a and 255) != (b and 255))
        // a long flat frame compresses well
        val big = encode(200, 200, listOf(IntArray(40000) { 0xFF336699.toInt() }))
        assertTrue("flat frame is small: ${big.size}", big.size < 3000)
    }

    @Test fun manyFramesAndMath() {
        val frames = (0 until 12).map { f -> IntArray(20 * 10) { if (it % 20 < f + 1) 0xFFFF0000.toInt() else 0xFFFFFFFF.toInt() } }
        val d = decode(encode(20, 10, frames))
        assertTrue("12 frames", d.frames.size == 12 && near(d.frames[11][4 * 20 + 11], 0xFFFF0000.toInt(), 2) && near(d.frames[0][4 * 20 + 11], 0xFFFFFFFF.toInt(), 2))
        assertTrue("sample keeps ends", TimelapseMath.sample(100, 5).toList() == listOf(0, 25, 50, 74, 99))
        assertTrue("sample small", TimelapseMath.sample(3, 10).toList() == listOf(0, 1, 2) && TimelapseMath.sample(0, 5).isEmpty() && TimelapseMath.sample(9, 1).toList() == listOf(8))
        assertTrue("fit", TimelapseMath.fit(4000, 2000, 480) == (480 to 240) && TimelapseMath.fit(300, 200, 480) == (300 to 200) && TimelapseMath.fit(5000, 1, 480).second == 1)
        assertTrue("thin", TimelapseMath.thin(7).toList() == listOf(0, 2, 4, 6) && TimelapseMath.thin(6).toList() == listOf(0, 2, 4, 5) && TimelapseMath.thin(2).toList() == listOf(0, 1))
        assertTrue("frames for", TimelapseMath.framesFor(12, 12) == 144 && TimelapseMath.framesFor(0, 12) == 2)
    }
}
