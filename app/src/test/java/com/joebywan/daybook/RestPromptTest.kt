package com.joebywan.daybook

import com.joebywan.daybook.core.ScreenBreak
import com.joebywan.daybook.ui.play.REST_TITLE
import com.joebywan.daybook.ui.play.RestClock
import com.joebywan.daybook.ui.play.playedFor
import com.joebywan.daybook.ui.play.restText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestPromptTest {
    private val minute = 60_000L

    /** A touch every 15 s from [from] to [to] minutes, as the app sees a player at a board. */
    private fun RestClock.play(from: Long, to: Long) {
        var t = from * minute
        while (t <= to * minute) {
            seen(t)
            t += 15_000L
        }
    }

    @Test
    fun aSolveAfterHalfAnHourOfPlayIsDueAndOneBeforeIsNot() {
        val c = RestClock()
        c.play(0, 29)
        assertFalse(c.due(29 * minute))
        c.play(29, 30)
        assertTrue(c.due(30 * minute))
    }

    @Test
    fun onceAskedTheNextWaitsAnotherHalfHour() {
        val c = RestClock()
        c.play(0, 31)
        assertTrue(c.due(31 * minute))
        c.ask(31 * minute)
        c.play(31, 60)
        assertFalse(c.due(60 * minute))
        c.play(60, 61)
        assertTrue(c.due(61 * minute))
    }

    @Test
    fun timeAwayIsABreakAndStartsTheCountAgain() {
        val c = RestClock()
        c.play(0, 25)
        // Five minutes with no input (the app in the background, the screen off, or left open and untouched).
        c.play(30, 50)
        assertFalse(c.due(50 * minute))
        c.play(50, 60)
        assertTrue(c.due(60 * minute))
        // A gap just under a break is not one: the count runs on through it.
        val d = RestClock()
        d.play(0, 20)
        d.play(24, 30)
        assertTrue(d.due(30 * minute))
    }

    @Test
    fun aClockSetBackwardsNeverHoldsThePromptOff() {
        val c = RestClock()
        c.play(100, 120)
        c.play(0, 30)
        assertTrue(c.due(30 * minute))
    }

    @Test
    fun thePromptSaysHowLongTheSpellHasBeenToTheNearestHalfHour() {
        assertEquals("half an hour", playedFor(0))
        assertEquals("half an hour", playedFor(30))
        assertEquals("half an hour", playedFor(44))
        assertEquals("an hour", playedFor(45))
        assertEquals("an hour", playedFor(74))
        assertEquals("an hour and a half", playedFor(75))
        assertEquals("2 hours", playedFor(120))
        assertEquals("2 hours and a half", playedFor(150))
        // The spell runs on through an ask, which only restarts the count to the next one.
        val c = RestClock()
        c.play(0, 31)
        c.ask(31 * minute)
        c.play(31, 62)
        assertEquals(62, c.minutes(62 * minute))
        assertTrue(restText(62).startsWith("You've been playing for about an hour."))
        assertTrue(restText(30).contains("have a drink of water"))
    }

    @Test
    fun aFirstSolveWithNothingSeenIsNotDue() {
        assertFalse(RestClock().due(1_000_000L))
    }

    @Test
    fun theBreakIsWingbeatsSixStepsAboutTwoMinutes() {
        assertEquals(
            listOf("Look far away", "Slow blinks", "Shoulder rolls", "Neck tilts", "Stand and stretch", "Sit tall"),
            ScreenBreak.STEPS.map { it.name },
        )
        assertEquals(120, ScreenBreak.TOTAL_SECONDS)
        assertEquals(20, ScreenBreak.STEPS[0].seconds)
        assertTrue(ScreenBreak.STEPS[0].line.contains("at least 6 metres away"))
        for (s in ScreenBreak.STEPS) {
            assertTrue(s.name, s.seconds in 10..30 && s.line.length <= 80)
            assertTrue(s.name, s.how.size >= 2 && s.how.all { it.length in 11..100 })
        }
    }

    @Test
    fun theClockWalksTheStepsInOrder() {
        assertEquals(0 to 20_000L, ScreenBreak.at(0))
        assertEquals(0 to 1L, ScreenBreak.at(19_999))
        assertEquals(1 to 15_000L, ScreenBreak.at(20_000))
        assertEquals(5 to 1L, ScreenBreak.at(119_999))
        assertNull(ScreenBreak.at(120_000))
        for (i in ScreenBreak.STEPS.indices) assertEquals(i, ScreenBreak.at(ScreenBreak.startOf(i))?.first)
        assertNull(ScreenBreak.at(ScreenBreak.startOf(ScreenBreak.STEPS.size)))
    }

    /**
     * Wingbeat's guardrails for the same break (`test/guardrails.test.js` there), applied to every word shown here. Saying
     * how long the player has played is allowed (the owner: looking out for the player); judging it is not.
     */
    @Test
    fun noHealthClaimsNoHurryAndNoJudgingScreenTime() {
        val claims = Regex(
            "\\b(prevent\\w*|cure[sd]?|fix(es|ed)? (your )?posture|eye strain|strain|protect\\w*|" +
                "improve\\w* (your )?(eyes|eyesight|vision|posture)|healthy|health)\\b",
            RegexOption.IGNORE_CASE,
        )
        val shaming = Regex(
            "\\b(too (long|much)|addict\\w*|screen time|glued|hooked|doomscroll\\w*|you'?ve been on|" +
                "should(n'?t)?|must)\\b",
            RegexOption.IGNORE_CASE,
        )
        val hurry = Regex("\\b(hurry|quick(ly)?|now!|don'?t miss|last chance)\\b", RegexOption.IGNORE_CASE)
        val text = listOf(REST_TITLE, ScreenBreak.SAFETY, ScreenBreak.ROOM, ScreenBreak.DONE, ScreenBreak.WATER, ScreenBreak.WINGBEAT_PITCH) +
            listOf(0, 30, 61, 95, 200).map(::restText) +
            ScreenBreak.STEPS.flatMap { listOf(it.name, it.line) + it.how }
        for (t in text) for (bad in listOf(claims, shaming, hurry)) assertFalse(t, bad.containsMatchIn(t))
        for (bad in listOf("Prevents eye strain", "Fixes posture")) assertTrue(claims.containsMatchIn(bad))
        for (bad in listOf("You've been on your phone too long", "Too much screen today")) assertTrue(shaming.containsMatchIn(bad))
    }

    @Test
    fun theFinishPointsAtWingbeatOnTheDevelopersOwnSite() {
        assertEquals("https://knowhowit.com.au/wingbeat/", ScreenBreak.WINGBEAT_URL)
        assertTrue(ScreenBreak.WINGBEAT_PITCH.startsWith("If you found this useful"))
    }
}
