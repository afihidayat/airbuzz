package com.davort.airbuzz.feature

import android.content.Context

/** Local feature build: the stores the new tools share, made once per process. */
class Features(context: Context) {
    val patterns = PatternStore(context)
    val reminders = ReminderStore(context)

    companion object {
        @Volatile private var instance: Features? = null
        fun get(context: Context): Features =
            instance ?: synchronized(this) { instance ?: Features(context.applicationContext).also { instance = it } }
    }
}

val Context.features: Features get() = Features.get(this)
