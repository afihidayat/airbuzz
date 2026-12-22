package com.davort.airbuzz.feature

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Local feature build: the stores the new tools share, made once per process. */
class Features(context: Context) {
    val toggles = FeatureToggles(context)
    val patterns = PatternStore(context)
    val reminders = ReminderStore(context)
    val workouts = WorkoutStore(context)
    val contactBuzz = ContactBuzzStore(context)

    companion object {
        @Volatile private var instance: Features? = null
        fun get(context: Context): Features =
            instance ?: synchronized(this) { instance ?: Features(context.applicationContext).also { instance = it } }
    }
}

val Context.features: Features get() = Features.get(this)

/** The tools that can be switched off one by one in Settings → Features. */
enum class Tool(val label: String, val hint: String) {
    TAP("Tap to buzz", "Buzz tiles on the Alerts tab"),
    TIMER("Timer", "Count down a quiet break"),
    WORKOUTS("Workouts", "Intervals and rounds, cued on your Fitbit Air"),
    PATTERNS("Patterns", "Make your own buzz shapes"),
    CONTACTS("Per contact", "Its own buzz for messages from chosen people"),
    REMINDERS("Reminders", "Buzzes that repeat through the day"),
}

/**
 * Which tools are on. Off means its tab or tile is hidden and nothing of it runs in the background: a running timer or
 * workout stops and reminder alarms are cancelled. The switched-off set is stored, so a tool added later starts on.
 */
class FeatureToggles(private val context: Context) {
    private val prefs = context.getSharedPreferences("features", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val on: StateFlow<Set<Tool>> = state

    fun isOn(t: Tool) = t in state.value

    fun set(t: Tool, on: Boolean) {
        if (on == isOn(t)) return
        state.value = if (on) state.value + t else state.value - t
        prefs.edit().putStringSet("off", (Tool.entries.toSet() - state.value).map { it.name }.toSet()).apply()
        when (t) {
            Tool.TIMER -> if (!on) TimerService.stop(context)
            Tool.WORKOUTS -> if (!on) WorkoutService.stop(context)
            Tool.REMINDERS -> ReminderAlarms.arm(context, context.features.reminders.reminders.value)
            else -> {}
        }
    }

    private fun load(): Set<Tool> {
        val off = prefs.getStringSet("off", emptySet()).orEmpty()
        return Tool.entries.filter { it.name !in off }.toSet()
    }
}
