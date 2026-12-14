package com.joebywan.daybook.ui.play

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * The rest prompt's clock: how long the app has been in use without a break. A solve after [PLAY_MS] of it asks the
 * player, once, whether to take a screen break; the next ask is [PLAY_MS] after that one. Time away of [BREAK_MS] or
 * more (the app in the background, the screen off, or left open and untouched) is a break, and starts the count again.
 *
 * Use is seen through [seen], which the app calls on every press, scroll and key, and on every solve. Not while its
 * frames run: a window left open beside other work draws frames all day. So [BREAK_MS] of thinking with no touch also
 * reads as a break, which errs towards asking less. Times are wall-clock millis, read by the caller, so this is pure.
 * Held in memory only: a process the system ended was almost always in the background for a while.
 */
class RestClock {
    /**
     * When the app was last seen in use, when this spell of play began, and when its count began (its start, or the
     * last ask); -1 before the first sight.
     */
    private var last = -1L
    private var start = -1L
    private var since = -1L

    fun seen(now: Long) {
        // A clock set backwards is treated as a break, so it can never hold the prompt off for good.
        if (last < 0 || now - last >= BREAK_MS || now < last) {
            start = now
            since = now
        }
        last = now
    }

    /** Whole minutes of this spell of play, for the prompt's words. */
    fun minutes(now: Long): Int = if (start < 0) 0 else ((now - start) / 60_000L).toInt()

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
        /** After the solve, so the finished frame, its confetti and its sound come first. */
        const val DELAY_MS = 2_500L

        /** One per process, so a rotation (the activity made again) keeps the count. */
        val shared = RestClock()
    }
}

/** "half an hour", "an hour", "an hour and a half", "2 hours"...: [minutes] to the nearest half hour, never under one. */
fun playedFor(minutes: Int): String {
    val halves = maxOf(1, (minutes + 15) / 30)
    val hours = halves / 2
    val half = halves % 2 == 1
    return when {
        hours == 0 -> "half an hour"
        hours == 1 -> if (half) "an hour and a half" else "an hour"
        else -> "$hours hours" + if (half) " and a half" else ""
    }
}

/**
 * Says plainly how long the spell has been, as a friend would, and offers the break (the owner, 2026-12-08: "30mins
 * isn't shame, it's looking out for the player"). No health claims and no hurry (`RestPromptTest`).
 */
const val REST_TITLE = "Time for a short break?"

fun restText(minutes: Int): String =
    "You've been playing for about ${playedFor(minutes)}. A good moment to look up, stretch, rest your eyes and have " +
        "a drink of water. There's a two-minute screen break here if you'd like one. Your puzzles will wait."

/**
 * The prompt itself: take the break, not now (asked again in half an hour), or don't ask again (the setting off;
 * Settings turns it back on). Back or a tap outside is "Not now".
 */
@Composable
fun RestDialog(minutes: Int, onBreak: () -> Unit, onDismiss: () -> Unit, onNever: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(REST_TITLE) },
        text = { Text(restText(minutes), style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { Button(onClick = onBreak) { Text("Take a break") } },
        dismissButton = {
            Row {
                TextButton(onClick = onNever) { Text("Don't ask again") }
                TextButton(onClick = onDismiss) { Text("Not now") }
            }
        },
    )
}
