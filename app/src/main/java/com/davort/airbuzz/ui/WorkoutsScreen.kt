package com.davort.airbuzz.ui

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Buzz
import com.davort.airbuzz.feature.PhaseKind
import com.davort.airbuzz.feature.TimerService
import com.davort.airbuzz.feature.Workout
import com.davort.airbuzz.feature.WorkoutRun
import com.davort.airbuzz.feature.WorkoutService
import com.davort.airbuzz.feature.WorkoutSummary
import com.davort.airbuzz.feature.features
import kotlinx.coroutines.delay

private fun secs(s: Int) = if (s == 0) "Off" else TimerService.clock(s * 1_000L)

/**
 * Local feature build: Workouts. A list of saved interval workouts → an editor for intervals and rounds → the run
 * screen (phase, time left, round; floating countdown over other apps; a buzz on the Fitbit Air at each change) →
 * a summary when it ends or is stopped.
 */
@Composable
fun WorkoutsScreen(engine: Engine) {
    val a = LocalAirColors.current
    val context = LocalContext.current
    val store = context.features.workouts
    val list by store.workouts.collectAsStateWithLifecycle()
    val run by WorkoutService.running.collectAsStateWithLifecycle()
    val summary by WorkoutService.summary.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<Workout?>(null) }
    val resumed = rememberResumeTick()
    val canOverlay = remember(resumed) { SystemSettings.canDrawOverlays(context) }

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(bottom = 20.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().edgeFades(scroll, a.bg).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Workouts", style = Type.heading, color = a.ink)
                Text("Intervals cued on your wrist: Double for work, one tap for rest, three quick taps for the last round.",
                    style = Type.body, color = a.muted)
            }
            val r = run; val s = summary; val e = edit
            when {
                r != null -> RunView(r)
                s != null -> SummaryView(s)
                e != null -> Editor(engine, e, isNew = store.byId(e.id) == null, onChange = { edit = it },
                    onSave = { store.save(it); edit = null }, onDelete = { store.delete(e.id); edit = null }, onCancel = { edit = null })
                else -> {
                    if (list.isEmpty()) Text("No workouts yet. Make one to start.", style = Type.body, color = a.muted)
                    else Group(list.map { w -> {
                        GroupRow(onClick = { edit = w }) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, style = Type.bodyMedium, color = a.ink)
                                Sub("${w.rounds} × ${secs(w.workS)} work / ${secs(w.restS)} rest · ${TimerService.clock(w.totalMs)}")
                            }
                            Pill("Start", { WorkoutService.start(context, w.id) }, small = true)
                        }
                    } })
                    TextAction("New workout", { edit = Workout(System.currentTimeMillis(), "") })
                }
            }
            if (!canOverlay && edit == null) Note(Curve.INFO, AnnotatedString(
                "Allow “Display over other apps” to see the countdown on top of other apps."), link = "Allow") {
                context.startActivity(Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
        }
        Box(Modifier.padding(horizontal = 20.dp)) {
            when {
                run != null -> Pill("Stop", { WorkoutService.stop(context) }, Modifier.fillMaxWidth(), filled = false)
                summary != null -> Pill("Done", { WorkoutService.clearSummary() }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Editor(engine: Engine, w: Workout, isNew: Boolean, onChange: (Workout) -> Unit, onSave: (Workout) -> Unit,
                   onDelete: () -> Unit, onCancel: () -> Unit) {
    val a = LocalAirColors.current
    Card(gap = 14.dp) {
        BasicTextField(w.name, { onChange(w.copy(name = it.take(32))) }, singleLine = true, textStyle = Type.title.copy(color = a.ink),
            cursorBrush = SolidColor(a.accent), modifier = Modifier.fillMaxWidth(), decorationBox = { inner ->
                Box { if (w.name.isEmpty()) Text("Workout name", style = Type.title, color = a.muted); inner() }
            })
        Field("Work") { NumberStepper(secs(w.workS), { onChange(w.copy(workS = (w.workS - 5).coerceAtLeast(5))) },
            { onChange(w.copy(workS = (w.workS + 5).coerceAtMost(3_600))) }) }
        Field("Rest") { NumberStepper(secs(w.restS), { onChange(w.copy(restS = (w.restS - 5).coerceAtLeast(0))) },
            { onChange(w.copy(restS = (w.restS + 5).coerceAtMost(3_600))) }) }
        Field("Rounds") { NumberStepper("${w.rounds}", { onChange(w.copy(rounds = (w.rounds - 1).coerceAtLeast(1))) },
            { onChange(w.copy(rounds = (w.rounds + 1).coerceAtMost(Workout.MAX_ROUNDS))) }) }
        Field("Warm up") { NumberStepper(secs(w.warmUpS), { onChange(w.copy(warmUpS = (w.warmUpS - 30).coerceAtLeast(0))) },
            { onChange(w.copy(warmUpS = (w.warmUpS + 30).coerceAtMost(1_800))) }) }
        Field("Cool down") { NumberStepper(secs(w.coolDownS), { onChange(w.copy(coolDownS = (w.coolDownS - 30).coerceAtLeast(0))) },
            { onChange(w.copy(coolDownS = (w.coolDownS + 30).coerceAtMost(1_800))) }) }
        Sub("Total ${TimerService.clock(w.totalMs)}")
        Label("Feel the cues")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Work", false, { engine.buzz("Workout cue · Work", PhaseKind.WORK.cue, urgent = true, quietAware = false) })
            Chip("Rest", false, { engine.buzz("Workout cue · Rest", PhaseKind.REST.cue, urgent = true, quietAware = false) })
            Chip("Last round", false, { engine.buzz("Workout cue · Last round", Workout.LAST_ROUND_CUE, urgent = true, quietAware = false) })
            Chip("Done", false, { engine.buzz("Workout cue · Done", Buzz.TIME_UP, urgent = true, quietAware = false) })
        }
        Pill("Save", { onSave(w.copy(name = w.name.ifBlank { "Workout" })) }, Modifier.fillMaxWidth(), small = true)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextAction("Cancel", onCancel, glyph = Glyph.BACK)
            if (!isNew) TextAction("Delete", onDelete, glyph = Glyph.CLOSE)
        }
    }
}

@Composable
private fun Field(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f))
        control()
    }
}

@Composable
private fun RunView(r: WorkoutRun) {
    val a = LocalAirColors.current
    val now by produceState(SystemClock.elapsedRealtime(), r) {
        while (true) { value = SystemClock.elapsedRealtime(); delay(250) }
    }
    val next = r.phases.getOrNull(r.index + 1)
    Card(gap = 8.dp) {
        Label(r.workout.name)
        Text(WorkoutService.phaseLabel(r), style = Type.title, color = if (r.phase.kind == PhaseKind.WORK) a.accent else a.ink)
        Text(TimerService.clock(r.leftMs(now)), style = Type.number(72, 76), color = a.ink,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Sub(if (next == null) "Last phase" else "Next: ${next.kind.label} · ${TimerService.clock(next.ms)}")
        Sub("Elapsed ${TimerService.clock((now - r.startedAt) / 1_000 * 1_000)} of ${TimerService.clock(r.workout.totalMs)}")
    }
}

@Composable
private fun SummaryView(s: WorkoutSummary) {
    val a = LocalAirColors.current
    Card(gap = 8.dp) {
        Label(if (s.finished) "Workout done" else "Workout stopped")
        Text(s.name, style = Type.title, color = a.ink)
        Sub("${s.roundsDone} of ${s.rounds} rounds · ${TimerService.clock(s.elapsedMs / 1_000 * 1_000)}")
    }
}
