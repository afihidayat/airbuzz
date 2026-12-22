package com.davort.airbuzz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Buzz
import com.davort.airbuzz.feature.ContactRule
import com.davort.airbuzz.feature.features

/** Local feature build: Alerts' Per contact card. One line per rule; tapping it opens the editor. */
@Composable
fun ContactBuzzCard(open: () -> Unit) {
    val a = LocalAirColors.current
    val rules by LocalContext.current.features.contactBuzz.rules.collectAsStateWithLifecycle()
    Card(gap = 8.dp, onClick = open) {
        Text("Per contact", style = Type.bodyMedium, color = a.ink)
        Sub(if (rules.isEmpty()) "Give chosen people their own buzz" else rules.joinToString(" · ") { "${it.name}: ${it.buzz.label}" })
    }
}

/**
 * Local feature build: Per contact. The first rule whose name matches the sender's name in the notification decides
 * the buzz; everyone else gets the usual message buzz. Messages still need their app in Apps that buzz, and quiet
 * times apply as for any message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactBuzzScreen(engine: Engine, onBack: () -> Unit) {
    val a = LocalAirColors.current
    val store = LocalContext.current.features.contactBuzz
    val rules by store.rules.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    Page(gap = 16.dp) {
        ScreenBar("Per contact", onBack = onBack)
        Text("Type the name exactly as it shows in the notification. The first rule that matches wins; everyone else " +
            "buzzes the usual message pattern. For a group, type the group’s name.", style = Type.body, color = a.muted)
        rules.forEachIndexed { i, r ->
            Card(gap = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}. ${r.name}", style = Type.bodyMedium, color = a.ink, modifier = Modifier.weight(1f))
                    if (i > 0) Chip("↑", false, { store.set(rules.toMutableList().apply { add(i - 1, removeAt(i)) }) })
                    Chip("Remove", false, { store.set(rules - r) })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Buzz.entries.forEach { b ->
                        Chip(b.label, r.buzz == b, { store.set(rules.map { if (it === r) it.copy(buzz = b) else it }) })
                    }
                    Chip("Try", false, { engine.buzz("Per contact · ${r.name}", r.buzz.gapsMs, urgent = true, quietAware = false) })
                }
            }
        }
        Card(gap = 10.dp) {
            BasicTextField(draft, { draft = it.take(48) }, singleLine = true, textStyle = Type.body.copy(color = a.ink),
                cursorBrush = SolidColor(a.accent), modifier = Modifier.fillMaxWidth(), decorationBox = { inner ->
                    Box { if (draft.isEmpty()) Text("Name in the notification", style = Type.body, color = a.muted); inner() }
                })
            Pill("Add", {
                val name = draft.trim()
                if (name.isNotEmpty() && rules.none { com.davort.airbuzz.feature.ContactBuzzStore.same(it.name, name) }) {
                    store.set(rules + ContactRule(name, Buzz.QUICK)); draft = ""
                }
            }, Modifier.fillMaxWidth(), small = true, enabled = draft.isNotBlank())
        }
        Column { Sub("Turn Per contact off in Settings → Features to buzz everyone the usual way.") }
    }
}
