package com.davort.airbuzz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Buzz

/** Local feature build: Home's Tap to buzz. Each tile buzzes its shape on the Fitbit Air right away. */
@Composable
fun TapToBuzz(engine: Engine) {
    val a = LocalAirColors.current
    Card(gap = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Tap to buzz", style = Type.bodyMedium, color = a.ink)
            Sub("Feel each vibration on your Fitbit Air")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Buzz.QUICK, Buzz.FLIP, Buzz.SPLIT, Buzz.DOUBLE).forEach { b ->
                Pill(b.label, { engine.buzz("Tap to buzz · ${b.label}", b.gapsMs, urgent = true, quietAware = false) }, Modifier.weight(1f), filled = false, small = true)
            }
        }
    }
}
