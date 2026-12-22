package com.davort.airbuzz.feature

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.davort.airbuzz.R
import com.davort.airbuzz.engine
import com.davort.airbuzz.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** The parts of a workout. Each start is cued on the Fitbit Air with its own buzz, so you can tell them apart by feel. */
enum class PhaseKind(val label: String, val cue: List<Long>) {
    WARM_UP("Warm up", Buzz.QUICK.gapsMs),
    WORK("Work", Buzz.DOUBLE.gapsMs),
    REST("Rest", Buzz.QUICK.gapsMs),
    COOL_DOWN("Cool down", Buzz.QUICK.gapsMs),
}

data class Phase(val kind: PhaseKind, val round: Int, val ms: Long)

/** An interval workout: optional warm-up, [rounds] of work and rest (no rest after the last round), optional cool-down. */
data class Workout(
    val id: Long,
    val name: String,
    val warmUpS: Int = 0,
    val workS: Int = 40,
    val restS: Int = 20,
    val rounds: Int = 8,
    val coolDownS: Int = 0,
) {
    fun phases(): List<Phase> = buildList {
        if (warmUpS > 0) add(Phase(PhaseKind.WARM_UP, 0, warmUpS * 1_000L))
        for (r in 1..rounds) {
            add(Phase(PhaseKind.WORK, r, workS * 1_000L))
            if (r < rounds && restS > 0) add(Phase(PhaseKind.REST, r, restS * 1_000L))
        }
        if (coolDownS > 0) add(Phase(PhaseKind.COOL_DOWN, 0, coolDownS * 1_000L))
    }

    val totalMs: Long get() = phases().sumOf { it.ms }

    companion object {
        const val MAX_ROUNDS = 50
        /** Three quick taps: the last round's work starts. */
        val LAST_ROUND_CUE: List<Long> = Buzz.FLIP.gapsMs
    }
}

/** Saved workouts, in the app's private preferences. */
class WorkoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("workouts", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val workouts: StateFlow<List<Workout>> = state

    fun save(w: Workout) = write(state.value.filter { it.id != w.id } + w)
    fun delete(id: Long) = write(state.value.filter { it.id != id })
    fun byId(id: Long) = state.value.firstOrNull { it.id == id }

    private fun write(list: List<Workout>) {
        state.value = list.sortedBy { it.id }
        prefs.edit().putString("v1", JSONArray(state.value.map(::encode)).toString()).apply()
    }

    private fun load(): List<Workout> = runCatching {
        val a = JSONArray(prefs.getString("v1", "[]"))
        (0 until a.length()).map { decode(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    companion object {
        fun encode(w: Workout) = JSONObject().put("id", w.id).put("name", w.name).put("warmUp", w.warmUpS).put("work", w.workS)
            .put("rest", w.restS).put("rounds", w.rounds).put("coolDown", w.coolDownS)

        fun decode(o: JSONObject) = Workout(o.getLong("id"), o.getString("name"), o.optInt("warmUp"), o.optInt("work", 40),
            o.optInt("rest", 20), o.optInt("rounds", 8), o.optInt("coolDown"))
    }
}

/** A running workout. Times are elapsed realtime. */
data class WorkoutRun(val workout: Workout, val phases: List<Phase>, val index: Int, val phaseEndsAt: Long, val startedAt: Long) {
    val phase: Phase get() = phases[index]
    fun leftMs(now: Long = SystemClock.elapsedRealtime()) = (phaseEndsAt - now).coerceAtLeast(0)
}

/** What the summary shows after a workout ends or is stopped. */
data class WorkoutSummary(val name: String, val elapsedMs: Long, val roundsDone: Int, val rounds: Int, val finished: Boolean)

/**
 * Local feature build: Workouts. Runs the phases in a foreground service like Timer, with the time left floating over
 * other apps, and buzzes the Fitbit Air at the start of each phase: Double for work, one tap for rest, warm-up and
 * cool-down, three quick taps when the last round starts, and the time's-up buzz at the end.
 */
class WorkoutService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val overlay by lazy { FloatingPill(this, "Workout, time left", OPEN_WORKOUTS) }
    private var wake: PowerManager.WakeLock? = null

    private val tick = object : Runnable {
        override fun run() {
            val run = state.value ?: return
            val left = run.leftMs()
            if (left <= 0) return advance(run)
            overlay.text = pillText(run, left)
            main.postDelayed(this, (left % 1_000).let { if (it == 0L) 1_000 else it })
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { end(state.value, finished = false); return START_NOT_STICKY }
            ACTION_START -> {
                val w = features.workouts.byId(intent.getLongExtra(EXTRA_ID, -1))
                val phases = w?.phases().orEmpty()
                if (w == null || phases.isEmpty() || !features.toggles.isOn(Tool.WORKOUTS)) { stopSelf(); return START_NOT_STICKY }
                val now = SystemClock.elapsedRealtime()
                val run = WorkoutRun(w, phases, 0, now + phases[0].ms, now)
                state.value = run
                summaryState.value = null
                ServiceCompat.startForeground(this, ONGOING_ID, ongoing(run),
                    if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
                wake?.release()
                wake = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AirBuzz:workout").apply { acquire(w.totalMs + 60_000) }
                engine.note("Workout started: ${w.name}, ${phases.size} phases, ${TimerService.clock(w.totalMs)}")
                cue(run)
                overlay.show()
                main.removeCallbacks(tick)
                tick.run()
            }
        }
        return START_NOT_STICKY
    }

    private fun cue(run: WorkoutRun) {
        val p = run.phase
        val last = p.kind == PhaseKind.WORK && p.round == run.workout.rounds && run.workout.rounds > 1
        engine.buzz("${run.workout.name} · ${p.kind.label}${if (p.round > 0) " ${p.round}" else ""}",
            if (last) Workout.LAST_ROUND_CUE else p.kind.cue, urgent = true)
    }

    private fun advance(run: WorkoutRun) {
        val next = run.index + 1
        if (next >= run.phases.size) return end(run, finished = true)
        // From the planned end, not now, so a late tick doesn't stretch the workout.
        val r = run.copy(index = next, phaseEndsAt = run.phaseEndsAt + run.phases[next].ms)
        state.value = r
        cue(r)
        getSystemService(NotificationManager::class.java).notify(ONGOING_ID, ongoing(r))
        tick.run()
    }

    private fun end(run: WorkoutRun?, finished: Boolean) {
        if (run != null) {
            val done = if (finished) run.workout.rounds
                else run.phases.take(run.index).count { it.kind == PhaseKind.WORK }
            val elapsed = SystemClock.elapsedRealtime() - run.startedAt
            summaryState.value = WorkoutSummary(run.workout.name, elapsed, done, run.workout.rounds, finished)
            if (finished) engine.buzz("${run.workout.name} · done", Buzz.TIME_UP, urgent = true)
            engine.note("Workout ${if (finished) "finished" else "stopped"}: ${run.workout.name}, $done/${run.workout.rounds} rounds, " +
                TimerService.clock(elapsed))
        }
        state.value = null
        main.removeCallbacks(tick)
        overlay.hide()
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        overlay.hide()
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun openApp() = PendingIntent.getActivity(this, 2,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN, OPEN_WORKOUTS),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ongoing(run: WorkoutRun): Notification {
        val stop = PendingIntent.getService(this, 3, Intent(this, WorkoutService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_buzz)
            .setContentTitle("${run.workout.name} · ${phaseLabel(run)}")
            .setContentText("Your Fitbit Air buzzes at each change")
            .setWhen(System.currentTimeMillis() + run.leftMs())
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, "Stop", stop)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_START = "com.davort.airbuzz.WORKOUT_START"
        const val ACTION_STOP = "com.davort.airbuzz.WORKOUT_STOP"
        private const val EXTRA_ID = "id"
        const val OPEN_WORKOUTS = "workouts"
        private const val ONGOING_ID = 22
        private const val CHANNEL = "workout"

        private val state = MutableStateFlow<WorkoutRun?>(null)
        val running: StateFlow<WorkoutRun?> = state
        private val summaryState = MutableStateFlow<WorkoutSummary?>(null)
        val summary: StateFlow<WorkoutSummary?> = summaryState
        fun clearSummary() { summaryState.value = null }

        /** "Work 3/8", "Rest 3/8", "Warm up". */
        fun phaseLabel(run: WorkoutRun) = run.phase.let { p ->
            if (p.round > 0) "${p.kind.label} ${p.round}/${run.workout.rounds}" else p.kind.label
        }

        private fun pillText(run: WorkoutRun, left: Long) = "${run.phase.kind.label.substringBefore(' ')} ${TimerService.clock(left)}"

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Workout", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The running workout and its current phase. Silent; your Fitbit Air buzzes."
                    setShowBadge(false)
                })
        }

        fun start(context: Context, id: Long) {
            context.startForegroundService(Intent(context, WorkoutService::class.java).setAction(ACTION_START).putExtra(EXTRA_ID, id))
        }

        fun stop(context: Context) {
            if (state.value == null) return
            context.startService(Intent(context, WorkoutService::class.java).setAction(ACTION_STOP))
        }
    }
}
