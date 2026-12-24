package com.topz.studio.vecedit

import org.junit.Assert.assertTrue
import org.junit.Test

class ColorQuantTest {
    private val RED = 0xFFFF0000.toInt(); private val GREEN = 0xFF00FF00.toInt(); private val BLUE = 0xFF0000FF.toInt()

    @Test fun quantizeFindsTheMainColours() {
        // 60 % red, 30 % green, 10 % blue, a little noise on each, plus transparent pixels
        val px = IntArray(1000) { i -> when { i < 600 -> RED + (i % 5); i < 900 -> GREEN; else -> BLUE } }
        px[3] = 0x00123456; px[700] = 0x00FFFFFF
        val q = ColorQuant.quantize(px, 3)
        assertTrue("three colours: ${q.palette.size}", q.palette.size == 3)
        assertTrue("most frequent first", q.counts[0] >= q.counts[1] && q.counts[1] >= q.counts[2])
        assertTrue("red is the biggest", (q.palette[0] shr 16 and 255) > 250 && (q.palette[0] and 255) < 10)
        assertTrue("transparent kept out", q.index[3] == -1 && q.index[700] == -1)
        assertTrue("counts add up", q.counts.sum() == 998)
        assertTrue("same colour, same index", q.index[0] == q.index[100] && q.index[650] == q.index[800] && q.index[0] != q.index[650] && q.index[650] != q.index[950])
        val again = ColorQuant.quantize(px, 3)
        assertTrue("deterministic", again.palette.contentEquals(q.palette) && again.index.contentEquals(q.index))
    }

    @Test fun fewerColoursThanAsked() {
        val px = IntArray(100) { if (it < 50) RED else BLUE }
        val q = ColorQuant.quantize(px, 8)
        assertTrue("collapses to 2: ${q.palette.size}", q.palette.size == 2)
        val one = ColorQuant.quantize(px, 1)
        assertTrue("k=1 gives one", one.palette.size == 1 && one.counts[0] == 100)
        val none = ColorQuant.quantize(IntArray(10), 4)
        assertTrue("all transparent", none.palette.isEmpty() && none.index.all { it == -1 })
    }

    @Test fun stackedMasks() {
        val idx = intArrayOf(0, 1, 2, -1, 1)
        assertTrue("rank 0 = all opaque", ColorQuant.stackMask(idx, 0).toList() == listOf(true, true, true, false, true))
        assertTrue("rank 1", ColorQuant.stackMask(idx, 1).toList() == listOf(false, true, true, false, true))
        assertTrue("rank 2", ColorQuant.stackMask(idx, 2).toList() == listOf(false, false, true, false, false))
    }
}
