package com.joebywan.daybook

import androidx.compose.runtime.saveable.SaverScope
import com.joebywan.daybook.core.Difficulty
import com.joebywan.daybook.data.SavedGame
import com.joebywan.daybook.puzzles.Sudoku
import com.joebywan.daybook.ui.training.HistorySaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The training final board's undo stack in the activity's saved state (a crash report, 1.55.450: a 512 KB Bundle and a
 * TransactionTooLargeException on going to the background). Only the tail is saved, so its size does not grow with the game.
 */
class SavedStateSizeTest {
    @Test
    fun `a deep final board saves only the tail of its undo stack`() {
        val board = Sudoku.generate(1L, Difficulty.EXPERT)
        val deep = List(400) { board }
        val saved = with(HistorySaver) { SaverScope { true }.save(deep) }!!
        println("final board history: ${saved.length} chars saved for ${deep.size} moves")
        assertTrue("saved ${saved.length} chars", saved.length < 64_000)
        val back = HistorySaver.restore(saved)!!
        assertEquals(SavedGame.UNDO_DEPTH, back.size)
    }
}
