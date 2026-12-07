package com.joebywan.daybook.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.joebywan.daybook.data.Completion
import com.joebywan.daybook.stats.LocalStats
import com.joebywan.daybook.stats.StatsMode
import com.joebywan.daybook.ui.CardText
import com.joebywan.daybook.ui.card
import kotlinx.coroutines.launch

/**
 * Whether Home asks about stats (`docs/stats-reporting.md`, "Who reports"): a player in [StatsMode.ASK] (F-Droid, a
 * downloaded APK, or anyone who played before the analytics build) who has solved something.
 */
fun statsOfferDue(mode: StatsMode?, completions: List<Completion>): Boolean = mode == StatsMode.ASK && completions.isNotEmpty()

/**
 * The one ask on Home, after a solve: a card under the grid (so it moves nothing above it), the reminder offer's pattern.
 * Either answer stores the player's choice ([StatsMode.YES] or [StatsMode.NO]) and the card never shows again; a choice
 * made in Settings answers it too.
 */
@Composable
fun StatsOffer(completions: List<Completion>) {
    val prefs = rememberLaunchPreferences()
    val recorder = LocalStats.current
    // Null until read, so the card never flashes up for a player who has answered.
    val mode by prefs.statsMode.collectAsState(null)
    if (!statsOfferDue(mode, completions)) return
    val scope = rememberCoroutineScope()
    fun answer(picked: StatsMode) {
        if (recorder != null) recorder.setMode(picked) else scope.launch { prefs.setStatsMode(picked) }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp).card(MaterialTheme.colorScheme.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CardText(
            "Send puzzle stats?",
            "A few numbers about the puzzles you play: which ones, how long they took, whether you finished, and the " +
                "hints you used. They show the developer which puzzles people enjoy and which daily boards are too hard. " +
                "No name, account or location. See what's sent, or change your mind, in Settings.",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = { answer(StatsMode.NO) }) { Text("No thanks") }
            Button(onClick = { answer(StatsMode.YES) }) { Text("Send stats") }
        }
    }
}
