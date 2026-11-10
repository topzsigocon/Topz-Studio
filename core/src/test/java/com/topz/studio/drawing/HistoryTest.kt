package com.topz.studio.drawing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private class Step(override val bytes: Long, val log: MutableList<String>, val name: String) : HistoryEntry {
        override fun undo() { log.add("undo $name") }
        override fun redo() { log.add("redo $name") }
    }

    @Test fun undoRedoOrder() {
        val log = mutableListOf<String>()
        val h = History()
        h.push(Step(10, log, "a")); h.push(Step(10, log, "b"))
        assertTrue(h.undo()); assertTrue(h.undo()); assertFalse(h.undo())
        assertTrue(h.redo()); assertTrue(h.redo()); assertFalse(h.redo())
        assertEquals(listOf("undo b", "undo a", "redo a", "redo b"), log)
    }

    @Test fun newPushClearsRedo() {
        val log = mutableListOf<String>()
        val h = History()
        h.push(Step(1, log, "a")); h.undo()
        assertTrue(h.canRedo)
        h.push(Step(1, log, "b"))
        assertFalse(h.canRedo)
    }

    @Test fun memoryBudgetDropsOldestButKeepsNewest() {
        val log = mutableListOf<String>()
        val h = History(limitBytes = 100)
        h.push(Step(60, log, "a")); h.push(Step(60, log, "b")); h.push(Step(60, log, "c"))
        assertEquals(1, h.undoCount)
        h.undo()
        assertEquals(listOf("undo c"), log)
    }
}
