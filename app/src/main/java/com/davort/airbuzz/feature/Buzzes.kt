package com.davort.airbuzz.feature

/**
 * Local feature build: the named buzz shapes used by Timer, Workouts, Patterns, Reminders and Tap to buzz.
 * Each is the gaps between taps, counted from the start of the tap before (see BandCommand.Pattern); no gaps is one tap.
 * The Fitbit Air has one motor and two strengths, so a shape is only taps and pauses. AirBuzz keeps the band's saved
 * strength, so all taps of a shape share it.
 */
enum class Buzz(val label: String, val gapsMs: List<Long>, val hint: String) {
    QUICK("Quick", emptyList(), "One tap"),
    DOUBLE("Double", listOf(300L), "Two taps close together"),
    SPLIT("Split", listOf(1_000L), "Tap, a second's pause, tap"),
    FLIP("Flip", listOf(250L, 250L), "Three quick taps"),
    ;

    companion object {
        /** Twice Double with a breath between: the time's-up buzz, hard to mistake for a message. */
        val TIME_UP: List<Long> = listOf(300L, 900L, 300L)
    }
}

/** Gaps for [buzzes] played one after another, [pauseMs] between them. */
fun chain(buzzes: List<Buzz>, pauseMs: Long = 900L): List<Long> =
    buzzes.flatMapIndexed { i, b -> (if (i == 0) emptyList() else listOf(pauseMs)) + b.gapsMs }
