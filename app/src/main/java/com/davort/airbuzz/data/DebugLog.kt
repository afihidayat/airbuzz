package com.davort.airbuzz.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * AirBuzz's own record of its last steps, kept on the phone so a missed buzz can be diagnosed from Settings → Share
 * log. The phone's system log keeps only a few minutes. Lines name apps and outcomes, never message text or callers.
 * Lines older than a week are deleted, as the privacy policy says, and at most [KEEP] are kept.
 */
class DebugLog(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    private val format = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT)
    // Keep an absolute time on disk. The human-readable stamp in a shared log has no year or time zone.
    private data class Step(val at: Long, val text: String)
    private val lines = ArrayDeque<Step>()

    init {
        val t = now()
        // Older versions could append indefinitely across restarts. Only load the tail into memory.
        val tail = ArrayDeque<String>()
        var rewrite = false
        val read = runCatching {
            file.forEachLine { line ->
                if (tail.size == KEEP) {
                    tail.removeFirst()
                    rewrite = true
                }
                tail.addLast(line)
            }
        }
        val lastWrite = file.lastModified().coerceAtMost(t)
        for (line in tail) {
            val at = line.substringBefore(' ').toLongOrNull()
            val step = if (at != null) Step(at, line.substringAfter(' ')) else {
                rewrite = true
                Step(legacyTime(line, lastWrite) ?: continue, line)
            }
            if (t - step.at <= WEEK_MS) lines.addLast(step)
        }
        if (read.isSuccess && (rewrite || lines.size != tail.size)) save()
    }

    @Synchronized
    fun add(line: String) {
        val t = now()
        val stamped = "${format.format(Date(t))}  ${line.replace('\n', ' ').replace('\r', ' ')}"
        val expired = prune(t)
        // Make room for a batch so a busy band doesn't rewrite the whole file on every step on the main thread.
        val full = lines.size == KEEP
        if (full) repeat(50) { lines.removeFirst() }
        lines.addLast(Step(t, stamped))
        if (expired || full) save() else runCatching { file.appendText("$t $stamped\n") }
    }

    @Synchronized
    fun clearExpired() {
        val cutoff = now() - WEEK_MS
        // A clock correction can put older steps after a newer one.
        if (lines.removeAll { it.at < cutoff }) save()
    }

    @Synchronized
    fun text(): String {
        clearExpired()
        return lines.joinToString("\n") { it.text }
    }

    /**
     * The newest lines that fit in [maxChars] with their line breaks, oldest of them first. Share log sends this as text
     * alongside the full log as a file: a OnePlus tester's shared text arrived cut at 20,000 characters, which kept only
     * the oldest lines (27 Nov).
     */
    @Synchronized
    fun newest(maxChars: Int): String {
        val all = text().lines()
        var used = -1 // the newest line has no break after it
        val from = all.indices.reversed().firstOrNull { i -> (used + all[i].length + 1).also { used = it } > maxChars }?.plus(1) ?: 0
        return all.drop(from).joinToString("\n")
    }

    private fun prune(t: Long): Boolean {
        val before = lines.size
        while (lines.isNotEmpty() && t - lines.first().at > WEEK_MS) lines.removeFirst()
        return lines.size != before
    }

    /** Through 0.9.25 the file used the shared format. A December line in January belongs to last year. */
    private fun legacyTime(line: String, lastWrite: Long): Long? {
        val parsed = runCatching { format.parse(line.take(STAMP_LENGTH)) }.getOrNull() ?: return null
        val year = Calendar.getInstance().apply { timeInMillis = lastWrite }.get(Calendar.YEAR)
        val c = Calendar.getInstance().apply { time = parsed; set(Calendar.YEAR, year) }
        if (c.timeInMillis > lastWrite + 24 * 3600_000L) c.add(Calendar.YEAR, -1)
        return c.timeInMillis
    }

    private fun save() {
        runCatching { file.bufferedWriter().use { out -> lines.forEach { out.write("${it.at} ${it.text}\n") } } }
    }

    companion object {
        const val KEEP = 1000
        const val WEEK_MS = 7L * 24 * 3600_000
        private const val STAMP_LENGTH = 18
    }
}
