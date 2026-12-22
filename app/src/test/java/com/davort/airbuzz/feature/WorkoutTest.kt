package com.davort.airbuzz.feature

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutTest {
    @Test fun noRestAfterLastRound() {
        val p = Workout(1, "T", workS = 20, restS = 10, rounds = 3).phases()
        assertEquals(listOf(PhaseKind.WORK, PhaseKind.REST, PhaseKind.WORK, PhaseKind.REST, PhaseKind.WORK), p.map { it.kind })
        assertEquals(80_000L, Workout(1, "T", workS = 20, restS = 10, rounds = 3).totalMs)
    }

    @Test fun warmUpAndCoolDownWrapTheRounds() {
        val p = Workout(1, "T", warmUpS = 60, workS = 30, restS = 0, rounds = 2, coolDownS = 30).phases()
        assertEquals(listOf(PhaseKind.WARM_UP, PhaseKind.WORK, PhaseKind.WORK, PhaseKind.COOL_DOWN), p.map { it.kind })
        assertEquals(listOf(0, 1, 2, 0), p.map { it.round })
    }
}
