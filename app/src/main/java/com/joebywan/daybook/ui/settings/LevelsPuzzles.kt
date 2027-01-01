package com.joebywan.daybook.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.joebywan.daybook.core.Levels
import com.joebywan.daybook.core.PuzzleType
import com.joebywan.daybook.ui.CardText
import com.joebywan.daybook.ui.card

/**
 * Settings' "Puzzles in Levels" (issue #613): which puzzles Levels deals from. The row says how many are in and
 * names the ones left out; a tap opens [puzzles] (the pool's, in the home grid's order), a switch each. Switching
 * one off leaves it out (`ProgressStore.leaveOut`), on brings it back. At `Levels.MIN_IN` the switches still on are
 * held and the line above them says why.
 */
@Composable
internal fun LevelsPuzzlesRow(puzzles: List<PuzzleType>, leftOut: Set<String>, onChange: (puzzleId: String, stays: Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    val out = puzzles.filter { it.id in leftOut }
    Column(Modifier.fillMaxWidth().card(scheme.surface).clickable { open = true }.padding(14.dp)) {
        CardText(
            "Puzzles in Levels",
            if (out.isEmpty()) "All ${puzzles.size} puzzles. Leave out any you would rather not meet in a level."
            else "${puzzles.size - out.size} of ${puzzles.size}. Left out: ${out.joinToString(", ") { it.displayName }}.",
        )
    }
    if (!open) return
    val atFloor = !Levels.canLeaveOut(leftOut)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Puzzles in Levels") },
        text = {
            Column {
                Text(
                    if (atFloor) "Levels needs at least ${Levels.MIN_IN} puzzles to deal from, so the rest stay in. Bring one back to leave another out."
                    else "Switch a puzzle off to leave it out of Levels. Another puzzle takes its place. Levels you have finished stay as they are.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (atFloor) scheme.error else scheme.onSurfaceVariant,
                    // Three lines either way at a phone's width, so the list under it does not jump at the floor.
                    minLines = 3,
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    puzzles.forEach { puzzle ->
                        val stays = puzzle.id !in leftOut
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(value = stays, enabled = !stays || !atFloor, role = Role.Switch) { onChange(puzzle.id, it) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(puzzle.displayName, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, modifier = Modifier.weight(1f))
                            Switch(checked = stays, onCheckedChange = null, enabled = !stays || !atFloor)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
    )
}
