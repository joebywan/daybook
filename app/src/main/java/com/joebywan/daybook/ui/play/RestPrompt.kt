package com.joebywan.daybook.ui.play

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * The rest prompt's clock: how long the app has been in use without a break. A solve after [PLAY_MS] of it asks the
 * player, once, whether to take a screen break; the next ask is [PLAY_MS] after that one. Time away of [BREAK_MS] or
 * more (the app in the background, the screen off, the tab hidden) is a break, and starts the count again.
 *
 * Use is seen through [seen], which the app calls every [HEARTBEAT_MS] while its frames run (they stop in the
 * background on both builds), and on every solve. Times are wall-clock millis, read by the caller, so this is pure.
 * Held in memory only: a process the system ended was almost always in the background for a while.
 */
class RestClock {
    /** When the app was last seen in use, and when this spell's count began (its start, or the last ask); -1 before. */
    private var last = -1L
    private var since = -1L

    fun seen(now: Long) {
        // A clock set backwards is treated as a break, so it can never hold the prompt off for good.
        if (last < 0 || now - last >= BREAK_MS || now < last) since = now
        last = now
    }

    /** Asked on a solve: true when the prompt should show. Showing it is [ask]'s job. */
    fun due(now: Long): Boolean {
        seen(now)
        return now - since >= PLAY_MS
    }

    /** The prompt has shown (or the player took a break from Settings): the next waits another [PLAY_MS]. */
    fun ask(now: Long) {
        seen(now)
        since = now
    }

    companion object {
        const val PLAY_MS = 30 * 60_000L
        const val BREAK_MS = 5 * 60_000L
        const val HEARTBEAT_MS = 15_000L
        /** After the solve, so the finished frame, its confetti and its sound come first. */
        const val DELAY_MS = 2_500L

        /** One per process, so a rotation (the activity made again) keeps the count. */
        val shared = RestClock()
    }
}

/**
 * Never a word about how long the player has been on a screen, and no health claims (Wingbeat's rules for the same
 * break, `RestPromptTest`): an invitation, which closing costs nothing.
 */
const val REST_TITLE = "Time for a short break?"
const val REST_TEXT = "A good moment to look up, stretch and rest your eyes. There's a two-minute screen break here " +
    "if you'd like one, or carry on: your puzzles will wait either way.\n\nSettings can turn these off."

/** The prompt itself. Back or a tap outside closes it, as "Not now" does. */
@Composable
fun RestDialog(onBreak: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(REST_TITLE) },
        text = { Text(REST_TEXT, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { Button(onClick = onBreak) { Text("Take a break") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
