package com.joebywan.daybook.core

/**
 * The screen break, about two minutes: Wingbeat's (the developer's habits app, `src/break/routines.js` there), with its
 * steps, timings, words and Mira's poses, so the two never teach it differently; Daybook adds only [WATER] at the finish. Plain words,
 * no health claims and no hurry (`RestPromptTest`, Wingbeat's guardrails).
 */
object ScreenBreak {
    /**
     * [line] is the short cue under the step's name; [how] the plain-words guidance under the timer. Mira acts out
     * [pose] (`ui/play/Mira.kt`, Wingbeat's `src/cast/mira.js`) [loops] times over the step.
     */
    data class Step(val name: String, val seconds: Int, val pose: String, val loops: Int, val line: String, val how: List<String>)

    val STEPS = listOf(
        Step(
            "Look far away", 20, "look-far", 2, "Find something at least 6 metres away and let your eyes rest on it.",
            listOf(
                "Pick something across the room or out a window, at least 6 metres away.",
                "Let your eyes soften on it. No need to stare.",
                "Glasses on is fine, and blink whenever you like.",
            ),
        ),
        Step(
            "Slow blinks", 15, "blink", 3, "A few slow blinks. Close, hold a moment, open.",
            listOf(
                "Close your eyes gently, like the start of a nap.",
                "Hold them closed for a slow count of two, then open.",
                "No squeezing. Soft lids, easy face.",
            ),
        ),
        Step(
            "Shoulder rolls", 20, "shoulder-roll", 4, "Roll your shoulders up, back and down. Slow circles.",
            listOf(
                "Lift both shoulders up towards your ears.",
                "Roll them back, then let them drop down.",
                "Arms can hang loose or rest in your lap.",
            ),
        ),
        Step(
            "Neck tilts", 20, "neck-tilt", 2, "Tilt your head gently towards one shoulder, then the other.",
            listOf(
                "Ear towards your shoulder, keep the shoulders down, only as far as is comfortable.",
                "Pause there for a breath, then come back to the middle.",
                "Then the other side. Small is fine.",
            ),
        ),
        Step(
            "Stand and stretch", 25, "reach-up", 3, "Stand up if you can, and reach up high. Big lemur stretch.",
            listOf(
                "Stand up with your feet about hip width apart.",
                "Reach both arms up high, as if picking an apple from a tree.",
                "Staying seated works too: reach up from your chair.",
            ),
        ),
        Step(
            "Sit tall", 20, "sit-tall", 2, "Sit back down tall. Feet flat, shoulders easy, head balanced.",
            listOf(
                "Sit back with your feet flat on the floor.",
                "Let your back grow long, as if a string lifts the top of your head.",
                "Shoulders easy, chin level. Then just breathe.",
            ),
        ),
    )

    val TOTAL_SECONDS = STEPS.sumOf { it.seconds }

    const val SAFETY = "Move gently and stop if anything hurts."
    const val ROOM = "You'll stand and reach up, so check there's room around you."
    const val DONE = "Break done. Back to it, nice and loose."
    /** Daybook's own, after Wingbeat's steps (the owner, 2026-12-08). */
    const val WATER = "And if you haven't lately, have a drink of water."

    /** Where Wingbeat lives: the page the finish offers, for a player who found the break useful. */
    const val WINGBEAT_URL = "https://knowhowit.com.au/wingbeat/"
    const val WINGBEAT_PITCH = "If you found this useful, this break comes from Wingbeat, my other app: small daily " +
        "practice, with more two-minute routines like this one and short lessons. Free, no ads, no account."

    /** The step running [elapsedMs] into the break and the millis left in it; null once the break is over. */
    fun at(elapsedMs: Long): Pair<Int, Long>? {
        var t = elapsedMs
        STEPS.forEachIndexed { i, s ->
            val ms = s.seconds * 1000L
            if (t < ms) return i to (ms - t)
            t -= ms
        }
        return null
    }

    /** Millis from the break's start to the start of step [index] (the whole break when past the last). */
    fun startOf(index: Int): Long = STEPS.take(index).sumOf { it.seconds * 1000L }
}
