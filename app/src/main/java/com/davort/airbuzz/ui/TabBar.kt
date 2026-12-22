package com.davort.airbuzz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private fun Screen.curve() = when (this) {
    Screen.TIMER -> Curve.TIMER
    Screen.WORKOUTS -> Curve.WORKOUT
    Screen.PATTERNS -> Curve.WAVE
    Screen.REMINDERS -> Curve.REPEAT
    else -> Curve.BELL
}

/** Local feature build: the bottom tabs between Home's alerts and the new tools. */
@Composable
fun TabBar(tabs: List<Pair<Screen, String>>, current: Screen, go: (Screen) -> Unit) {
    val a = LocalAirColors.current
    Row(Modifier.fillMaxWidth().background(a.bg).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEach { (screen, label) ->
            val on = screen == current
            Column(
                Modifier.weight(1f).heightIn(min = 56.dp).clip(CircleShape)
                    .clickable(role = Role.Tab) { if (!on) go(screen) }
                    .semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.clip(CircleShape).background(if (on) a.tintStrong else a.bg).padding(horizontal = 18.dp, vertical = 4.dp)) {
                    CurveIcon(screen.curve(), 22.dp, if (on) a.accent else a.muted, 1.8f)
                }
                Text(label, style = Type.smallMedium, color = if (on) a.ink else a.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
