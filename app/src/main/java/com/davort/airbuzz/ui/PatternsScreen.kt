package com.davort.airbuzz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Buzz
import com.davort.airbuzz.feature.Pattern
import com.davort.airbuzz.feature.Step
import com.davort.airbuzz.feature.features
import kotlinx.coroutines.launch
import java.util.Locale

private val PAUSES = listOf(500L, 1_000L, 2_000L)

private fun Step.label() = when (this) {
    is Step.Pulse -> buzz.label
    is Step.Pause -> "Pause ${secs(ms)}"
}

private fun secs(ms: Long) = if (ms % 1_000 == 0L) "${ms / 1_000} s" else String.format(Locale.ROOT, "%.1f s", ms / 1000.0)

/**
 * Local feature build: Patterns. Combine pulses (Quick, Double, Split, Flip) and pauses into a pattern, preview it on
 * screen, try it on the Fitbit Air and save it for Reminders and Workouts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PatternsScreen(engine: Engine) {
    val a = LocalAirColors.current
    val store = LocalContext.current.features.patterns
    val saved by store.patterns.collectAsStateWithLifecycle()
    var editing by remember { mutableLongStateOf(0L) }
    var name by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(listOf<Step>(Step.Pulse(Buzz.QUICK))) }
    val draft = Pattern(if (editing != 0L) editing else 0L, name.ifBlank { "My pattern" }, steps)
    val tooLong = draft.lengthMs > Pattern.MAX_LENGTH_MS
    val canAdd = steps.size < Pattern.MAX_STEPS

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().edgeFades(scroll, a.bg).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Patterns", style = Type.heading, color = a.ink)
                Text("Combine pulses and pauses into a buzz you’ll recognise without looking.", style = Type.body, color = a.muted)
            }
            Card(gap = 14.dp) {
                BasicTextField(name, { name = it.take(32) }, singleLine = true, textStyle = Type.title.copy(color = a.ink), cursorBrush = SolidColor(a.accent),
                    modifier = Modifier.fillMaxWidth(), decorationBox = { inner ->
                        Box { if (name.isEmpty()) Text("Name it", style = Type.title, color = a.muted); inner() }
                    })
                Preview(draft)
                Label(if (tooLong) "Too long: keep it under ${secs(Pattern.MAX_LENGTH_MS)}" else "${steps.size} step${if (steps.size == 1) "" else "s"} · ${secs(draft.lengthMs)}",
                    color = if (tooLong) a.warn else a.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    steps.forEachIndexed { i, s ->
                        Chip(s.label(), on = true, onClick = { steps = steps.filterIndexed { j, _ -> j != i } }, remove = true)
                    }
                }
                Label("Add")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Buzz.entries.forEach { b -> Chip("+ ${b.label}", on = false, enabled = canAdd, onClick = { steps = steps + Step.Pulse(b) }) }
                    PAUSES.forEach { ms -> Chip("+ Pause ${secs(ms)}", on = false, enabled = canAdd, onClick = { steps = steps + Step.Pause(ms) }) }
                }
            }
            if (saved.isNotEmpty()) {
                Label("Saved")
                Group(saved.map { p -> {
                    GroupRow(onClick = { editing = p.id; name = p.name; steps = p.steps }) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = Type.bodyMedium, color = a.ink)
                            Sub(p.steps.joinToString(" · ") { it.label() })
                        }
                        Pill("Try", { p.gaps()?.let { engine.buzz(p.name, it, quietAware = false) } ?: engine.buzz(p.name, quietAware = false) }, small = true, filled = false)
                    }
                } })
            }
            Text("Pulses are taps on the Fitbit Air’s one motor, all at your chosen strength. Very short gaps may run together on the band.",
                style = Type.small, color = a.muted)
        }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Try on Fitbit Air", { draft.gaps()?.let { engine.buzz("Pattern", it, quietAware = false) } }, Modifier.weight(1f), filled = false,
                enabled = draft.gaps() != null && !tooLong)
            Pill(if (editing != 0L) "Update" else "Save", {
                store.save(draft.copy(id = if (editing != 0L) editing else System.currentTimeMillis()))
                editing = 0L; name = ""; steps = listOf(Step.Pulse(Buzz.QUICK))
            }, Modifier.weight(1f), enabled = draft.gaps() != null && !tooLong)
        }
        if (editing != 0L) Box(Modifier.padding(horizontal = 20.dp)) {
            TextAction("Delete this pattern", { store.delete(editing); editing = 0L; name = ""; steps = listOf(Step.Pulse(Buzz.QUICK)) }, glyph = Glyph.CLOSE)
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit, enabled: Boolean = true, remove: Boolean = false) {
    val a = LocalAirColors.current
    Row(Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (on) a.tintStrong else a.bg)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = Type.smallMedium, color = if (!enabled) a.muted else if (on) a.accent else a.ink)
        if (remove) GlyphIcon(Glyph.CLOSE, 14.dp, a.accent)
    }
}

/** The pattern's taps as dots on a timeline; Preview plays it with a cursor, lighting each tap as it passes. */
@Composable
fun Preview(p: Pattern) {
    val a = LocalAirColors.current
    val times = p.tapTimes()
    val length = (p.lengthMs + 400).coerceAtLeast(1_000)
    val cursor = remember { Animatable(-1f) }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(Radius.NOTE)).background(a.bg)) {
            val pad = 14.dp.toPx()
            val w = size.width - pad * 2
            val y = size.height / 2
            drawLine(a.line, Offset(pad, y), Offset(pad + w, y), 2.dp.toPx())
            val at = cursor.value
            times.forEach { t ->
                val x = pad + w * t / length
                val lit = at >= 0 && at * length >= t && at * length < t + 220
                drawCircle(if (lit) a.accent else a.ink, if (lit) 9.dp.toPx() else 5.dp.toPx(), Offset(x, y))
            }
            if (at >= 0) drawLine(a.accent, Offset(pad + w * at, 4.dp.toPx()), Offset(pad + w * at, size.height - 4.dp.toPx()), 2.dp.toPx())
        }
        Pill("Preview", {
            scope.launch { cursor.snapTo(0f); cursor.animateTo(1f, tween(length.toInt(), easing = LinearEasing)); cursor.snapTo(-1f) }
        }, small = true, filled = false, enabled = times.isNotEmpty())
    }
}
