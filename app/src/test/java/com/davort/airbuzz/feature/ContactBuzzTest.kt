package com.davort.airbuzz.feature

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactBuzzTest {
    private val rules = ContactBuzzStore.parse(listOf("# test", "Ana Putri = Double", "Budi = quick", "Cici = Quick", "bad line", "Dedi = LOUD"))

    @Test fun matchesWholeNameIgnoringCaseAndSpaces() {
        assertEquals(Buzz.DOUBLE, ContactBuzzStore.match(rules, listOf(" ana putri ", null))?.buzz)
        assertEquals(Buzz.QUICK, ContactBuzzStore.match(rules, listOf("Cici"))?.buzz)
    }

    @Test fun partOfANameIsNoMatch() {
        assertNull(ContactBuzzStore.match(rules, listOf("Cici Putri", "Ana")))
    }

    @Test fun firstRuleWins() {
        val r = listOf(ContactRule("Ana", Buzz.FLIP), ContactRule("Family", Buzz.DOUBLE))
        assertEquals(Buzz.FLIP, ContactBuzzStore.match(r, listOf("Ana", "Family"))?.buzz)
        assertEquals(Buzz.DOUBLE, ContactBuzzStore.match(r, listOf("Budi", "Family"))?.buzz)
    }

    @Test fun parseSkipsCommentsAndUnknownBuzzes() {
        assertEquals(3, rules.size)
    }

    @Test fun nobodyMatchesWithoutNames() {
        assertNull(ContactBuzzStore.match(rules, listOf(null, "")))
    }
}
