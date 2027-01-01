package com.joebywan.daybook

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.joebywan.daybook.ui.dragCountAt
import com.joebywan.daybook.ui.headingDown
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The drag count (Nonogram's sweep, Shikaku's rectangle; ui/DragAim.kt) is never under the finger: wherever the finger is on the board, the pill stays
 * at least the clearance from its centre and never below it unless off to one side (the hand comes from below).
 */
class DragCountTest {
    @Test
    fun `the count is never under the finger or the hand`() {
        val random = Random(7)
        val pill = Size(44f, 30f)
        val clear = 40f
        repeat(5_000) {
            val box = Size(200f + random.nextFloat() * 800f, 200f + random.nextFloat() * 800f)
            val finger = Offset(random.nextFloat() * box.width, random.nextFloat() * box.height)
            val down = random.nextBoolean()
            val leftHand = random.nextBoolean()
            val rect = Rect(dragCountAt(finger, pill, box, clear, down, leftHand), pill)
            val dx = maxOf(rect.left - finger.x, 0f, finger.x - rect.right)
            val dy = maxOf(rect.top - finger.y, 0f, finger.y - rect.bottom)
            assertTrue("$finger in $box: $rect", dx * dx + dy * dy >= clear * clear * 0.99f)
            // Lower than the finger only off to one side (at the very top), never over the hand below it.
            assertTrue("$finger in $box: $rect below the finger", rect.bottom <= finger.y + 0.01f || dx >= clear * 0.99f)
            assertTrue("$finger in $box: $rect off the top", rect.top >= 0f)
            // A drag heading down or up's pill keeps off the column, so it never hides the squares ahead.
            if (down) assertTrue("$finger in $box: $rect over the column", dx >= clear * 0.99f)
            assertTrue("$finger in $box: $rect off the side", rect.left >= 0f && rect.right <= box.width)
            // Beside the finger, it is on the side away from the hand (issue #611) wherever the pill fits there.
            if (rect.bottom > finger.y - clear) {
                val away = if (leftHand) finger.x + clear + pill.width <= box.width else finger.x - clear - pill.width >= 0f
                assertTrue("$finger in $box: $rect on the hand's side", (rect.left > finger.x) == (leftHand == away))
            }
        }
    }

    @Test
    fun `beside the finger the count keeps away from the hand, unless it has no room there`() {
        val pill = Size(44f, 30f)
        val box = Size(400f, 400f)
        fun x(fingerX: Float, leftHand: Boolean) = dragCountAt(Offset(fingerX, 200f), pill, box, 40f, down = true, leftHand = leftHand).x
        // On the left half of the board a right hand's pill still goes left (it went right, under the hand).
        assertTrue(x(120f, leftHand = false) + pill.width <= 120f - 40f)
        assertTrue(x(300f, leftHand = false) + pill.width <= 300f - 40f)
        assertTrue(x(120f, leftHand = true) >= 120f + 40f)
        assertTrue(x(300f, leftHand = true) >= 300f + 40f)
        // No room on that side: the other.
        assertTrue(x(50f, leftHand = false) >= 50f + 40f)
        assertTrue(x(350f, leftHand = true) + pill.width <= 350f - 40f)
    }

    @Test
    fun `a drag heads down only when it moves more rows than columns`() {
        val cols = 7
        for (start in 0 until cols * 6) for (at in 0 until cols * 6) {
            val dr = kotlin.math.abs(at / cols - start / cols)
            val dc = kotlin.math.abs(at % cols - start % cols)
            assertTrue("$start to $at", headingDown(start, at, cols) == (dr > dc))
        }
        // A row sweep, a tie (Nonogram's sweep locks a tie to the row) and a tap are not heading down.
        assertFalse(headingDown(0, 6, cols))
        assertFalse(headingDown(0, 8, cols))
        assertFalse(headingDown(3, 3, cols))
        assertTrue(headingDown(3, 3 + 2 * cols, cols))
    }
}
