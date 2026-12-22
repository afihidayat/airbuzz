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
import java.util.Locale

/** A running timer: [endsAt] and [startedAt] are elapsed realtime, so a clock change can't move them. */
data class TimerRun(val label: String, val startedAt: Long, val endsAt: Long) {
    val totalMs get() = endsAt - startedAt
    fun leftMs(now: Long = SystemClock.elapsedRealtime()) = (endsAt - now).coerceAtLeast(0)
}

/**
 * Local feature build: Timer. Counts down in a foreground service, so it keeps going with AirBuzz in the background
 * and the screen off, shows the time left over other apps when "Display over other apps" is allowed, and buzzes the
 * Fitbit Air when the time is up. A partial wake lock for the timer's length keeps the countdown on time while the
 * phone sleeps, without asking for exact alarms.
 */
class TimerService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val overlay by lazy { FloatingPill(this, "Timer, time left", OPEN_TIMER) }
    private var wake: PowerManager.WakeLock? = null

    private val tick = object : Runnable {
        override fun run() {
            val run = state.value ?: return
            val left = run.leftMs()
            if (left <= 0) return finish(run)
            overlay.text = clock(left)
            // Wake on the second boundary so the readout never skips a second.
            main.postDelayed(this, (left % 1_000).let { if (it == 0L) 1_000 else it })
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stop("Timer stopped"); return START_NOT_STICKY }
            ACTION_START -> {
                val ms = intent.getLongExtra(EXTRA_MS, 0)
                if (ms <= 0) { stopSelf(); return START_NOT_STICKY }
                val now = SystemClock.elapsedRealtime()
                val run = TimerRun(intent.getStringExtra(EXTRA_LABEL) ?: "Timer", now, now + ms)
                state.value = run
                ServiceCompat.startForeground(this, ONGOING_ID, ongoing(run),
                    if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
                wake?.release()
                wake = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AirBuzz:timer").apply { acquire(ms + 60_000) }
                engine.note("Timer started: ${clock(ms)}")
                overlay.show()
                main.removeCallbacks(tick)
                tick.run()
            }
        }
        return START_NOT_STICKY
    }

    private fun finish(run: TimerRun) {
        engine.buzz(run.label, Buzz.TIME_UP, urgent = true)
        getSystemService(NotificationManager::class.java).notify(DONE_ID,
            NotificationCompat.Builder(this, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_stat_buzz)
                .setContentTitle("Time’s up")
                .setContentText("${run.label} · ${clock(run.totalMs)}")
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .build())
        stop("${run.label} done after ${clock(run.totalMs)}")
    }

    private fun stop(line: String) {
        if (state.value != null) engine.note(line)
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

    private fun openApp() = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN, OPEN_TIMER),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** The ongoing notification: Android counts it down itself, so it needs no updates. */
    private fun ongoing(run: TimerRun): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, TimerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_stat_buzz)
            .setContentTitle(run.label)
            .setContentText("Your Fitbit Air buzzes when the time is up")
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
        const val ACTION_START = "com.davort.airbuzz.TIMER_START"
        const val ACTION_STOP = "com.davort.airbuzz.TIMER_STOP"
        private const val EXTRA_MS = "ms"
        private const val EXTRA_LABEL = "label"
        const val OPEN_TIMER = "timer"
        private const val ONGOING_ID = 20
        private const val DONE_ID = 21
        private const val CHANNEL_RUNNING = "timer"
        private const val CHANNEL_DONE = "timer_done"

        private val state = MutableStateFlow<TimerRun?>(null)
        val running: StateFlow<TimerRun?> = state

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_RUNNING, "Timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The running timer, counting down. Silent."
                setShowBadge(false)
            })
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Time’s up", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A timer finished. Your Fitbit Air buzzes too."
                enableVibration(false)
                setSound(null, null)
            })
        }

        fun start(context: Context, ms: Long, label: String = "Timer") {
            context.startForegroundService(Intent(context, TimerService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_MS, ms).putExtra(EXTRA_LABEL, label))
        }

        fun stop(context: Context) {
            if (state.value == null) return
            context.startService(Intent(context, TimerService::class.java).setAction(ACTION_STOP))
        }

        /** "4:59", "1:02:03". */
        fun clock(ms: Long): String {
            val s = (ms + 999) / 1_000
            return if (s >= 3_600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3_600, s / 60 % 60, s % 60)
            else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
        }
    }
}
