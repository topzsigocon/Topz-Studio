package com.topz.studio.vecedit

import com.topz.studio.vecedit.SelectOps.Mode
import com.topz.studio.vecedit.SelectOps.Sig
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectOpsTest {
    private val RED = 0xFFFF0000.toInt(); private val RED2 = 0xFFF01010.toInt(); private val BLUE = 0xFF0000FF.toInt()
    private val BLACK = 0xFF000000.toInt(); private val WHITE = 0xFFFFFFFF.toInt()

    @Test fun distanceAndSame() {
        assertTrue("identical", SelectOps.distance(RED, RED) == 0f)
        assertTrue("black-white about 1: ${SelectOps.distance(BLACK, WHITE)}", SelectOps.distance(BLACK, WHITE) > 0.95f)
        assertTrue("near reds close", SelectOps.distance(RED, RED2) < 0.08f)
        assertTrue("red-blue far", SelectOps.distance(RED, BLUE) > 0.4f)
        assertTrue("symmetric", SelectOps.distance(RED, BLUE) == SelectOps.distance(BLUE, RED))
        assertTrue("none = none", SelectOps.same(null, null, 0f))
        assertTrue("none != colour", !SelectOps.same(null, RED, 1f) && !SelectOps.same(RED, null, 1f))
        assertTrue("tolerance", !SelectOps.same(RED, RED2, 0f) && SelectOps.same(RED, RED2, 0.1f))
    }

    @Test fun selectSameModes() {
        val all = listOf(
            Sig(RED, BLACK, 0.3f, 1f, 0, 0),   // 0
            Sig(RED2, BLACK, 0.3f, 1f, 0, 0),  // 1
            Sig(BLUE, BLACK, 1.0f, 0.5f, 0, 1),// 2
            Sig(RED, null, 0.3f, 1f, 1, 1),    // 3
            Sig(null, BLACK, 0.3f, 1f, 0, 0))  // 4
        val ref = all[0]
        assertTrue("fill exact", SelectOps.selectSame(all, ref, Mode.FILL, 0f) == listOf(0, 3))
        assertTrue("fill tolerant", SelectOps.selectSame(all, ref, Mode.FILL, 0.1f) == listOf(0, 1, 3))
        assertTrue("stroke", SelectOps.selectSame(all, ref, Mode.STROKE, 0f) == listOf(0, 1, 2, 4))
        assertTrue("fill and stroke", SelectOps.selectSame(all, ref, Mode.FILL_AND_STROKE, 0f) == listOf(0))
        assertTrue("stroke width", SelectOps.selectSame(all, ref, Mode.STROKE_WIDTH, 0f) == listOf(0, 1, 4))
        assertTrue("opacity", SelectOps.selectSame(all, ref, Mode.OPACITY, 0f) == listOf(0, 1, 3, 4))
        assertTrue("kind", SelectOps.selectSame(all, ref, Mode.KIND, 0f) == listOf(0, 1, 2, 4))
        assertTrue("layer", SelectOps.selectSame(all, ref, Mode.LAYER, 0f) == listOf(0, 1, 4))
    }

    @Test fun byColourAndInvert() {
        val all = listOf(Sig(RED, null, 0.3f, 1f, 0, 0), Sig(null, RED2, 0.3f, 1f, 0, 0), Sig(BLUE, BLACK, 0.3f, 1f, 0, 0), Sig(null, null, 0f, 1f, 0, 0))
        assertTrue("fill or stroke", SelectOps.selectByColour(all, RED, 0.1f) == listOf(0, 1))
        assertTrue("strict", SelectOps.selectByColour(all, RED, 0f) == listOf(0))
        assertTrue("black matches only a stroke", SelectOps.selectByColour(all, BLACK, 0f) == listOf(2))
        assertTrue("invert", SelectOps.invert(4, listOf(1, 2)) == listOf(0, 3))
        assertTrue("invert empty / all", SelectOps.invert(3, emptyList()) == listOf(0, 1, 2) && SelectOps.invert(2, listOf(0, 1)).isEmpty())
    }
}
