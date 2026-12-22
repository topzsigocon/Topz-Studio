package com.topz.studio.gesture

/** What a recognised gesture does. Stored in settings by [key]. */
enum class GestureAction(val key: String, val label: String) {
    NONE("none", "Off"), UNDO("undo", "Undo"), REDO("redo", "Redo"), PICKER("picker", "Pick colour");

    companion object {
        fun fromKey(k: String?, default: GestureAction): GestureAction = values().firstOrNull { it.key == k?.trim()?.lowercase() } ?: default
    }
}

enum class TapKind { NONE, TWO, THREE }

/**
 * Recognises multi-finger taps and a still long-press from raw pointer events.
 * Pure Kotlin (no Android types) so the timing and movement rules can be tested on a JVM.
 *
 * A tap = 2 or 3 fingers that all lift within [tapMs] of the first touch without any finger moving more than [slopPx].
 * A hold = one finger that stays within [slopPx] for [holdMs].
 */
class TapGestures(var tapMs: Long = 300L, var holdMs: Long = 500L, var slopPx: Float = 24f) {
    private val sx = FloatArray(MAX_ID)
    private val sy = FloatArray(MAX_ID)
    private var count = 0
    private var maxCount = 0
    private var firstDown = 0L
    private var moved = false
    private var holdFired = false

    fun pointerDown(id: Int, x: Float, y: Float, t: Long) {
        if (id !in 0 until MAX_ID) return
        if (count == 0) { maxCount = 0; moved = false; holdFired = false; firstDown = t }
        sx[id] = x; sy[id] = y
        count++
        if (count > maxCount) maxCount = count
    }

    fun pointerMove(id: Int, x: Float, y: Float) {
        if (id !in 0 until MAX_ID || count == 0) return
        val dx = x - sx[id]; val dy = y - sy[id]
        if (dx * dx + dy * dy > slopPx * slopPx) moved = true
    }

    /** Returns the tap recognised when the LAST finger lifts, otherwise [TapKind.NONE]. */
    fun pointerUp(id: Int, t: Long): TapKind {
        if (id !in 0 until MAX_ID || count == 0) return TapKind.NONE
        count--
        if (count > 0) return TapKind.NONE
        val ok = !moved && !holdFired && t - firstDown <= tapMs
        return if (!ok) TapKind.NONE else when (maxCount) { 2 -> TapKind.TWO; 3 -> TapKind.THREE; else -> TapKind.NONE }
    }

    /** True once when a single still finger has been held long enough. Call it from a timer. */
    fun holdDue(t: Long): Boolean {
        if (count == 1 && maxCount == 1 && !moved && !holdFired && t - firstDown >= holdMs) { holdFired = true; return true }
        return false
    }

    fun cancel() { count = 0; maxCount = 0; moved = false; holdFired = false }

    private companion object { const val MAX_ID = 32 }
}
