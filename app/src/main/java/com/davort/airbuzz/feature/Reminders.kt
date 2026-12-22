package com.davort.airbuzz.feature

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.davort.airbuzz.R
import com.davort.airbuzz.engine
import com.davort.airbuzz.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * A repeating reminder: every [everyMin] minutes between [fromMin] and [untilMin] (minutes after midnight) on [days]
 * (Calendar.SUNDAY..SATURDAY). It buzzes [buzz], or saved pattern [patternId] when set.
 */
data class Reminder(
    val id: Long,
    val title: String,
    val everyMin: Int,
    val days: Set<Int> = WEEKDAYS,
    val fromMin: Int = 9 * 60,
    val untilMin: Int = 18 * 60,
    val buzz: Buzz = Buzz.DOUBLE,
    val patternId: Long? = null,
    val on: Boolean = true,
    /** A snoozed reminder's next buzz, wall clock; 0 when not snoozed. */
    val snoozedUntil: Long = 0,
) {
    /** The next time this reminder buzzes after [now], or null when it never will. */
    fun next(now: Long): Long? {
        if (!on || days.isEmpty() || everyMin <= 0 || untilMin <= fromMin) return null
        if (snoozedUntil > now) return snoozedUntil
        val c = Calendar.getInstance()
        for (d in 0..7) {
            c.timeInMillis = now
            c.add(Calendar.DAY_OF_YEAR, d)
            if (c.get(Calendar.DAY_OF_WEEK) !in days) continue
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            val midnight = c.timeInMillis
            // The first slot is one interval after the window opens: "every 60 min from 9" buzzes at 10, 11, ...
            var m = fromMin + everyMin
            while (m <= untilMin) {
                val at = midnight + m * 60_000L
                if (at > now) return at
                m += everyMin
            }
        }
        return null
    }

    companion object {
        val WEEKDAYS = setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
        val EVERY_DAY = (Calendar.SUNDAY..Calendar.SATURDAY).toSet()
        const val SNOOZE_MIN = 10

        /** Starting points shown before any reminder exists. */
        val SUGGESTED = listOf(
            Reminder(1, "Take a walk", 60, on = false),
            Reminder(2, "Drink water", 30, buzz = Buzz.QUICK, on = false),
            Reminder(3, "Focus break", 25, buzz = Buzz.SPLIT, on = false),
        )
    }
}

/** Reminders in private preferences; every change re-arms the alarms. */
class ReminderStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val reminders: StateFlow<List<Reminder>> = state

    fun save(r: Reminder) = write(state.value.filter { it.id != r.id } + r)
    fun delete(id: Long) = write(state.value.filter { it.id != id })
    fun byId(id: Long) = state.value.firstOrNull { it.id == id }

    private fun write(list: List<Reminder>) {
        state.value = list.sortedBy { it.id }
        prefs.edit().putString("v1", JSONArray(state.value.map(::encode)).toString()).apply()
        ReminderAlarms.arm(context, state.value)
    }

    private fun load(): List<Reminder> = runCatching {
        prefs.getString("v1", null)?.let { s -> JSONArray(s).let { a -> (0 until a.length()).map { decode(a.getJSONObject(it)) } } }
    }.getOrNull() ?: Reminder.SUGGESTED

    private fun encode(r: Reminder) = JSONObject().put("id", r.id).put("title", r.title).put("every", r.everyMin)
        .put("days", JSONArray(r.days.toList())).put("from", r.fromMin).put("until", r.untilMin).put("buzz", r.buzz.name)
        .put("pattern", r.patternId ?: JSONObject.NULL).put("on", r.on).put("snoozed", r.snoozedUntil)

    private fun decode(o: JSONObject) = Reminder(
        o.getLong("id"), o.getString("title"), o.getInt("every"),
        o.getJSONArray("days").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() },
        o.getInt("from"), o.getInt("until"),
        runCatching { Buzz.valueOf(o.getString("buzz")) }.getOrDefault(Buzz.DOUBLE),
        if (o.isNull("pattern")) null else o.getLong("pattern"), o.getBoolean("on"), o.optLong("snoozed"),
    )
}

/**
 * One inexact alarm per reminder (setAndAllowWhileIdle, no exact-alarm permission): Android may shift it by a few
 * minutes in Doze, which suits "every 30 minutes". Re-armed after each buzz, at app start and after a restart.
 */
object ReminderAlarms {
    private const val CHANNEL = "reminders"
    const val ACTION_FIRE = "com.davort.airbuzz.REMINDER"
    const val ACTION_SNOOZE = "com.davort.airbuzz.REMINDER_SNOOZE"
    const val ACTION_DONE = "com.davort.airbuzz.REMINDER_DONE"
    private const val EXTRA_ID = "id"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A reminder buzzed your Fitbit Air, with Snooze. Silent on the phone."
                setSound(null, null); enableVibration(false)
            })
    }

    private fun intent(context: Context, action: String, id: Long) = PendingIntent.getBroadcast(context, 31 * id.hashCode() + action.hashCode(),
        Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun arm(context: Context, list: List<Reminder>) {
        val am = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val off = !context.features.toggles.isOn(Tool.REMINDERS)
        list.forEach { r ->
            val pi = intent(context, ACTION_FIRE, r.id)
            val at = if (off) null else r.next(now)
            if (at == null) am.cancel(pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun fire(context: Context, id: Long) {
        val store = context.features.reminders
        val r = store.byId(id) ?: return
        if (!context.features.toggles.isOn(Tool.REMINDERS)) return
        if (r.snoozedUntil != 0L) store.save(r.copy(snoozedUntil = 0)) else arm(context, store.reminders.value)
        val gaps = context.features.patterns.byId(r.patternId)?.gaps() ?: r.buzz.gapsMs
        context.engine.buzz(r.title, gaps)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_buzz)
            .setContentTitle(r.title)
            .setContentText("Every ${r.everyMin} min")
            .setAutoCancel(true)
            .setTimeoutAfter(r.everyMin * 60_000L)
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Snooze ${Reminder.SNOOZE_MIN} min", intent(context, ACTION_SNOOZE, id))
            .addAction(0, "Done", intent(context, ACTION_DONE, id))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(notificationId(id), n) }
    }

    fun snooze(context: Context, id: Long) {
        val store = context.features.reminders
        val r = store.byId(id) ?: return
        context.engine.note("${r.title}: snoozed ${Reminder.SNOOZE_MIN} min")
        store.save(r.copy(snoozedUntil = System.currentTimeMillis() + Reminder.SNOOZE_MIN * 60_000L))
        context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
    }

    fun done(context: Context, id: Long) = context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))

    private fun notificationId(id: Long) = 1_000 + (id % 10_000).toInt()

    fun idOf(intent: Intent) = intent.getLongExtra(EXTRA_ID, -1)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderAlarms.ACTION_FIRE -> ReminderAlarms.fire(context, ReminderAlarms.idOf(intent))
            ReminderAlarms.ACTION_SNOOZE -> ReminderAlarms.snooze(context, ReminderAlarms.idOf(intent))
            ReminderAlarms.ACTION_DONE -> ReminderAlarms.done(context, ReminderAlarms.idOf(intent))
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                ReminderAlarms.arm(context, context.features.reminders.reminders.value)
        }
    }
}
