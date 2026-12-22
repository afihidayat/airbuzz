package com.davort.airbuzz.ui

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davort.airbuzz.Engine
import com.davort.airbuzz.feature.Buzz
import com.davort.airbuzz.feature.TimerService
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Minutes the dial can set; a full turn is [DIAL_TURN] minutes. */
private const val MAX_MINUTES = 120
private const val DIAL_TURN = 60
private val PRESETS = listOf(5, 10, 15, 30)

/**
 * Local feature build: Timer ("Time a quiet break"). Pick minutes on the dial or with a chip, Start, and the Fitbit Air
 * buzzes twice-double when the time is up. The countdown shows over other apps when that is allowed.
 */
@Composable
fun TimerScreen(engine: Engine) {
    val a = LocalAirColors.current
    val context = LocalContext.current
    val run by TimerService.running.collectAsStateWithLifecycle()
    var minutes by rememberSaveable { mutableIntStateOf(10) }
    val resumed = rememberResumeTick()
    val canOverlay = remember(resumed) { SystemSettings.canDrawOverlays(context) }
    // Elapsed realtime, every 250 ms while running, so the dial sweeps smoothly.
    val now by produceState(SystemClock.elapsedRealtime(), run) {
        while (run != null) { value = SystemClock.elapsedRealtime(); delay(250) }
    }
    val r = run
    val leftMs = r?.leftMs(now) ?: minutes * 60_000L
    val fraction = if (r != null) leftMs.toFloat() / r.totalMs else minutes.toFloat() / DIAL_TURN

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(bottom = 20.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().edgeFades(scroll, a.bg).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Timer", style = Type.heading, color = a.ink)
                Text("Time a quiet break. Your Fitbit Air buzzes when it’s over, so you can look away from the clock.",
                    style = Type.body, color = a.muted)
            }
            Dial(fraction.coerceIn(0f, 1f), TimerService.clock(leftMs), if (r == null) "Drag to set" else "left",
                enabled = r == null, Modifier.align(Alignment.CenterHorizontally)) { minutes = it.coerceIn(1, MAX_MINUTES) }
            if (r == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS.forEach { m ->
                    Pill("$m min", { minutes = m }, Modifier.weight(1f), filled = minutes == m, small = true)
                }
            }
            if (!canOverlay) Note(Curve.INFO, androidx.compose.ui.text.AnnotatedString(
                "Allow “Display over other apps” to see the countdown on top of other apps."), link = "Allow") {
                context.startActivity(Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
            TextAction("Try the time’s-up buzz", { engine.buzz("Timer test", Buzz.TIME_UP, urgent = true, quietAware = false) }, curve = Curve.TIMER)
        }
        Box(Modifier.padding(horizontal = 20.dp)) {
            if (r == null) Pill("Start", { TimerService.start(context, minutes * 60_000L) }, Modifier.fillMaxWidth())
            else Pill("Stop", { TimerService.stop(context) }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

/** A ring that empties as time passes; while idle, dragging round it sets the minutes (a full turn is an hour). */
@Composable
private fun Dial(fraction: Float, time: String, caption: String, enabled: Boolean, modifier: Modifier, onMinutes: (Int) -> Unit) {
    val a = LocalAirColors.current
    // Turns already wound, so dragging past 12 o'clock keeps counting up to MAX_MINUTES.
    var lastAngle by remember { mutableIntStateOf(-1) }
    var turns by remember { mutableIntStateOf(0) }
    fun angleMinutes(p: Offset, size: androidx.compose.ui.unit.IntSize): Int {
        val c = Offset(size.width / 2f, size.height / 2f)
        val deg = ((atan2(p.y - c.y, p.x - c.x) * 180 / PI + 90 + 360) % 360).roundToInt()
        if (lastAngle >= 0) {
            if (lastAngle > 300 && deg < 60) turns++ else if (lastAngle < 60 && deg > 300 && turns > 0) turns--
        }
        lastAngle = deg
        return turns * DIAL_TURN + (deg / 6.0).roundToInt().coerceAtLeast(if (turns == 0) 1 else 0)
    }
    Box(
        modifier.fillMaxWidth(0.82f).aspectRatio(1f)
            .semantics { contentDescription = "$time $caption" }
            .then(if (enabled) Modifier
                .pointerInput(Unit) { detectTapGestures { onMinutes(angleMinutes(it, size).also { lastAngle = -1; turns = 0 }) } }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { lastAngle = -1; turns = 0 }) { change, _ -> onMinutes(angleMinutes(change.position, size)) }
                } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 14.dp.toPx()
            val inset = w / 2 + 12.dp.toPx()
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            val tl = Offset(inset, inset)
            drawArc(a.line, 0f, 360f, false, tl, arc, style = Stroke(w))
            val laps = fraction.coerceAtMost(1f)
            drawArc(a.accent, -90f, 360f * laps, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
            // Minute ticks every 5 minutes.
            val r1 = size.width / 2 - 4.dp.toPx(); val r0 = r1 - 6.dp.toPx()
            for (i in 0 until 12) {
                val t = i * PI / 6 - PI / 2
                drawLine(a.muted, Offset(center.x + (r0 * cos(t)).toFloat(), center.y + (r0 * sin(t)).toFloat()),
                    Offset(center.x + (r1 * cos(t)).toFloat(), center.y + (r1 * sin(t)).toFloat()), 1.5.dp.toPx())
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(time, style = Type.number(56, 60), color = a.ink)
            Label(caption)
        }
    }
}
