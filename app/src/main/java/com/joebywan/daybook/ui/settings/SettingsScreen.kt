package com.joebywan.daybook.ui.settings

import com.joebywan.daybook.core.Notice
import com.joebywan.daybook.core.PuzzleType
import com.joebywan.daybook.core.PuzzleRegistry

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import com.joebywan.daybook.ui.card
import com.joebywan.daybook.ui.CardText
import com.joebywan.daybook.ui.TitledScreen
import com.joebywan.daybook.ui.MotionChoice
import com.joebywan.daybook.ui.NoticeDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.joebywan.daybook.platform.OFFERS_REMINDER
import com.joebywan.daybook.platform.SOLVE_SOUND_NOTE
import com.joebywan.daybook.platform.rememberAskToNotify
import com.joebywan.daybook.platform.rememberReminderSchedule
import com.joebywan.daybook.ui.home.DEFAULT_REMINDER_HOUR
import com.joebywan.daybook.ui.home.REMINDER_HOURS
import com.joebywan.daybook.ui.home.hourLabel
import com.joebywan.daybook.ui.home.rememberLaunchPreferences
import kotlinx.coroutines.launch
import com.joebywan.daybook.platform.VIBRATION_NOTE
import com.joebywan.daybook.platform.rememberRateLink
import com.joebywan.daybook.platform.rememberAppVersion
import com.joebywan.daybook.platform.rememberOpenUrl
import com.joebywan.daybook.ui.play.GUIDE_URL
import androidx.compose.foundation.text.selection.SelectionContainer
import com.joebywan.daybook.ui.home.SegmentedControl
import com.joebywan.daybook.ui.home.LookSetting
import com.joebywan.daybook.ui.theme.Appearance
import com.joebywan.daybook.ui.theme.Look
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontFamily
import com.joebywan.daybook.platform.rememberCopyText
import com.joebywan.daybook.stats.LocalStats
import com.joebywan.daybook.stats.StatsMode
import com.joebywan.daybook.stats.StatsPayload

/**
 * The player's switches. Reached from the gear on Home; the system back button (or, on the web,
 * the arrow) is the way out, as on Stats. Each setting is a row in [LazyColumn], so the next one
 * is one more `item`.
 */
@Composable
fun SettingsScreen(
    showTimer: Boolean,
    onShowTimer: (Boolean) -> Unit,
    playSound: Boolean,
    onPlaySound: (Boolean) -> Unit,
    vibrate: Boolean,
    onVibrate: (Boolean) -> Unit,
    motionChoice: MotionChoice,
    onMotionChoice: (MotionChoice) -> Unit,
    customOrder: Boolean,
    onResetOrder: () -> Unit,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    look: Look,
    onLook: (Look) -> Unit,
    onBack: () -> Unit,
    /** Opens Training (`docs/TRAINING_SPEC.md`): its list of puzzles. */
    onTraining: () -> Unit = {},
    testPuzzles: Boolean = false,
    onTestPuzzles: (Boolean) -> Unit = {},
    whosWhoAutoSolve: Boolean = true,
    onWhosWhoAutoSolve: (Boolean) -> Unit = {},
    dragHandLeft: Boolean = false,
    onDragHandLeft: (Boolean) -> Unit = {},
    restPrompt: Boolean = true,
    onRestPrompt: (Boolean) -> Unit = {},
    /** Opens the screen break (`ui/play/ScreenBreakScreen.kt`) over Settings. */
    onScreenBreak: () -> Unit = {},
    /** Puzzles in Levels (`LevelsPuzzles.kt`): the pool's puzzles in the home grid's order, the ids left out, and a switch thrown. */
    levelsPuzzles: List<PuzzleType> = emptyList(),
    leftOut: Set<String> = emptySet(),
    onLevelsPuzzle: (puzzleId: String, stays: Boolean) -> Unit = { _, _ -> },
) {
    val rateLink = rememberRateLink()

    TitledScreen("Settings", null, onBack) {
        LazyColumn(
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SettingSwitch(
                    title = "Show the timer while playing",
                    detail = "A running clock above the board. Off or on, your time is counted, " +
                        "shown when you solve, and kept for your statistics.",
                    checked = showTimer,
                    onChecked = onShowTimer,
                )
            }
            item {
                SettingSwitch(
                    title = "Sound",
                    detail = "Soft sounds as you play, and a short tune when you solve a puzzle. $SOLVE_SOUND_NOTE",
                    checked = playSound,
                    onChecked = onPlaySound,
                )
            }
            if (OFFERS_REMINDER) item { ReminderSetting() }
            item {
                SettingSwitch(
                    title = "Break reminder",
                    detail = "After about half an hour of play, finishing a puzzle offers a short screen break. " +
                        "One a half hour at most, and a few minutes away starts the count again.",
                    checked = restPrompt,
                    onChecked = onRestPrompt,
                )
            }
            item { ScreenBreakRow(onScreenBreak) }
            item { AppearanceChoice(appearance, onAppearance) }
            item { LookSetting(look, onLook) }
            item { AccessibilityHeading() }
            item { MotionSetting(motionChoice, onMotionChoice) }
            item { DragHandSetting(dragHandLeft, onDragHandLeft) }
            item {
                SettingSwitch(
                    title = "Vibration",
                    detail = "A light tap when a move lands, a firmer one when a bump costs a life, and a short buzz " +
                        "when you solve. $VIBRATION_NOTE",
                    checked = vibrate,
                    onChecked = onVibrate,
                )
            }
            item {
                SettingSwitch(
                    title = "Who's Who: finish by elimination",
                    detail = "Once you've ruled out every other option, the one left counts as linked, so you don't have " +
                        "to draw it. Off, you draw every line yourself.",
                    checked = whosWhoAutoSolve,
                    onChecked = onWhosWhoAutoSolve,
                )
            }
            item { PuzzleOrderRow(customOrder, onResetOrder) }
            item { LevelsPuzzlesRow(levelsPuzzles, leftOut, onLevelsPuzzle) }
            item { TrainingRow(onTraining) }
            // Nothing to show while no puzzle is on trial.
            if (PuzzleRegistry.lab.isNotEmpty()) item {
                SettingSwitch(
                    title = "Test puzzles",
                    detail = "Puzzles still being tried out, at the end of the home grid. They may change or go, and " +
                        "nothing you do in them counts toward your streak, statistics or achievements.",
                    checked = testPuzzles,
                    onChecked = onTestPuzzles,
                )
            }
            item { StatsSetting() }
            item { HelpRows() }
            item { RateRow(rateLink) }
            item { Credits() }
        }
    }
}

/**
 * The daily reminder (`ui/home/Reminder.kt`): a switch, and the hour once it is on. It reads and writes the launch
 * preferences itself. Turning it on asks for notification permission; refused, it stays off and says why.
 */
@Composable
private fun ReminderSetting() {
    val prefs = rememberLaunchPreferences()
    val on by prefs.reminder.collectAsState(false)
    val hour by prefs.reminderHour.collectAsState(DEFAULT_REMINDER_HOUR)
    var refused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ask = rememberAskToNotify()
    val schedule = rememberReminderSchedule()
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().card(scheme.surface)) {
        SettingSwitch(
            title = "Daily reminder",
            detail = if (refused) "Daybook isn't allowed to send notifications. Allow them in your phone's settings, then try again."
            else "One quiet note a day at a time you choose, and none on a day you've already solved a daily.",
            checked = on,
            onChecked = { want ->
                fun apply(now: Boolean) = scope.launch {
                    prefs.setReminder(now)
                    schedule(now, hour)
                }
                if (!want) apply(false) else ask { granted -> refused = !granted; if (granted) apply(true) }
            },
        )
        if (on) {
            SegmentedControl(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                options = REMINDER_HOURS,
                selected = hour,
                label = ::hourLabel,
                verticalPadding = 7.dp,
                onSelect = { h ->
                    scope.launch {
                        prefs.setReminderHour(h)
                        schedule(true, h)
                    }
                },
                track = scheme.background,
            )
        }
    }
}

/**
 * The Accessibility section's heading, and what is always on with no switch (each is in the code: Kings', Tents',
 * Lamps' and Dominoes' long press; `boardSp`; the non-colour signals of `docs/COLOUR.md`). Reduced motion and Vibration
 * follow it. Screen readers are not a goal (CLAUDE.md, settled), so nothing here claims them.
 */
@Composable
private fun AccessibilityHeading() {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp)) {
        Text("Accessibility", style = MaterialTheme.typography.titleLarge, color = scheme.onBackground)
        Text(
            "Always on: press and hold does whatever a double tap does, the numbers and letters on a board stay " +
                "inside their squares at large font sizes, and what is right or wrong is never shown by colour alone.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** Reduced motion: the device's setting (the default), or on or off whatever the device says. */
@Composable
private fun MotionSetting(choice: MotionChoice, onChoice: (MotionChoice) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            CardText(
                "Reduced motion",
                "Stills the confetti, sparkles, shakes and slides, and holds the hint glow steady. System follows your device's setting.",
            )
        }
        SegmentedControl(
            modifier = Modifier,
            options = MotionChoice.entries,
            selected = choice,
            label = { it.label },
            verticalPadding = 7.dp,
            onSelect = onChoice,
            track = scheme.background,
        )
    }
}

/** The hand the player drags with: the drag count (`ui/DragAim.kt`) keeps to the other side of the finger. */
@Composable
private fun DragHandSetting(left: Boolean, onLeft: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            CardText(
                "Drag hand",
                "The hand you drag with. The count shown while you drag sits on the other side of your finger.",
            )
        }
        SegmentedControl(
            modifier = Modifier,
            options = listOf(true, false),
            selected = left,
            label = { if (it) "Left" else "Right" },
            verticalPadding = 7.dp,
            onSelect = onLeft,
            track = scheme.background,
        )
    }
}

/** Light, dark or the device's, as the home grid's segmented rows are drawn. */
@Composable
private fun AppearanceChoice(appearance: Appearance, onAppearance: (Appearance) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column { CardText("Appearance", "Light or dark, or the same as your device.") }
        SegmentedControl(
            modifier = Modifier,
            options = Appearance.entries,
            selected = appearance,
            label = { it.label },
            verticalPadding = 7.dp,
            onSelect = onAppearance,
            // The card is already surface-coloured, so the track takes the page's colour to show.
            track = scheme.background,
        )
    }
}

/**
 * The word lists' credit, which SCOWL's licence asks to travel with them, and the typeface's. The full
 * notices are `docs/word-lists/LICENSE-SCOWL.txt` and `docs/fonts/LICENSE-FREDOKA-OFL.txt`; this is the
 * copyright line and the permission each rests on.
 */
@Composable
private fun Credits() {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .padding(14.dp),
    ) {
        CardText(
            "Word lists",
            "Lexicon's words come from SCOWL (Spell Checker Oriented Word Lists), Copyright 2000-2016 " +
                "by Kevin Atkinson, used under its permissive licence. The lists are provided \"as is\" " +
                "without warranty, and Kevin Atkinson makes no representations about their suitability " +
                "for any purpose.",
        )
        Spacer(Modifier.height(12.dp))
        CardText("Typeface", "Fredoka, Copyright 2016 The Fredoka Project Authors, used under the SIL Open Font License 1.1.")
    }
}

/** The home grid's order: says which it is and how to change it (on the grid itself), and resets a player's own. */
@Composable
private fun PuzzleOrderRow(customOrder: Boolean, onReset: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            CardText(
                "Puzzle order",
                if (customOrder) "Your own order. Puzzles added later join at the end."
                else "Most played first, over the last two months. Press and hold a puzzle on the home screen to move it.",
            )
        }
        if (customOrder) {
            Text(
                "Reset to most played",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    detail: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            // The whole row toggles, and the switch inside is only its picture, so a screen
            // reader meets one control with a name rather than an unlabelled switch.
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            CardText(title, detail)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * Help, under its own heading: the player guide's index, the issues board, and the version a report should name (in a
 * [SelectionContainer], so it can be held and copied). Links only; never offered from a hint or a walkthrough.
 */
@Composable
private fun HelpRows() {
    val scheme = MaterialTheme.colorScheme
    val stats = LocalStats.current
    val openUrl = rememberOpenUrl()
    val version = rememberAppVersion()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Help",
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onBackground,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
        )
        LinkRow(
            "Player guide",
            "How every puzzle works, with worked examples of the techniques the hints teach. Opens in your browser.",
        ) {
            stats?.event("guide-link")
            openUrl(GUIDE_URL)
        }
        // The developer's latest notice (core/Notice.kt), to read again after it was dismissed on launch.
        Notice.current?.let { notice ->
            var open by remember { mutableStateOf(false) }
            LinkRow("Message from the developer", notice.title) { open = true }
            if (open) NoticeDialog(notice, onFeedback = { openUrl(Notice.feedbackLink(notice)) }, onDismiss = { open = false })
        }
        LinkRow(
            "Report a problem, suggest something or give feedback",
            "On Daybook's issues board on GitHub. Please say your version (below), your device or browser, and the " +
                "puzzle and difficulty; a screenshot helps.",
        ) { openUrl(ISSUES_URL) }
        Column(Modifier.fillMaxWidth().card(scheme.surface).padding(14.dp)) {
            SelectionContainer { Column { CardText("Version", "$version\nPress and hold to copy.") } }
        }
    }
}

/** Training's way in beside the rules sheet's and the Techniques page's: the whole row opens its list of puzzles. */
@Composable
private fun ScreenBreakRow(onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .clickable(onClick = onOpen)
            .padding(14.dp),
    ) {
        CardText("Take a screen break", "Two minutes, six gentle steps: rest your eyes, roll your shoulders, stretch.")
    }
}

@Composable
private fun TrainingRow(onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .card(scheme.surface)
            .clickable(onClick = onOpen)
            .padding(14.dp),
    ) {
        CardText("Training", "Practise the hints' techniques one at a time, on real boards.")
    }
}

/**
 * Puzzle stats (`docs/stats-reporting.md`): the switch, "What's sent" (the last report, laid out to read) and the install
 * ID, to copy (a player quotes it to have their rows deleted) or reset (what is sent next is not linked to what went
 * before). Turning the switch either way also answers Home's one card. It reads and writes the launch preferences itself.
 */
@Composable
private fun StatsSetting() {
    val prefs = rememberLaunchPreferences()
    val recorder = LocalStats.current
    val mode by prefs.statsMode.collectAsState(null)
    val install by prefs.statsInstall.collectAsState(null)
    val report by prefs.statsLastReport.collectAsState(null)
    val scope = rememberCoroutineScope()
    val copy = rememberCopyText()
    var showReport by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    fun set(on: Boolean) {
        val picked = if (on) StatsMode.YES else StatsMode.NO
        if (recorder != null) recorder.setMode(picked) else scope.launch { prefs.setStatsMode(picked) }
    }
    Column(Modifier.fillMaxWidth().card(scheme.surface)) {
        SettingSwitch(
            title = "Send puzzle stats",
            detail = "A few numbers about the puzzles you play: which ones, how long they took, whether you finished, " +
                "and the hints you used, so the developer can see which puzzles people enjoy and which daily boards are " +
                "too hard. No name, account or location, and nothing you type.",
            checked = mode?.sends == true,
            onChecked = ::set,
        )
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            val id = install?.takeIf { it.isNotEmpty() }
            SelectionContainer {
                Text(
                    if (id != null) "Install ID: $id" else "Install ID: made with the first report sent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { showReport = true }) { Text("What's sent") }
                if (id != null) {
                    TextButton(onClick = { copy(id) }) { Text("Copy ID") }
                    TextButton(onClick = { recorder?.resetId() ?: scope.launch { prefs.setStatsInstall("") } }) { Text("Reset ID") }
                }
            }
        }
    }
    if (showReport) {
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text("What's sent") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val last = report?.takeIf { it.isNotEmpty() }
                    Text(
                        if (last == null) "Nothing has been sent yet. Each report lists the boards played since the last: the " +
                            "puzzle, tier and mode, the board's date, when it ended, how long it took, the moves, hints " +
                            "and undos, and how it was opened and left. With it go the screens opened each day, your " +
                            "settings (look, dark mode, text size, reduced motion), your streak, level and Training " +
                            "count, the app's version and the install ID."
                        else "The last report, exactly as it was sent:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (last != null) {
                        Spacer(Modifier.height(8.dp))
                        SelectionContainer {
                            Text(StatsPayload.readable(last), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showReport = false }) { Text("Close") } },
        )
    }
}
