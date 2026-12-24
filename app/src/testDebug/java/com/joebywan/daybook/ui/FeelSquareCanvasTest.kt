package com.joebywan.daybook.ui

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * `feelSquare` saves and restores on one canvas and puts it back to the depth it found, so a square's drawing can
 * never leave Compose's own restore with no save under it (Play's "Underflow in restore"), on a real Skia canvas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeelSquareCanvasTest {

    private fun depthsAround(feel: MoveFeel, body: DrawScope.() -> Unit): Pair<Int, Int> {
        val native = android.graphics.Canvas(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888))
        val before = native.saveCount
        var inside = -1
        // CanvasDrawScope.draw saves and restores round the block, as Compose's draw pass does: it throws on underflow.
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(native), Size(40f, 40f)) {
            val outer = native.saveCount
            feelSquare(feel, 0, Offset.Zero, Size(40f, 40f), Color.Red) { body() }
            inside = native.saveCount - outer
        }
        assertEquals("the canvas ends where it began", before, native.saveCount)
        return before to inside
    }

    @Test
    fun `a square leaves the canvas at the depth it found, still or arriving`() {
        val arriving = MoveFeel().apply { arrive = 0.5f }
        for (feel in listOf(MoveFeel.Still, arriving)) {
            val (_, inside) = depthsAround(feel) { drawRect(Color.Blue) }
            assertEquals(0, inside)
        }
    }

    @Test
    fun `one restore too many inside a square takes the square's save, not Compose's`() {
        val arriving = MoveFeel().apply { arrive = 0.5f }
        for (feel in listOf(MoveFeel.Still, arriving)) {
            val (_, inside) = depthsAround(feel) { drawContext.canvas.restore() }
            assertEquals(0, inside)
        }
    }

    @Test
    fun `a save left open inside a square is put back`() {
        val (_, inside) = depthsAround(MoveFeel.Still) { drawContext.canvas.save(); drawContext.canvas.save() }
        assertEquals(0, inside)
    }
}
