package com.topz.studio.vecedit

/** Reduces an image to a few representative colours (k-means, deterministic) for full-colour tracing. Pure Kotlin. */
object ColorQuant {
    /** [palette] opaque 0xFFRRGGBB, most frequent first; [index] per pixel (-1 = transparent); [counts] per palette entry. */
    class Result(val palette: IntArray, val index: IntArray, val counts: IntArray)

    private fun r(c: Int) = (c shr 16) and 255
    private fun g(c: Int) = (c shr 8) and 255
    private fun b(c: Int) = c and 255
    private fun d2(c: Int, rr: Int, gg: Int, bb: Int): Int { val dr = r(c) - rr; val dg = g(c) - gg; val db = b(c) - bb; return dr * dr + dg * dg + db * db }
    private fun opaque(c: Int) = (c ushr 24) >= 128

    fun quantize(px: IntArray, k: Int, iters: Int = 8): Result {
        val want = k.coerceIn(1, 32)
        val idx = IntArray(px.size) { -1 }
        val step = maxOf(1, px.size / 20000)
        val sample = ArrayList<Int>()
        var i = 0; while (i < px.size) { if (opaque(px[i])) sample.add(px[i] and 0xFFFFFF); i += step }
        if (sample.isEmpty()) return Result(IntArray(0), idx, IntArray(0))
        // farthest-point start: the first sample, then repeatedly the sample farthest from the chosen centres
        val cr = ArrayList<Int>(); val cg = ArrayList<Int>(); val cb = ArrayList<Int>()
        fun addC(c: Int) { cr.add(r(c)); cg.add(g(c)); cb.add(b(c)) }
        addC(sample[0])
        val far = IntArray(sample.size) { d2(sample[it], cr[0], cg[0], cb[0]) }
        while (cr.size < want) {
            var best = 0; for (j in far.indices) if (far[j] > far[best]) best = j
            if (far[best] == 0) break                       // fewer distinct colours than asked for
            addC(sample[best])
            val n = cr.size - 1
            for (j in far.indices) { val d = d2(sample[j], cr[n], cg[n], cb[n]); if (d < far[j]) far[j] = d }
        }
        val n = cr.size
        val sr = LongArray(n); val sg = LongArray(n); val sb = LongArray(n); val sc = IntArray(n)
        fun nearest(c: Int): Int { var bi = 0; var bd = Int.MAX_VALUE; for (j in 0 until n) { val d = d2(c, cr[j], cg[j], cb[j]); if (d < bd) { bd = d; bi = j } }; return bi }
        repeat(iters) {
            java.util.Arrays.fill(sr, 0L); java.util.Arrays.fill(sg, 0L); java.util.Arrays.fill(sb, 0L); java.util.Arrays.fill(sc, 0)
            for (c in sample) { val j = nearest(c); sr[j] += r(c).toLong(); sg[j] += g(c).toLong(); sb[j] += b(c).toLong(); sc[j]++ }
            for (j in 0 until n) if (sc[j] > 0) { cr[j] = (sr[j] / sc[j]).toInt(); cg[j] = (sg[j] / sc[j]).toInt(); cb[j] = (sb[j] / sc[j]).toInt() }
        }
        val raw = IntArray(px.size) { -1 }; val cnt = IntArray(n)
        for (p in px.indices) if (opaque(px[p])) { val j = nearest(px[p] and 0xFFFFFF); raw[p] = j; cnt[j]++ }
        val order = (0 until n).filter { cnt[it] > 0 }.sortedByDescending { cnt[it] }
        val remap = IntArray(n) { -1 }; order.forEachIndexed { rank, j -> remap[j] = rank }
        for (p in px.indices) if (raw[p] >= 0) idx[p] = remap[raw[p]]
        val pal = IntArray(order.size) { (0xFF shl 24) or (cr[order[it]] shl 16) or (cg[order[it]] shl 8) or cb[order[it]] }
        return Result(pal, idx, IntArray(order.size) { cnt[order[it]] })
    }

    /** Stacked layer mask: every opaque pixel whose rank is [rank] or later. Painting the layers in rank order leaves no gaps between neighbouring colours. */
    fun stackMask(index: IntArray, rank: Int) = BooleanArray(index.size) { index[it] >= rank }
}
