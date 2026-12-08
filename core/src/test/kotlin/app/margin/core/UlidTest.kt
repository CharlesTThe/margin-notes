package app.margin.core

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UlidTest {
    @Test
    fun matchesTheTimePartOfTheSpecExample() {
        // Example from the ULID spec: time 1469918176385 encodes as 01ARYZ6S41
        assertEquals("01ARYZ6S41", Ulid.generate(1469918176385L).take(10))
    }

    @Test
    fun isTwentySixValidCharacters() {
        val id = Ulid.generate()
        assertEquals(26, id.length)
        assertTrue(Ulid.isValid(id))
    }

    @Test
    fun laterIdsSortAfterEarlierOnes() {
        assertTrue(Ulid.generate(1_000L) < Ulid.generate(2_000L))
    }

    @Test
    fun twoIdsInTheSameMillisecondDiffer() {
        val random = Random(42)
        assertNotEquals(Ulid.generate(5_000L, random), Ulid.generate(5_000L, random))
    }
}
