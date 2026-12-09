package com.joebywan.daybook

import com.joebywan.daybook.core.ScreenBreak
import com.joebywan.daybook.ui.play.MiraRig
import com.joebywan.daybook.ui.play.MiraRig.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mira's rig against Wingbeat's (`src/cast/mira.js`, `src/practice/kit.js`): the numbers below are copied from there by
 * hand, not read from [MiraRig], so a slip in either copy shows here.
 */
class MiraTest {

    private fun resolved(phase: Map<Part, MiraRig.Xf>) = Part.entries.associateWith { MiraRig.xf(phase, it) }

    private fun assertNear(want: Map<Part, MiraRig.Xf>, got: Map<Part, MiraRig.Xf>, what: String) {
        for (p in Part.entries) {
            val a = want.getValue(p)
            val b = got.getValue(p)
            for ((x, y) in listOf(a.r to b.r, a.dx to b.dx, a.dy to b.dy, a.sy to b.sy)) assertEquals("$what $p", x, y, 1e-3f)
        }
    }

    @Test
    fun everyStepHasWingbeatsPoseAndLoops() {
        assertEquals(
            listOf("look-far" to 2, "blink" to 3, "shoulder-roll" to 4, "neck-tilt" to 2, "reach-up" to 3, "sit-tall" to 2),
            ScreenBreak.STEPS.map { it.pose to it.loops },
        )
        assertEquals(ScreenBreak.STEPS.map { it.pose }.toSet(), MiraRig.POSES.keys)
        assertEquals(listOf(7, 5, 2, 2, 1, 4), ScreenBreak.STEPS.map { MiraRig.POSES.getValue(it.pose).size })
    }

    @Test
    fun aLoopStartsAndEndsStandingAndPassesThroughEveryPhase() {
        val stand = resolved(MiraRig.STAND)
        for ((pose, phases) in MiraRig.POSES) {
            assertNear(stand, MiraRig.at(pose, 0f), "$pose start")
            assertNear(stand, MiraRig.at(pose, 1f), "$pose end")
            val n = phases.size + 1
            phases.forEachIndexed { i, ph -> assertNear(resolved(MiraRig.STAND + ph), MiraRig.at(pose, (i + 1f) / n), "$pose phase $i") }
        }
    }

    /** CSS ease-in-out is symmetric: halfway between two keyframes is halfway between their values. */
    @Test
    fun halfwayBetweenKeyframesIsHalfway() {
        val mid = MiraRig.at("reach-up", 0.25f).getValue(Part.ARM_L)
        assertEquals((16f + 162f) / 2, mid.r, 1e-2f)
        assertEquals(-4f, mid.dy, 1e-2f)
    }

    @Test
    fun aStepPlaysItsLoopsOverExactlyItsTime() {
        val step = ScreenBreak.STEPS.first { it.pose == "shoulder-roll" } // 20 s, 4 loops of 5 s, 3 frames apart 1.667 s
        val stand = resolved(MiraRig.STAND)
        for (k in 0 until step.loops) assertNear(stand, MiraRig.at(step, k * 5000L), "loop $k")
        assertNear(MiraRig.at("shoulder-roll", 1f / 3), MiraRig.at(step, 5000L + 5000L / 3), "second loop, first phase")
    }

    @Test
    fun theNumbersAreWingbeats() {
        val far = MiraRig.still(MiraRig.Mood.GUIDE, "look-far")
        assertEquals(MiraRig.Xf(-198f, 4f, -16f), far[Part.ARM_R])
        assertEquals(MiraRig.Xf(-8f, -3f, -2f), far[Part.HEAD])
        assertEquals(MiraRig.Xf(16f), far[Part.ARM_L])
        val blink = MiraRig.still(MiraRig.Mood.GUIDE, "blink")
        assertEquals(0.05f, blink.getValue(Part.EYES).sy, 0f)
        assertEquals(1f, blink.getValue(Part.LIDS).sy, 0f)
        val tall = MiraRig.still(MiraRig.Mood.GUIDE, "sit-tall")
        assertEquals(MiraRig.Xf(0f, 0f, -2f, 1.04f), tall[Part.TORSO])
        assertEquals(MiraRig.Xf(0f, 0f, 6f), tall[Part.BODY])
        assertEquals(MiraRig.Xf(0f, 0f, 8f, 0.6f), tall[Part.LEG_L])
        // The lids and the log are hidden unless a pose opens them; everything else stands at full height.
        assertEquals(0f, MiraRig.xf(MiraRig.STAND, Part.LIDS).sy, 0f)
        assertEquals(0f, MiraRig.xf(MiraRig.STAND, Part.SEAT).sy, 0f)
        assertEquals(1f, MiraRig.xf(MiraRig.STAND, Part.HEAD).sy, 0f)
        assertEquals(MiraRig.Xf(-64f), MiraRig.still(MiraRig.Mood.GUIDE)[Part.ARM_R])
        assertEquals(MiraRig.Xf(-152f), MiraRig.still(MiraRig.Mood.DONE)[Part.ARM_R])
        assertTrue(MiraRig.JOINT.keys.containsAll(Part.entries))
    }
}
