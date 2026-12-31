package nl.golfgps.phone

import nl.golfgps.core.Course
import nl.golfgps.core.Loop
import nl.golfgps.core.Partner
import nl.golfgps.core.Player
import nl.golfgps.core.Round
import nl.golfgps.core.Score
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.points
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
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

    @Test fun extraColumnsWhenOnOrCounted() {
        val round = Round.start("best-golf", Loop.A, tee = Tee.YELLOW, on = Instant.now()).addStroke()
        assertEquals(emptyList<StrokeKind>(), round.kindColumns(showsPenalties = false, showsPutts = false))
        assertEquals(StrokeKind.entries - StrokeKind.PLAIN, round.kindColumns(showsPenalties = true, showsPutts = true))
        // Uitgezet, maar in deze ronde wel geteld.
        assertEquals(listOf(StrokeKind.PUTT), round.addStroke(StrokeKind.PUTT).kindColumns(showsPenalties = false, showsPutts = false))
    }

    @Test fun totalLineOfTheCard() {
        val course = Course.parse(File("../../App/Resources/courses/best-golf.geojson").readText())
        val kinds = StrokeKind.entries - StrokeKind.PLAIN
        val empty = Round.start("best-golf", Loop.A, tee = Tee.YELLOW, player = Player(handicap = 18.4), on = Instant.now())
        val none = CardTotal(empty, course, hasPoints = true, kinds)
        assertEquals(listOf("–", "–", "–", "", "–"), none.cells)
        assertEquals(listOf("–", "–", "–"), none.kindCells)
        // Par 5 met zes slagen, hole 2 overgeslagen, par 3 met drie. Par telt alleen de gespeelde holes.
        val round = empty.setStrokes(3).addStroke(StrokeKind.PENALTY).addStroke(StrokeKind.PUTT).addStroke(StrokeKind.PUTT).select(3).setStrokes(3)
        val total = CardTotal(round, course, hasPoints = true, kinds)
        assertEquals(listOf("8", "9", "+1", "", "${round.points(course)}"), total.cells)
        assertEquals(listOf("1", "0", "2"), total.kindCells)
        assertEquals("Totaal: par 8, 9 slagen, ten opzichte van par +1, ${pointsText(round.points(course)!!)}, 1 strafslagen, 0 chips, 2 putts", total.label)
        assertEquals(listOf("8", "9", "+1"), CardTotal(round, course, hasPoints = false, emptyList()).cells)
    }
}
