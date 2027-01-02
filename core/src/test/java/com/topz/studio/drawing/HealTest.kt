package com.topz.studio.drawing

import org.junit.Assert.assertTrue
import org.junit.Test

class HealTest {
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun r(c: Int) = (c shr 16) and 255
    private fun disc(w: Int, h: Int, cx: Int, cy: Int, rad: Int) = FloatArray(w * h) { i ->
        val x = i % w; val y = i / w; val d = Math.sqrt(((x - cx) * (x - cx) + (y - cy) * (y - cy)).toDouble())
        if (d <= rad) 1f else if (d <= rad + 2) 0.5f else 0f
    }

    @Test fun blemishOnGradientDisappears() {
        val w = 80; val h = 80
        val dst = IntArray(w * h) { i -> val x = i % w; val y = i / w; rgb(60 + x * 2, 90 + y, 120) }
        val src = dst.copyOf()
        val m = disc(w, h, 40, 40, 8)
        for (i in 0 until w * h) if (m[i] > 0f) dst[i] = rgb(10, 10, 10)        // a dark spot
        val out = Heal.heal(dst, src, m, w, h)!!
        var worst = 0
        for (i in 0 until w * h) if (m[i] >= 1f) worst = maxOf(worst, Math.abs(r(out[i]) - r(src[i])))
        assertTrue("inside error $worst", worst <= 3)
        for (i in 0 until w * h) if (m[i] == 0f) assertTrue("outside untouched", out[i] == dst[i])
    }

    @Test fun sourceToneFollowsTheSurroundings() {
        val w = 80; val h = 80
        val dst = IntArray(w * h) { rgb(100, 120, 140) }
        val src = IntArray(w * h) { i -> val x = i % w; rgb(200 + (x % 2) * 10, 200, 200) }   // brighter, a little texture
        val m = disc(w, h, 40, 40, 10)
        val out = Heal.heal(dst, src, m, w, h)!!
        var worst = 0; var tex = false
        for (i in 0 until w * h) if (m[i] >= 1f) { worst = maxOf(worst, Math.abs(r(out[i]) - 100)); if (r(out[i]) != r(out[(i + 1).coerceAtMost(w * h - 1)])) tex = true }
        assertTrue("tone error $worst", worst <= 12)
        assertTrue("texture of the source is kept", tex)
    }

    @Test fun largeAreaUsesCoarseGridAndStillMatches() {
        val w = 300; val h = 300
        val dst = IntArray(w * h) { i -> val x = i % w; val y = i / w; rgb(40 + x / 2, 60 + y / 2, 100) }
        val src = dst.copyOf()
        val m = disc(w, h, 150, 150, 60)
        for (i in 0 until w * h) if (m[i] > 0f) dst[i] = rgb(255, 0, 0)
        val out = Heal.heal(dst, src, m, w, h)!!
        var worst = 0
        for (i in 0 until w * h) if (m[i] >= 1f) worst = maxOf(worst, Math.abs(r(out[i]) - r(src[i])))
        assertTrue("coarse error $worst", worst <= 6)
    }

    @Test fun nothingMarkedOrEverythingMarked() {
        val p = IntArray(100) { rgb(1, 2, 3) }
        assertTrue("none", Heal.heal(p, p, FloatArray(100), 10, 10) == null)
        assertTrue("all", Heal.heal(p, p, FloatArray(100) { 1f }, 10, 10) == null)
    }

    @Test fun spotHealPicksTheMatchingPlace() {
        val W = 200; val H = 120
        val px = IntArray(W * H) { i -> val x = i % W; val y = i / W; rgb((x % 40) * 6, 50 + y, 30) }   // repeats every 40 px across
        val ox = 90; val oy = 40; val w = 30; val h = 30
        val m = FloatArray(w * h) { i -> val x = i % w; val y = i / w; if (x in 8..21 && y in 8..21) 1f else 0f }
        val got = Heal.pickSource(px, W, H, m, ox, oy, w, h, listOf(intArrayOf(10, 0), intArrayOf(40, 0), intArrayOf(0, 33), intArrayOf(-500, 0)))!!
        assertTrue("offset " + got.toList(), got[0] == 40 && got[1] == 0)
        assertTrue("none fits", Heal.pickSource(px, W, H, m, ox, oy, w, h, listOf(intArrayOf(-500, 0))) == null)
        assertTrue("candidates", Heal.candidates(30).size == 48)
    }
}
