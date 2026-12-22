package com.davort.airbuzz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Tool
import com.davort.airbuzz.feature.features

/**
 * Local feature build: Settings → Features. One switch per tool. Off hides its tab or tile and stops anything of it
 * running in the background (a timer or workout, reminder alarms).
 */
@Composable
fun FeaturesScreen(onBack: () -> Unit) {
    val a = LocalAirColors.current
    val toggles = LocalContext.current.features.toggles
    val on by toggles.on.collectAsStateWithLifecycle()
    Page {
        ScreenBar("Features", onBack = onBack)
        Text("Turn off what you don’t use. Its tab disappears and nothing of it runs in the background.",
            style = Type.body, color = a.muted)
        Group(Tool.entries.map { t -> {
            GroupRow({ toggles.set(t, t !in on) }) {
                TwoLine(t.label, Modifier.weight(1f)) { Sub(t.hint) }
                AirSwitch(t in on, { toggles.set(t, it) })
            }
        } })
        Text("Quiet times from Stay quiet (night, Do Not Disturb, a pause) silence Timer, Workouts and Reminders too. " +
            "Buzzes you start yourself, such as Tap to buzz and Try, always go through.", style = Type.small, color = a.muted)
    }
}

/**
 * Local feature build: Settings → Band test. Plays a run of taps with a chosen gap, to find out how close together
 * the Fitbit Air can still make taps you can tell apart (the Flip and Split question) before shapes depend on it.
 */
@Composable
fun BandTestScreen(engine: Engine, onBack: () -> Unit) {
    val a = LocalAirColors.current
    var taps by rememberSaveable { mutableIntStateOf(3) }
    var gap by rememberSaveable { mutableIntStateOf(250) }
    Page(gap = 16.dp) {
        ScreenBar("Band test", onBack = onBack)
        Text("Play taps with a gap you choose and note what you feel. A gap shorter than the band’s round trip runs taps together.",
            style = Type.body, color = a.muted)
        Card(gap = 14.dp) {
            Label("Taps")
            NumberStepper("$taps", { taps = (taps - 1).coerceAtLeast(2) }, { taps = (taps + 1).coerceAtMost(6) })
            Label("Gap between taps")
            NumberStepper("$gap ms", { gap = (gap - 50).coerceAtLeast(100) }, { gap = (gap + 50).coerceAtMost(2_000) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(150, 250, 400, 700, 1_000).forEach { g -> Chip("$g", gap == g, { gap = g }) }
            }
            Pill("Play on Fitbit Air", {
                engine.buzz("Band test · $taps taps, $gap ms", List(taps - 1) { gap.toLong() }, urgent = true, quietAware = false)
            }, Modifier.fillMaxWidth())
        }
        Text("Each play is logged in Share log with the time the first tap reached the band.", style = Type.small, color = a.muted)
    }
}

/** − value + with chips, for small whole-number settings. */
@Composable
fun NumberStepper(value: String, minus: () -> Unit, plus: () -> Unit) {
    val a = LocalAirColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("−", false, minus)
        Text(value, style = Type.bodyMedium, color = a.ink)
        Chip("+", false, plus)
    }
}
