package com.davort.airbuzz.feature

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One step of a pattern: a named buzz, or a pause. */
sealed interface Step {
    data class Pulse(val buzz: Buzz) : Step
    data class Pause(val ms: Long) : Step
}

/** A saved pattern: pulses and pauses played in one go on the Fitbit Air. */
data class Pattern(val id: Long, val name: String, val steps: List<Step>) {
    /** Tap times from the first tap, in ms. Pulses follow each other [PULSE_SPACING_MS] apart unless a pause sits between. */
    fun tapTimes(): List<Long> {
        val out = mutableListOf<Long>()
        var t = 0L
        var afterPulse = false
        for (s in steps) when (s) {
            is Step.Pause -> { t += s.ms; afterPulse = false }
            is Step.Pulse -> {
                if (afterPulse) t += PULSE_SPACING_MS
                out += t
                s.buzz.gapsMs.forEach { g -> t += g; out += t }
                afterPulse = true
            }
        }
        return out
    }

    /** Gaps for BandCommand.Pattern; null when the pattern has no pulse. */
    fun gaps(): List<Long>? = tapTimes().takeIf { it.isNotEmpty() }?.zipWithNext { a, b -> b - a }

    val lengthMs: Long get() = tapTimes().lastOrNull() ?: 0

    companion object {
        const val PULSE_SPACING_MS = 600L
        const val MAX_STEPS = 12
        /** Longest pattern; the band session stays open throughout, so keep it short. */
        const val MAX_LENGTH_MS = 10_000L
    }
}

/** Saved patterns, in the app's private preferences. */
class PatternStore(context: Context) {
    private val prefs = context.getSharedPreferences("patterns", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val patterns: StateFlow<List<Pattern>> = state

    fun save(p: Pattern) = write(state.value.filter { it.id != p.id } + p)
    fun delete(id: Long) = write(state.value.filter { it.id != id })
    fun byId(id: Long?) = state.value.firstOrNull { it.id == id }

    private fun write(list: List<Pattern>) {
        state.value = list
        prefs.edit().putString("v1", JSONArray(list.map(::encode)).toString()).apply()
    }

    private fun load(): List<Pattern> = runCatching {
        val a = JSONArray(prefs.getString("v1", "[]"))
        (0 until a.length()).map { decode(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    companion object {
        fun encode(p: Pattern) = JSONObject().put("id", p.id).put("name", p.name).put("steps", JSONArray(p.steps.map {
            when (it) {
                is Step.Pulse -> JSONObject().put("buzz", it.buzz.name)
                is Step.Pause -> JSONObject().put("pause", it.ms)
            }
        }))

        fun decode(o: JSONObject): Pattern {
            val a = o.getJSONArray("steps")
            val steps = (0 until a.length()).mapNotNull { i ->
                val s = a.getJSONObject(i)
                when {
                    s.has("buzz") -> runCatching { Step.Pulse(Buzz.valueOf(s.getString("buzz"))) }.getOrNull()
                    s.has("pause") -> Step.Pause(s.getLong("pause"))
                    else -> null
                }
            }
            return Pattern(o.getLong("id"), o.getString("name"), steps)
        }
    }
}
