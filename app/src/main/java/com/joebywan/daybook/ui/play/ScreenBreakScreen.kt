package com.joebywan.daybook.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.joebywan.daybook.core.ScreenBreak
import com.joebywan.daybook.platform.PlatformBackHandler
import com.joebywan.daybook.platform.rememberOpenUrl
import com.joebywan.daybook.ui.TitledScreen
import com.joebywan.daybook.ui.card
import kotlinx.coroutines.delay

/**
 * The screen break (`core/ScreenBreak.kt`, Wingbeat's), over whatever screen it was opened from, so closing it puts the
 * player back exactly where they were: the finished board it was offered on, or Settings. It starts at once (the
 * prompt was the ask), runs each step on the clock with its guidance, and keeps the screen on, since nobody touches
 * the phone while looking out a window. Pause and Skip; back or Close leaves at any point. The finish says where the
 * break comes from. Its time is `rememberSaveable`, so a rotation carries on; it never touches a game or a statistic.
 */
@Composable
fun ScreenBreakScreen(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlatformBackHandler(enabled = true, onBack = onClose)
        var elapsed by rememberSaveable { mutableLongStateOf(0L) }
        var paused by rememberSaveable { mutableStateOf(false) }
        val now = ScreenBreak.at(elapsed)
        LaunchedEffect(paused, now == null) {
            if (paused || now == null) return@LaunchedEffect
            while (true) {
                delay(TICK_MS)
                elapsed += TICK_MS
            }
        }
        TitledScreen("Screen break", "About two minutes", onClose) {
            Column(
                Modifier.fillMaxWidth().widthIn(max = 520.dp).keepScreenOn().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (now == null) Finished(onClose) else {
                    val (index, left) = now
                    Step(index, left, paused)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { paused = !paused }, Modifier.weight(1f)) { Text(if (paused) "Carry on" else "Pause") }
                        OutlinedButton(onClick = { elapsed = ScreenBreak.startOf(index + 1) }, Modifier.weight(1f)) {
                            Text(if (index == ScreenBreak.STEPS.lastIndex) "Finish" else "Skip")
                        }
                    }
                    Quiet(if (index == 0) "${ScreenBreak.ROOM} ${ScreenBreak.SAFETY}" else ScreenBreak.SAFETY)
                }
            }
        }
    }
}

@Composable
private fun Step(index: Int, left: Long, paused: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val step = ScreenBreak.STEPS[index]
    val ms = step.seconds * 1000L
    Text(
        "Step ${index + 1} of ${ScreenBreak.STEPS.size}" + if (paused) " · paused" else "",
        style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant,
    )
    Column(Modifier.fillMaxWidth().card(scheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(step.name, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface, modifier = Modifier.weight(1f))
            // Whole seconds, rounded up, so the step shows its full length on its first frame and never a 0 while it runs.
            Text(
                "${((left + 999) / 1000)}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
            )
        }
        LinearProgressIndicator(progress = { 1f - left.toFloat() / ms }, modifier = Modifier.fillMaxWidth())
        Text(step.line, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
        step.how.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
    }
    ScreenBreak.STEPS.getOrNull(index + 1)?.let { Quiet("Next: ${it.name}") }
}

@Composable
private fun Finished(onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val openUrl = rememberOpenUrl()
    Spacer(Modifier.height(12.dp))
    Text(
        ScreenBreak.DONE, style = MaterialTheme.typography.headlineSmall, color = scheme.onBackground,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
    Text(
        ScreenBreak.WATER, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = onClose, Modifier.fillMaxWidth()) { Text("Done") }
    Column(Modifier.fillMaxWidth().card(scheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(ScreenBreak.WINGBEAT_PITCH, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        TextButton(onClick = { openUrl(ScreenBreak.WINGBEAT_URL) }) { Text("Try Wingbeat") }
    }
}

@Composable
private fun Quiet(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private const val TICK_MS = 100L
