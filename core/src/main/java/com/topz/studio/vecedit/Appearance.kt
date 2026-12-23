package com.topz.studio.vecedit

/** One extra fill or stroke in an object's Appearance stack (pure data, no Android types). */
class AppItem(var isStroke: Boolean, var color: Int, var width: Float = 0.3f, var alpha: Float = 1f, var below: Boolean = false) {
    fun copy() = AppItem(isStroke, color, width, alpha, below)
    fun toTsv() = "${if (isStroke) 1 else 0}\t$color\t$width\t$alpha\t${if (below) 1 else 0}"
}

object Appearance {
    /** Items painted before the object's own fill and stroke (in list order), then the ones painted after. */
    fun below(items: List<AppItem>) = items.filter { it.below }
    fun above(items: List<AppItem>) = items.filter { !it.below }

    /** Moves item [i] one step in paint order (up = towards the top of the stack). Crossing the base shifts it to the other side. */
    fun move(items: MutableList<AppItem>, i: Int, up: Boolean): Boolean {
        if (i !in items.indices) return false
        val it = items[i]
        val same = if (it.below) below(items) else above(items)
        val pos = same.indexOf(it)
        if (up) {
            if (it.below) {
                if (pos == same.lastIndex) { it.below = false; items.removeAt(i); items.add(firstAboveIndex(items), it); return true }
                swapWith(items, it, same[pos + 1])
            } else {
                if (pos == same.lastIndex) return false
                swapWith(items, it, same[pos + 1])
            }
        } else {
            if (!it.below) {
                if (pos == 0) { it.below = true; items.removeAt(i); items.add(lastBelowIndex(items) + 1, it); return true }
                swapWith(items, it, same[pos - 1])
            } else {
                if (pos == 0) return false
                swapWith(items, it, same[pos - 1])
            }
        }
        return true
    }

    private fun swapWith(items: MutableList<AppItem>, a: AppItem, b: AppItem) {
        val ia = items.indexOf(a); val ib = items.indexOf(b)
        items[ia] = b; items[ib] = a
    }
    private fun firstAboveIndex(items: List<AppItem>): Int { val i = items.indexOfFirst { !it.below }; return if (i < 0) items.size else i }
    private fun lastBelowIndex(items: List<AppItem>) = items.indexOfLast { it.below }

    /** Short label for the list ("Stroke 2.0 mm, above"). */
    fun label(it: AppItem) = (if (it.isStroke) "Stroke" else "Fill") + (if (it.isStroke) " ${"%.1f".format(java.util.Locale.US, it.width)}" else "") + if (it.below) " (below)" else ""
}
