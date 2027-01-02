package com.topz.studio.timelapse

import org.junit.Assert.assertTrue
import org.junit.Test

class VideoMathTest {
    private fun b(x: Byte) = x.toInt() and 255

    @Test fun sizesAreMultiplesOfSixteen() {
        assertTrue("480", VideoMath.align16(480) == 480)
        assertTrue("481", VideoMath.align16(481) == 496)
        assertTrue("854", VideoMath.align16(854) == 864)
        assertTrue("tiny", VideoMath.align16(3) == 16)
    }

    @Test fun timesAndRates() {
        assertTrue("pts0", VideoMath.ptsUs(0, 24) == 0L)
        assertTrue("pts24", VideoMath.ptsUs(24, 24) == 1_000_000L)
        assertTrue("pts1", VideoMath.ptsUs(1, 30) == 33_333L)
        assertTrue("hold", VideoMath.holdFrames(1500, 24) == 36)
        assertTrue("rate floor", VideoMath.bitRate(64, 64, 24) == 800_000)
        assertTrue("rate mid", VideoMath.bitRate(480, 864, 24) == 1_990_656)
        assertTrue("rate cap", VideoMath.bitRate(4000, 4000, 60) == 8_000_000)
    }

    @Test fun shortDrawingsAreSlowedDown() {
        assertTrue("86 steps in 25 s", VideoMath.repeatPerFrame(600, 86) == 6)
        assertTrue("many steps", VideoMath.repeatPerFrame(600, 600) == 1 && VideoMath.repeatPerFrame(144, 1000) == 1)
        assertTrue("two steps are capped", VideoMath.repeatPerFrame(600, 2) == 24)
        assertTrue("none", VideoMath.repeatPerFrame(600, 0) == 1)
    }

    @Test fun yuvOfWhiteBlackRedGreenBlue() {
        fun one(c: Int): IntArray { val r = VideoMath.toYuv420(IntArray(4) { c }, 2, 2); return intArrayOf(b(r.y[0]), b(r.u[0]), b(r.v[0])) }
        val white = one(0xFFFFFFFF.toInt()); val black = one(0xFF000000.toInt())
        assertTrue("white " + white.toList(), white[0] == 235 && white[1] == 128 && white[2] == 128)
        assertTrue("black " + black.toList(), black[0] == 16 && black[1] == 128 && black[2] == 128)
        val red = one(0xFFFF0000.toInt()); assertTrue("red " + red.toList(), Math.abs(red[0] - 82) <= 1 && Math.abs(red[1] - 90) <= 1 && red[2] >= 239)
        val blue = one(0xFF0000FF.toInt()); assertTrue("blue " + blue.toList(), Math.abs(blue[0] - 41) <= 1 && blue[1] >= 239 && Math.abs(blue[2] - 110) <= 1)
        val clear = one(0x00000000); assertTrue("transparent is paper", clear[0] == 235)
    }

    @Test fun planeSizesAndChromaAveraging() {
        val w = 4; val h = 2
        val px = IntArray(w * h) { if ((it % w) < 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val r = VideoMath.toYuv420(px, w, h)
        assertTrue("sizes", r.y.size == 8 && r.u.size == 2 && r.v.size == 2)
        assertTrue("left dark right bright", b(r.y[0]) == 16 && b(r.y[3]) == 235)
    }
}
