package com.joebywan.daybook.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.joebywan.daybook.core.Levels
import com.joebywan.daybook.core.PuzzleRegistry
import com.joebywan.daybook.data.LevelProgress
import com.joebywan.daybook.data.LevelSolve
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The level's tiles drawn, and a puzzle left out of Levels by touch (issue #613): the mark in the tile's corner, the
 * question, the answer, and the replacement in its place. A solved board has no mark, and the tile itself still plays.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LevelLeaveOutUiTest {

    @get:Rule val rule = createComposeRule()

    private fun name(id: String) = PuzzleRegistry.byId(id)!!.displayName

    @Test
    fun `the corner mark asks, and leaving out puts another puzzle in the tile's place`() {
        val plan = Levels.plan(1)
        val (done, out) = plan[0].puzzleId to plan[1].puzzleId
        val solves = setOf(LevelSolve(1, done, 60, 0).encode())
        var progress by mutableStateOf(LevelProgress.of(emptySet(), solves))
        var played: String? = null
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(375.dp)) {
                    LevelGrid(
                        progress, 1, onPlay = { played = it }, onAllLevels = {}, height = 537.dp,
                        onLeaveOut = { id -> progress = LevelProgress.of(emptySet(), solves, progress.leftOut + id) },
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("Leave ${name(done)} out of Levels").assertDoesNotExist()
        val before = rule.onNodeWithText(name(out), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

        // "Keep it" changes nothing.
        rule.onNodeWithContentDescription("Leave ${name(out)} out of Levels").performClick()
        rule.onNodeWithText("Leave ${name(out)} out of Levels?").assertIsDisplayed()
        rule.onNodeWithText("Keep it").performClick()
        rule.onNodeWithText(name(out), useUnmergedTree = true).assertIsDisplayed()

        rule.onNodeWithContentDescription("Leave ${name(out)} out of Levels").performClick()
        rule.onNodeWithText("Another puzzle takes its place. You can bring it back in Settings.").assertIsDisplayed()
        rule.onNodeWithText("Leave out").performClick()
        rule.waitForIdle()

        val replacement = progress.plan(1)[1].puzzleId
        assertEquals(setOf(out), progress.leftOut)
        rule.onNodeWithText(name(out), useUnmergedTree = true).assertDoesNotExist()
        val after = rule.onNodeWithText(name(replacement), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("the replacement sits where the puzzle was", before.center.y, after.center.y, 1f)
        assertEquals(before.center.x, after.center.x, 1f)

        // The tile under the mark still opens its board.
        rule.onNodeWithText(name(replacement), useUnmergedTree = true).performClick()
        assertEquals(replacement, played)
    }

    @Test
    fun `at the floor the question says why it cannot`() {
        val out = Levels.plan(1)[1].puzzleId
        val spare = (Levels.POOL - out).take(Levels.POOL.size - Levels.MIN_IN).toSet()
        var asked = false
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(375.dp)) {
                    LevelGrid(LevelProgress.of(setOf("1|${Levels.POOL.size}|${Levels.LATEST}"), emptySet(), spare), 1, onPlay = {}, onAllLevels = {}, height = 537.dp, onLeaveOut = { asked = true })
                }
            }
        }
        rule.onNodeWithContentDescription("Leave ${name(out)} out of Levels").performClick()
        rule.onNodeWithText("Levels needs ${Levels.MIN_IN} puzzles").assertIsDisplayed()
        rule.onNodeWithText("OK").performClick()
        assertEquals(false, asked)
    }
}
