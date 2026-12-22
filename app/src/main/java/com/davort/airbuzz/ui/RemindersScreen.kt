package com.davort.airbuzz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.davort.airbuzz.feature.Reminder
import com.davort.airbuzz.feature.features
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val EVERY = listOf(15, 25, 30, 45, 60, 90)
private val DAY_LETTERS = listOf(Calendar.MONDAY to "M", Calendar.TUESDAY to "T", Calendar.WEDNESDAY to "W", Calendar.THURSDAY to "T",
    Calendar.FRIDAY to "F", Calendar.SATURDAY to "S", Calendar.SUNDAY to "S")

private fun hm(min: Int) = String.format(Locale.ROOT, "%d:%02d", min / 60, min % 60)

private fun daysText(d: Set<Int>) = when (d) {
    Reminder.WEEKDAYS -> "Weekdays"
    Reminder.EVERY_DAY -> "Every day"
    setOf(Calendar.SATURDAY, Calendar.SUNDAY) -> "Weekends"
    else -> DAY_LETTERS.filter { it.first in d }.joinToString(" ") { it.second }
}

/** Local feature build: Reminders. Recurring buzzes such as Take a walk every 60 min on weekdays, with Snooze 10 min. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemindersScreen(engine: Engine) {
    val a = LocalAirColors.current
    val context = LocalContext.current
    val store = context.features.reminders
    val list by store.reminders.collectAsStateWithLifecycle()
    val patterns by context.features.patterns.patterns.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<Reminder?>(null) }
    val now = rememberNow()

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().edgeFades(scroll, a.bg).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Reminders", style = Type.heading, color = a.ink)
                Text("Gentle buzzes that repeat through the day. Snooze one for ${Reminder.SNOOZE_MIN} minutes from its notification.",
                    style = Type.body, color = a.muted)
            }
            val e = edit
            if (e == null) {
                Group(list.map { r -> {
                    GroupRow(onClick = { edit = r }) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = Type.bodyMedium, color = a.ink)
                            val next = r.next(now)
                            Sub("Every ${r.everyMin} min · ${daysText(r.days)} · ${hm(r.fromMin)}–${hm(r.untilMin)}" +
                                if (r.on && next != null) "\nNext ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(next))}" else "")
                        }
                        AirSwitch(r.on, { store.save(r.copy(on = it, snoozedUntil = 0)) })
                    }
                } })
                TextAction("Add a reminder", { edit = Reminder(System.currentTimeMillis(), "", 30) })
            } else Card(gap = 14.dp) {
                BasicTextField(e.title, { edit = e.copy(title = it.take(32)) }, singleLine = true, textStyle = Type.title.copy(color = a.ink),
                    cursorBrush = SolidColor(a.accent), modifier = Modifier.fillMaxWidth(), decorationBox = { inner ->
                        Box { if (e.title.isEmpty()) Text("What to remind you of", style = Type.title, color = a.muted); inner() }
                    })
                Label("Every")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EVERY.forEach { m -> Chip("$m min", e.everyMin == m, { edit = e.copy(everyMin = m) }) }
                }
                Label("Days")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_LETTERS.forEach { (d, l) ->
                        Chip(l, d in e.days, { edit = e.copy(days = if (d in e.days) e.days - d else e.days + d) })
                    }
                }
                Label("Between")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stepper(hm(e.fromMin), { edit = e.copy(fromMin = (e.fromMin - 60).coerceAtLeast(0)) },
                        { edit = e.copy(fromMin = (e.fromMin + 60).coerceAtMost(e.untilMin - 60)) })
                    Text("and", style = Type.body, color = a.muted)
                    Stepper(hm(e.untilMin), { edit = e.copy(untilMin = (e.untilMin - 60).coerceAtLeast(e.fromMin + 60)) },
                        { edit = e.copy(untilMin = (e.untilMin + 60).coerceAtMost(24 * 60)) })
                }
                Label("Buzz")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Buzz.entries.forEach { b -> Chip(b.label, e.patternId == null && e.buzz == b, { edit = e.copy(buzz = b, patternId = null) }) }
                    patterns.forEach { p -> Chip(p.name, e.patternId == p.id, { edit = e.copy(patternId = p.id) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Try", { engine.buzz(e.title.ifBlank { "Reminder" },
                        context.features.patterns.byId(e.patternId)?.gaps() ?: e.buzz.gapsMs, quietAware = false) }, Modifier.weight(1f), filled = false, small = true)
                    Pill("Save", { store.save(e.copy(title = e.title.ifBlank { "Reminder" }, snoozedUntil = 0)); edit = null },
                        Modifier.weight(1f), small = true, enabled = e.days.isNotEmpty())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextAction("Cancel", { edit = null }, glyph = Glyph.BACK)
                    if (store.byId(e.id) != null) TextAction("Delete", { store.delete(e.id); edit = null }, glyph = Glyph.CLOSE)
                }
            }
            Text("Times can shift by a few minutes while the phone sleeps. Reminders buzz only while AirBuzz is on.",
                style = Type.small, color = a.muted)
        }
    }
}

@Composable
private fun Stepper(value: String, minus: () -> Unit, plus: () -> Unit) {
    val a = LocalAirColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Chip("−", false, minus)
        Text(value, style = Type.bodyMedium, color = a.ink)
        Chip("+", false, plus)
    }
}
