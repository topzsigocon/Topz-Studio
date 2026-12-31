package com.topz.studio.subject

import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectMaskTest {
    private fun solid(w: Int, h: Int, c: Int) = IntArray(w * h) { c }

    @Test fun prepareHasTheModelShapeAndIsNormalised() {
        val t = SubjectMask.prepare(solid(50, 30, 0xFFFFFFFF.toInt()), 50, 30)
        assertTrue("size", t.size == 3 * 320 * 320)
        // white / max = 1.0 -> (1 - mean) / std
        assertTrue("red", Math.abs(t[0] - (1f - 0.485f) / 0.229f) < 1e-4f)
        assertTrue("blue", Math.abs(t[2 * 320 * 320] - (1f - 0.406f) / 0.225f) < 1e-4f)
    }

    @Test fun prepareShrinksBigPicturesByAveraging() {
        val w = 960; val h = 640
        val px = IntArray(w * h) { i -> if ((i % w) < w / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val t = SubjectMask.prepare(px, w, h)
        val left = t[10 * 320 + 10]; val right = t[10 * 320 + 300]
        assertTrue("left dark, right bright", left < right - 1f)
    }

    @Test fun transparentPixelsCountAsWhitePaper() {
        val a = SubjectMask.prepare(solid(10, 10, 0x00000000), 10, 10)
        val b = SubjectMask.prepare(solid(10, 10, 0xFFFFFFFF.toInt()), 10, 10)
        assertTrue("same", Math.abs(a[5] - b[5]) < 1e-4f)
    }

    @Test fun finishStretchesAndEnlarges() {
        val p = FloatArray(320 * 320) { i -> if ((i % 320) < 160) 0.1f else 0.9f }
        val m = SubjectMask.finish(p, 640, 640)
        assertTrue("size", m.size == 640 * 640)
        assertTrue("left empty", (m[100 * 640 + 20].toInt() and 255) < 10)
        assertTrue("right full", (m[100 * 640 + 620].toInt() and 255) > 245)
    }

    @Test fun flatOutputGivesNothing() {
        val m = SubjectMask.finish(FloatArray(320 * 320) { 0.3f }, 20, 20)
        assertTrue("empty", m.all { it.toInt() == 0 })
    }

    @Test fun thresholdGrowShrinkFeather() {
        val w = 21; val h = 21
        val a = ByteArray(w * h); for (y in 8..12) for (x in 8..12) a[y * w + x] = 255.toByte()
        val g = SubjectMask.grow(a, w, h, 2)
        assertTrue("grown", (g[6 * w + 6].toInt() and 255) == 255 && (g[5 * w + 5].toInt() and 255) == 0)
        val s = SubjectMask.grow(a, w, h, -2)
        assertTrue("shrunk", (s[10 * w + 10].toInt() and 255) == 255 && (s[8 * w + 8].toInt() and 255) == 0)
        val f = SubjectMask.feather(a, w, h, 2)
        val edge = f[8 * w + 8].toInt() and 255
        assertTrue("soft edge", edge in 1..254)
        val th = SubjectMask.threshold(ByteArray(4) { (it * 80).toByte() }, 100)
        assertTrue("threshold", th.map { it.toInt() and 255 } == listOf(0, 0, 255, 255))
    }

    @Test fun refineAndCoverage() {
        val w = 40; val h = 40
        val a = ByteArray(w * h) { i -> if ((i % w) in 10..29) 200.toByte() else 20.toByte() }
        val r = SubjectMask.refine(a, w, h, 50, 0, 0)
        val c = SubjectMask.coverage(r)
        assertTrue("half", Math.abs(c - 0.5f) < 0.01f)
    }

    @Test fun guidedFilterSnapsTheEdgeToThePicture() {
        val w = 100; val h = 40
        val guide = ByteArray(w * h) { if ((it % w) < 50) 0 else 255.toByte() }      // sharp edge at x = 50
        val cov = ByteArray(w * h) { val x = it % w; (255 * (1f / (1f + Math.exp(-(x - 46) / 2.0))).toFloat()).toInt().toByte() } // soft edge centred at 46
        val g = SubjectMask.guided(cov, guide, w, h, 6)
        var edge = -1; for (x in 0 until w) if ((g[20 * w + x].toInt() and 255) >= 128) { edge = x; break }
        var edge0 = -1; for (x in 0 until w) if ((cov[20 * w + x].toInt() and 255) >= 128) { edge0 = x; break }
        assertTrue("moved towards 50: " + edge0 + " -> " + edge, edge >= 49 && edge <= 51 && edge0 <= 47)
    }

    @Test fun holesAndSpecks() {
        val w = 30; val h = 30
        val a = ByteArray(w * h)
        for (y in 5..24) for (x in 5..24) a[y * w + x] = 255.toByte()
        for (y in 12..13) for (x in 12..13) a[y * w + x] = 0          // 4 px hole inside
        a[1 * w + 1] = 255.toByte(); a[1 * w + 2] = 255.toByte()      // 2 px speck outside
        val f = SubjectMask.fillHoles(a, w, h, 5)
        assertTrue("hole filled", (f[12 * w + 12].toInt() and 255) == 255)
        assertTrue("outside untouched", (f[0].toInt() and 255) == 0)
        assertTrue("off keeps hole", (SubjectMask.fillHoles(a, w, h, 0)[12 * w + 12].toInt() and 255) == 0)
        val r = SubjectMask.removeSpecks(a, w, h, 5)
        assertTrue("speck gone", (r[1 * w + 1].toInt() and 255) == 0)
        assertTrue("subject kept", (r[10 * w + 10].toInt() and 255) == 255)
    }

    @Test fun editsOverrideAndStampIsRound() {
        val w = 20; val h = 20
        val mask = ByteArray(w * h) { if ((it % w) < 10) 255.toByte() else 0 }
        val e = ByteArray(w * h)
        SubjectMask.stamp(e, w, h, 15, 10, 3, 1); SubjectMask.stamp(e, w, h, 3, 10, 2, 2)
        val m = SubjectMask.applyEdits(mask, e)
        assertTrue("added", (m[10 * w + 15].toInt() and 255) == 255)
        assertTrue("corner of the dab stays out", (m[8 * w + 18].toInt() and 255) == 0)
        assertTrue("removed", (m[10 * w + 3].toInt() and 255) == 0)
        assertTrue("untouched", (m[2 * w + 2].toInt() and 255) == 255)
    }

    @Test fun baseWithEverythingOffEqualsThreshold() {
        val w = 16; val h = 16
        val cov = ByteArray(w * h) { if ((it % w) < 8) 200.toByte() else 30 }
        val b = SubjectMask.base(cov, null, w, h, SubjectMask.Params(50, 0, 0, 0, 0, 0))
        assertTrue("same as threshold", b.contentEquals(SubjectMask.threshold(cov, 127)))
    }
}
