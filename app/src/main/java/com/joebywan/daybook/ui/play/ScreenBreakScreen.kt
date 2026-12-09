package com.joebywan.daybook.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.graphicsLayer
import com.joebywan.daybook.ui.LocalReducedMotion
import kotlin.random.Random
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
 * prompt was the ask), runs each step on the clock with its guidance while Mira (`Mira.kt`) acts it out, and keeps the
 * screen on, since nobody touches the phone while looking out a window. Pause and Skip; back or Close leaves at any
 * point. The finish says where the break comes from. Its time is `rememberSaveable`, so a rotation carries on; it never
 * touches a game or a statistic.
 *
 * The clock runs on frames, so Mira moves smoothly and the break waits while the app is out of sight (frames stop
 * there), as Wingbeat's does; a frame more than [MAX_STEP_MS] after the last counts as that much (a second: room for
 * a slow device's frames, while a return from away adds at most a second). Only a tenth of a
 * second recomposes the screen; Mira reads the clock while drawing. Under reduced motion she holds each step's pose
 * still and does not blink.
 */
@Composable
fun ScreenBreakScreen(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlatformBackHandler(enabled = true, onBack = onClose)
        val still = LocalReducedMotion.current
        val clock = rememberSaveable { mutableLongStateOf(0L) }
        var paused by rememberSaveable { mutableStateOf(false) }
        val tenth by remember { derivedStateOf { clock.longValue / TICK_MS } }
        val now = ScreenBreak.at(tenth * TICK_MS)
        LaunchedEffect(paused, now == null) {
            if (paused || now == null) return@LaunchedEffect
            var last = withFrameMillis { it }
            while (true) {
                val t = withFrameMillis { it }
                clock.longValue += (t - last).coerceIn(0L, MAX_STEP_MS)
                last = t
            }
        }
        val blink = rememberBlink(!still)
        val skip = { index: Int -> clock.longValue = ScreenBreak.startOf(index + 1) }
        TitledScreen("Screen break", "About two minutes", onClose) {
            BoxWithConstraints(Modifier.fillMaxSize().keepScreenOn(), contentAlignment = Alignment.TopCenter) {
                // Wide and short (a phone on its side, a tablet), she stands beside the steps; otherwise above them.
                val wide = maxWidth >= 560.dp && maxWidth > maxHeight
                val tall = if (wide) (maxHeight - 24.dp).coerceIn(140.dp, 320.dp) else (maxHeight * 0.3f).coerceIn(110.dp, 230.dp)
                val coach = @Composable { m: Modifier ->
                    val mood = if (now == null) MiraRig.Mood.DONE else MiraRig.Mood.GUIDE
                    val pop = rememberPop(mood, still)
                    Mira(
                        mood,
                        phase = {
                            val at = ScreenBreak.at(clock.longValue)
                            when {
                                at == null -> MiraRig.still(MiraRig.Mood.DONE)
                                still -> MiraRig.still(MiraRig.Mood.GUIDE, ScreenBreak.STEPS[at.first].pose)
                                else -> MiraRig.at(ScreenBreak.STEPS[at.first], ScreenBreak.STEPS[at.first].seconds * 1000L - at.second)
                            }
                        },
                        blink = { blink.floatValue },
                        modifier = m.height(tall).aspectRatio(100f / 120f).graphicsLayer {
                            scaleX = pop.value
                            scaleY = pop.value
                        },
                    )
                }
                val steps = @Composable { m: Modifier ->
                    Column(
                        m.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (!wide) coach(Modifier.align(Alignment.CenterHorizontally))
                        if (now == null) Finished(onClose) else {
                            val (index, left) = now
                            Step(index, left, paused)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { paused = !paused }, Modifier.weight(1f)) { Text(if (paused) "Carry on" else "Pause") }
                                OutlinedButton(onClick = { skip(index) }, Modifier.weight(1f)) {
                                    Text(if (index == ScreenBreak.STEPS.lastIndex) "Finish" else "Skip")
                                }
                            }
                            Quiet(if (index == 0) "${ScreenBreak.ROOM} ${ScreenBreak.SAFETY}" else ScreenBreak.SAFETY)
                        }
                    }
                }
                if (wide) Row(Modifier.widthIn(max = 900.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    coach(Modifier.padding(start = 12.dp, top = 8.dp))
                    steps(Modifier.weight(1f))
                } else steps(Modifier.widthIn(max = 520.dp).fillMaxWidth())
            }
        }
    }
}

/**
 * Wingbeat's blink (`blink()` in its `src/cast/kit.js`): every 2 to 6 seconds the eyes close to a tenth and open again
 * over 180 ms, now and then twice. The height of the eyes, 1 open; always 1 when [on] is false.
 */
@Composable
private fun rememberBlink(on: Boolean): MutableFloatState {
    val eyes = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(on) {
        eyes.floatValue = 1f
        if (!on) return@LaunchedEffect
        val shut = Animatable(1f)
        suspend fun once() {
            shut.animateTo(1f, keyframes {
                durationMillis = 180
                0.1f at 72 using FastOutSlowInEasing
                0.1f at 99
            }) { eyes.floatValue = value }
        }
        while (true) {
            delay(2000L + Random.nextLong(4000L))
            once()
            if (Random.nextFloat() < 0.15f) once()
        }
    }
    return eyes
}

/** Wingbeat's small pop when the coach's mood changes: from 94% to full size over 160 ms. Never on the first mood. */
@Composable
private fun rememberPop(mood: MiraRig.Mood, still: Boolean): Animatable<Float, *> {
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(mood) {
        if (first) { first = false; return@LaunchedEffect }
        if (still) return@LaunchedEffect
        pop.snapTo(0.94f)
        pop.animateTo(1f, tween(160, easing = LinearOutSlowInEasing))
    }
    return pop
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
private const val MAX_STEP_MS = 1000L
