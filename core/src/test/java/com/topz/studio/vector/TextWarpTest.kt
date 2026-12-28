package com.topz.studio.vector

import org.junit.Assert.assertTrue
import org.junit.Test

class TextWarpTest {
    private fun m(type: Int, a: Float, x: Float, y: Float): FloatArray { val o = FloatArray(2); TextWarp.map(type, a, x, y, 0f, 0f, 100f, 20f, o); return o }
    private fun near(a: Float, b: Float, e: Float = 0.01f) = Math.abs(a - b) <= e

    @Test fun zeroChangesNothing() {
        for (t in 1..9) {
            val o = m(t, 0f, 37f, 5f)
            assertTrue("type $t", o[0] == 37f && o[1] == 5f)
        }
        val n = m(TextWarp.NONE, 1f, 37f, 5f)
        assertTrue("none", n[0] == 37f && n[1] == 5f)
        val d = FloatArray(2); TextWarp.map(TextWarp.ARC, 1f, 5f, 5f, 0f, 0f, 0f, 20f, d)
        assertTrue("empty box", d[0] == 5f && d[1] == 5f)
    }

    @Test fun arcKeepsTheMiddle() {
        val c = m(TextWarp.ARC, 1f, 50f, 10f)
        assertTrue("centre stays ${c[0]},${c[1]}", near(c[0], 50f) && near(c[1], 10f))
        // full bend = half a circle: the radius is width / PI, the ends are level with the circle centre
        val r = 100f / Math.PI.toFloat()
        val left = m(TextWarp.ARC, 1f, 0f, 10f); val right = m(TextWarp.ARC, 1f, 100f, 10f)
        assertTrue("left ${left[0]},${left[1]}", near(left[0], 50f - r, 0.05f) && near(left[1], 10f + r, 0.05f))
        assertTrue("right ${right[0]},${right[1]}", near(right[0], 50f + r, 0.05f) && near(right[1], 10f + r, 0.05f))
        val top = m(TextWarp.ARC, 1f, 50f, 0f)
        assertTrue("top of the letters is further out ${top[1]}", near(top[1], 0f))
        val q = m(TextWarp.ARC, 0.5f, 0f, 10f)
        assertTrue("half bend: ends are lower than the middle", q[1] > 10f && q[0] > 0f)
    }

    @Test fun arcNegativeBendsTheOtherWay() {
        val left = m(TextWarp.ARC, -1f, 0f, 10f)
        assertTrue("ends go up ${left[1]}", left[1] < 10f)
        val c = m(TextWarp.ARC, -1f, 50f, 10f)
        assertTrue("centre stays", near(c[0], 50f) && near(c[1], 10f))
        // letters stay upright: the top of a letter is nearer the circle centre than its bottom (centre is above)
        val top = m(TextWarp.ARC, -1f, 50f, 0f); val bot = m(TextWarp.ARC, -1f, 50f, 20f)
        assertTrue("top ${top[1]} above bottom ${bot[1]}", top[1] < bot[1])
    }

    @Test fun circleClosesTheRing() {
        val a = m(TextWarp.CIRCLE, 1f, 0f, 10f); val b = m(TextWarp.CIRCLE, 1f, 100f, 10f)
        assertTrue("start and end meet ${a[0]},${a[1]} ${b[0]},${b[1]}", near(a[0], b[0], 0.05f) && near(a[1], b[1], 0.05f))
        val r = 100f / (2f * Math.PI.toFloat())
        assertTrue("on the circle bottom", near(a[1], 10f + 2f * r, 0.05f) && near(a[0], 50f, 0.05f))
        val t = m(TextWarp.CIRCLE, 1f, 50f, 10f)
        assertTrue("middle of the text is at the top", near(t[0], 50f) && near(t[1], 10f))
        val o = m(TextWarp.CIRCLE, 1f, 25f, 10f)   // a quarter of the way: a quarter of the ring
        assertTrue("quarter ${o[0]},${o[1]}", near(o[0], 50f - r, 0.05f) && near(o[1], 10f + r, 0.05f))
    }

    @Test fun archAndWaves() {
        val e = m(TextWarp.ARCH, 1f, 0f, 10f); val mid = m(TextWarp.ARCH, 1f, 50f, 10f)
        assertTrue("ends stay", near(e[1], 10f) && near(e[0], 0f))
        assertTrue("middle rises by a quarter of the width ${mid[1]}", near(mid[1], 10f - 25f) && near(mid[0], 50f))
        val f = m(TextWarp.FLAG, 1f, 25f, 10f)
        assertTrue("flag peak ${f[1]}", near(f[1], 10f + 0.6f * 20f))
        val w0 = m(TextWarp.WAVE, 1f, 0f, 10f); val w1 = m(TextWarp.WAVE, 1f, 100f, 10f)
        assertTrue("wave ends stay", near(w0[1], 10f) && near(w1[1], 10f))
        val w2 = m(TextWarp.WAVE, 1f, 12.5f, 10f)
        assertTrue("wave peak ${w2[1]}", near(w2[1], 10f + 0.5f * 20f))
    }

    @Test fun stretchingWarps() {
        val b = m(TextWarp.BULGE, 0.5f, 50f, 0f)
        assertTrue("bulge top ${b[1]}", near(b[1], 10f + (0f - 10f) * 1.5f))
        val e = m(TextWarp.BULGE, 0.5f, 0f, 0f)
        assertTrue("bulge ends stay", near(e[1], 0f))
        val p = m(TextWarp.BULGE, -1f, 50f, 0f)
        assertTrue("pinch never reaches zero ${p[1]}", p[1] > 9f && p[1] < 10f)
        val rl = m(TextWarp.RISE, 1f, 0f, 0f); val rr = m(TextWarp.RISE, 1f, 100f, 0f)
        assertTrue("rise: left smaller ${rl[1]}, right taller ${rr[1]}", rl[1] > 0f && rr[1] < 0f && near(rl[1], 10f - 10f * 0.2f) && near(rr[1], 10f - 10f * 1.8f))
        val s = m(TextWarp.SQUEEZE, 1f, 100f, 10f)
        assertTrue("squeeze pinches the middle ${s[0]}", near(s[0], 50f + 50f * 0.3f))
        val s2 = m(TextWarp.SQUEEZE, 1f, 100f, 0f)
        assertTrue("squeeze leaves the top edge ${s2[0]}", near(s2[0], 100f))
    }

    @Test fun fisheye() {
        val c = m(TextWarp.FISHEYE, 1f, 50f, 10f)
        assertTrue("centre stays", near(c[0], 50f) && near(c[1], 10f))
        val o = m(TextWarp.FISHEYE, 1f, 60f, 10f)
        assertTrue("inside points move outward ${o[0]}", o[0] > 60f)
        val far = m(TextWarp.FISHEYE, 1f, 100f, 10f)
        assertTrue("edge of the ellipse stays ${far[0]}", near(far[0], 100f))
        val outside = m(TextWarp.FISHEYE, 1f, 100f, 0f)
        assertTrue("outside the ellipse stays", near(outside[0], 100f) && near(outside[1], 0f))
    }

    @Test fun mapAllInPlace() {
        val pts = floatArrayOf(0f, 10f, 50f, 10f, 100f, 10f, 7f)   // the odd last value is ignored
        TextWarp.mapAll(TextWarp.ARCH, 1f, pts, 0f, 0f, 100f, 20f)
        assertTrue("points ${pts.toList()}", near(pts[1], 10f) && near(pts[3], -15f) && near(pts[5], 10f) && pts[6] == 7f)
    }
}
