package com.joebywan.daybook.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rest prompt's clock is fed by input (`seenInUse`), which sits over every screen: a tap must reach the clock
 * and still reach the screen under it, and nothing is seen while nobody touches the app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SeenInUseUiTest {

    @get:Rule val rule = createComposeRule()

    @Test
    fun `a tap is seen and still reaches the screen, and no touch is nothing seen`() {
        var seen = 0
        var clicks = 0
        rule.setContent { Box(Modifier.seenInUse { seen++ }) { Button({ clicks++ }) { Text("Go") } } }
        rule.waitForIdle()
        assertEquals("frames alone are not use", 0, seen)
        rule.onNodeWithText("Go").performClick()
        rule.waitForIdle()
        assertEquals(1, seen)
        assertEquals(1, clicks)
    }
}
