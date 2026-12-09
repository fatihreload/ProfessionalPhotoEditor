package com.fatih.photoeditor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryStateTest {
    @Test
    fun pushUndoRedo() {
        var h = HistoryState(present = 0).push(1).push(2)
        assertEquals(2, h.present)
        h = h.undo()
        assertEquals(1, h.present)
        assertTrue(h.canRedo)
        h = h.redo()
        assertEquals(2, h.present)
        assertFalse(h.canRedo)
    }

    @Test
    fun pushClearsRedo() {
        val h = HistoryState(present = 0).push(1).undo().push(5)
        assertFalse(h.canRedo)
        assertEquals(5, h.present)
        assertEquals(listOf(0), h.past)
    }

    @Test
    fun duplicateValueIsIgnored() {
        val h = HistoryState(present = 1)
        assertSame(h, h.push(1))
    }

    @Test
    fun undoAndRedoAtBoundsAreNoOps() {
        val h = HistoryState(present = 1)
        assertSame(h, h.undo())
        assertSame(h, h.redo())
    }

    @Test
    fun historyIsCapped() {
        var h = HistoryState(present = 0)
        for (i in 1..250) h = h.push(i)
        assertEquals(HistoryState.MAX_ENTRIES, h.past.size)
        assertEquals(250, h.present)
    }
}
