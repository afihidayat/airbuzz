package com.davort.airbuzz

import com.davort.airbuzz.data.DebugLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

/** Check the private file as well as the text shown by Share log. */
class DebugLogTest {
    private fun at(year: Int, month: Int, day: Int, hour: Int = 12) =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0) }.timeInMillis

    private fun steps(log: DebugLog) = log.text().lines().filter { it.isNotBlank() }.map { it.substringAfter("  ") }

    @Test fun oversizedLegacyFileIsTrimmedOnLoadEvenIfAllStepsAreRecent() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        file.writeText((1..3000).joinToString("\n", postfix = "\n") { "12-12 10:00:00.000  step $it" })
        assertTrue(file.setLastModified(at(2026, 12, 12)))
        val log = DebugLog(file) { at(2026, 12, 12) }
        assertEquals((2001..3000).map { "step $it" }, steps(log))
        assertEquals(1000, file.readLines().size)
        assertEquals("12-12 10:00:00.000  step 2001", log.text().lineSequence().first())
    }

    @Test fun dailyRestartsCannotAccumulateExtraStepsOnDisk() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        for (day in 1..10) {
            val log = DebugLog(file) { at(2026, 12, day) }
            (1..500).forEach { log.add("day $day step $it") }
            assertEquals(minOf(day * 500, 1000), file.readLines().size)
        }
        val log = DebugLog(file) { at(2026, 12, 10) }
        assertEquals("day 9 step 1", steps(log).first())
        assertEquals("day 10 step 500", steps(log).last())
        log.add("one more")
        assertTrue(file.readLines().size <= 1000)
        assertEquals("one more", steps(DebugLog(file) { at(2026, 12, 10) }).last())
    }

    @Test fun migrationPreservesDecemberStepsInJanuaryButNotAYearLater() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        for (year in listOf(2026, 2027)) {
            file.writeText("12-31 23:59:59.000  last year\n01-01 00:00:01.000  this year\n")
            assertTrue(file.setLastModified(at(2026, 1, 1)))
            val log = DebugLog(file) { at(year, 1, 2) }
            val expected = if (year == 2026) listOf("last year", "this year") else emptyList()
            assertEquals(expected, steps(log))
            assertEquals(expected.size, file.readLines().size)
        }
    }

    @Test fun aStepFromTheSameDayLastYearIsNotRecent() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        DebugLog(file) { at(2026, 12, 12) }.add("old")
        val log = DebugLog(file) { at(2027, 12, 12) }
        assertEquals(emptyList<String>(), steps(log))
        assertEquals(0L, file.length())
    }

    @Test fun linesOlderThanAWeekAreDeletedAcrossNewYearAndRestarts() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        var now = at(2026, 12, 28)
        val log = DebugLog(file) { now }
        log.add("old")
        now = at(2026, 12, 31, 23)
        log.add("new year's eve")
        now = at(2027, 1, 4, 13)
        log.add("january")
        // 7 days and 1 hour after "old"; New Year's Eve is 4 days old, though its stamp's month is later than January.
        assertEquals(listOf("new year's eve", "january"), steps(log))
        assertEquals(listOf("new year's eve", "january"), steps(DebugLog(file) { now }))

        now = at(2027, 1, 8, 0)
        assertEquals(listOf("january"), steps(DebugLog(file) { now }))
        assertEquals(1, file.readLines().count { it.isNotBlank() })
    }

    @Test fun theSharedTextKeepsTheNewestLinesThatFit() {
        val file = File.createTempFile("debug", ".log").apply { deleteOnExit() }
        val log = DebugLog(file) { at(2026, 11, 27) }
        (1..5).forEach { log.add("step $it") }
        // Each line is an 18-character stamp, two spaces and "step N": 26 characters, with one break between lines.
        assertEquals(listOf("step 4", "step 5"), log.newest(53).lines().map { it.substringAfter("  ") })
        assertEquals(listOf("step 5"), log.newest(52).lines().map { it.substringAfter("  ") })
        assertEquals(log.text(), log.newest(10_000))
    }
}
