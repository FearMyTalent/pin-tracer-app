package nl.golfgps.phone

import nl.golfgps.core.Loop
import nl.golfgps.core.Partner
import nl.golfgps.core.Round
import nl.golfgps.core.Score
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class TextsTest {
    @Test fun handicapWithCommaOrPoint() {
        assertEquals(18.4, readHandicap("18,4")!!, 0.0)
        assertEquals(18.4, readHandicap(" 18.4 ")!!, 0.0)
        assertEquals(0.0, readHandicap("0")!!, 0.0)
        for (wrong in listOf("", "184", "-1", "54,1", "NaN", "a")) assertNull(wrong, readHandicap(wrong))
        assertEquals("18,4", handicapText(18.4))
    }

    @Test fun scoreAgainstPar() {
        assertEquals(listOf("par", "+4", "-1"), listOf(Score(4, 4), Score(8, 4), Score(3, 4)).map { it.toParText })
        assertEquals(listOf("0 punten", "1 punt", "2 punten"), (0..2).map(::pointsText))
    }

    @Test fun totalsPerPlayer() {
        val round = Round.start("best-golf", Loop.A, tee = Tee.YELLOW, partners = listOf(Partner("Jan")), on = Instant.now())
            .addStroke().addStroke(StrokeKind.PUTT, seat = 1)
        assertEquals(listOf("Ik", "Jan"), round.names)
        assertEquals(listOf("Putts" to listOf("0", "1")), kindTotals(round.seats).map { it.title to it.values })
        assertEquals(listOf(Loop.A), round.loops())
        assertEquals(listOf(Loop.A, Loop.B), round.select(10).loops(withCurrent = true))
        assertEquals(emptyList<Loop>(), round.removeStroke().removeStroke(1).loops())
    }
}
