package com.topz.studio.drawing

/** One undoable step. `bytes` is the memory it pins while it sits in the history. */
interface HistoryEntry {
    val bytes: Long
    fun undo()
    fun redo()
}

/**
 * Undo/redo stacks with a memory budget: the oldest steps are dropped when the total
 * of `bytes` exceeds [limitBytes] (the newest step is always kept). No Android dependencies.
 */
class History(var limitBytes: Long = 128L * 1024 * 1024) {
    private val undoStack = ArrayList<HistoryEntry>()
    private val redoStack = ArrayList<HistoryEntry>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun push(e: HistoryEntry) {
        undoStack.add(e)
        redoStack.clear()
        trim()
    }

    private fun trim() {
        var total = 0L
        for (e in undoStack) total += e.bytes
        while (undoStack.size > 1 && total > limitBytes) total -= undoStack.removeAt(0).bytes
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        val e = undoStack.removeAt(undoStack.size - 1)
        e.undo()
        redoStack.add(e)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        val e = redoStack.removeAt(redoStack.size - 1)
        e.redo()
        undoStack.add(e)
        return true
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
