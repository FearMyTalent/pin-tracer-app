package nl.golfgps.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClubTest {
    @Test fun nearestClub() {
        val bag = listOf(Club("D", 200), Club("7i", 130), Club("PW", 100))
        assertEquals("D", suggestedClub(331, bag)?.name)
        assertEquals("7i", suggestedClub(125, bag)?.name)
        assertEquals("7i", suggestedClub(115, bag)?.name)
        assertEquals("PW", suggestedClub(20, bag)?.name)
        assertNull(suggestedClub(150, emptyList()))
    }

    @Test fun bagHoldsFourteenClubs() {
        var bag = Bag.of((1..18).map { "$it" })
        assertEquals((1..14).map { "$it" }.toSet(), bag.clubs)
        assertTrue(bag.isFull)
        bag = bag.toggle("15")
        assertTrue("15" !in bag.clubs)
        bag = bag.toggle("3").toggle("15")
        assertTrue("15" in bag.clubs && "3" !in bag.clubs && bag.clubs.size == 14)
    }
}
