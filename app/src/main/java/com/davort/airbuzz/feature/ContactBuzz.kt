package com.davort.airbuzz.feature

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A per-contact buzz: messages whose sender is [name] buzz [buzz] instead of the usual message pattern. */
data class ContactRule(val name: String, val buzz: Buzz)

/**
 * Local feature build: Per contact. Rules are tried in order and the first whose name matches the sender's name in
 * the notification wins; messages that match none buzz the usual message pattern. Names match whole, ignoring case
 * and spaces at the ends, because a messaging app's name for someone can differ from the phone's contacts.
 */
class ContactBuzzStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("contact_buzz", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val rules: StateFlow<List<ContactRule>> = state

    fun set(list: List<ContactRule>) {
        state.value = list
        save(list)
    }

    private fun save(list: List<ContactRule>) =
        prefs.edit().putString("v1", JSONArray(list.map { JSONObject().put("name", it.name).put("buzz", it.buzz.name) }).toString()).apply()

    /** The first rule matching any of [names] (sender first, then the chat's name), or null. */
    fun match(names: List<String?>): ContactRule? = match(state.value, names)

    private fun load(): List<ContactRule> {
        val raw = prefs.getString("v1", null) ?: return starting().also { save(it) }
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                runCatching { ContactRule(o.getString("name"), Buzz.valueOf(o.getString("buzz"))) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Rules for the first run: lines of "Name = BUZZ" in assets/contact_rules.txt when a local build has that file
     * (it stays out of git, so people's names aren't published), otherwise none.
     */
    private fun starting(): List<ContactRule> = runCatching {
        context.assets.open("contact_rules.txt").bufferedReader().readLines().let(::parse)
    }.getOrDefault(emptyList())

    companion object {
        /** "Name = DOUBLE" per line; blank lines, # comments and unknown buzzes are skipped. */
        fun parse(lines: List<String>): List<ContactRule> = lines.mapNotNull { line ->
            val (name, buzz) = line.substringBefore('#').split('=').map { it.trim() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            runCatching { ContactRule(name, Buzz.valueOf(buzz.uppercase())) }.getOrNull()?.takeIf { name.isNotEmpty() }
        }

        fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

        fun match(rules: List<ContactRule>, names: List<String?>): ContactRule? {
            val seen = names.filterNotNull().filter { it.isNotBlank() }
            return rules.firstOrNull { r -> r.name.isNotBlank() && seen.any { same(it, r.name) } }
        }
    }
}
