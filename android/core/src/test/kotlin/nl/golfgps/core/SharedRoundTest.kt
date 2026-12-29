package nl.golfgps.core

import kotlinx.serialization.json.Json
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse

class SharedRoundTest {
    private val start = SharedRound(Round.start("best-golf", Loop.A, tee = Tee.YELLOW, partners = listOf(Partner("Jan")), on = Instant.ofEpochSecond(1_798_455_600)))
    private fun SharedRound.play(now: Long, hole: Int, change: (Round) -> Round) = updated(change(round.select(hole)), now)

    @Test fun strokesOnDifferentHolesAllCount() {
        val phone = start.play(10, 1) { it.setStrokes(5) }
        val watch = start.play(20, 2) { it.addStroke().addStroke(StrokeKind.PUTT) }
        for (both in listOf(phone.merged(watch), watch.merged(phone))) {
            assertEquals(mapOf(1 to 5, 2 to 2), both.round.strokes)
            assertEquals(1, both.round.count(StrokeKind.PUTT, onHole = 2))
        }
        // Wisselen van hole op de een zet de ander niet om.
        assertEquals(1, phone.merged(watch).round.hole)
        assertEquals(2, watch.merged(phone).round.hole)
    }

    @Test fun theLastChangeOfAHoleWins() {
        val phone = start.play(10, 3) { it.setStrokes(4) }.play(40, 3) { it.setStrokes(6) }
        val watch = start.play(30, 3) { it.setStrokes(5) }
        assertEquals(6, phone.merged(watch).round.strokes[3])
        assertEquals(6, watch.merged(phone).round.strokes[3])
        // Ook als de laatste wijziging de slagen juist weghaalt.
        val cleared = watch.play(50, 3) { it.setStrokes(0) }
        assertEquals(emptyMap(), phone.merged(cleared).round.strokes)
        assertEquals(emptyMap(), cleared.merged(phone).round.strokes)
    }

    @Test fun mergingTwiceChangesNothing() {
        val phone = start.play(10, 1) { it.setStrokes(4) }
        val watch = start.play(10, 1) { it.setStrokes(5) }
        val both = phone.merged(watch)
        assertEquals(both, both.merged(watch))
        // Precies tegelijk: beide apparaten kiezen hetzelfde.
        assertEquals(both.round.strokes, watch.merged(phone).round.strokes)
    }

    @Test fun onlyYourOwnStrokesGetATime() {
        assertEquals(emptyMap(), start.updated(start.round.addStroke(seat = 1).forward(), 10).changed)
        val phone = start.updated(start.round.addStroke(seat = 1), 10)
        assertEquals(mapOf(1 to 1), phone.merged(start.play(20, 2) { it.addStroke() }).round.partners[0].strokes)
    }

    @Test fun endingAndSaving() {
        val finished = start.copy(end = SharedRound.End.FINISHED)
        assertEquals(SharedRound.End.FINISHED, start.merged(finished).end)
        val played = finished.play(10, 1) { it.addStroke(StrokeKind.CHIP) }
        assertEquals(played, Json.decodeFromString(Json.encodeToString(played)))
        val other = SharedRound(start.round.copy(startedOn = Instant.ofEpochSecond(1)))
        assertFalse(start.isSameRound(other))
        assertFails { start.merged(other) }
    }

    @Test fun thePhoneLeadsForTeeAndPartners() {
        val phone = SharedRound(start.round.copy(tee = Tee.BLUE, player = Player(handicap = 18.4))).play(10, 1) { it.addStroke(seat = 1) }
        val watch = SharedRound(start.round.copy(partners = emptyList())).play(20, 2) { it.addStroke() }
        for (both in listOf(phone.merged(watch), watch.merged(phone, otherLeads = true))) {
            assertEquals(Tee.BLUE, both.round.tee)
            assertEquals(18.4, both.round.player?.handicap)
            assertEquals(mapOf(1 to 1), both.round.partners[0].strokes)
            assertEquals(mapOf(2 to 1), both.round.strokes)
        }
    }

    @Test fun oneRoundIsRunning() {
        fun later(hours: Long) = SharedRound(Round.start("the-duke", Loop.A, tee = Tee.YELLOW, on = start.round.startedOn.plusSeconds(hours * 3600)))
        val old = start.play(10, 1) { it.addStroke() }
        // Zonder verbinding een nieuwe ronde begonnen op het horloge: de oude op de telefoon is klaar, met zijn slagen.
        val both = mergeRounds(listOf(old), listOf(later(2)))
        assertEquals(listOf(null, SharedRound.End.FINISHED), both.map { it.end })
        assertEquals(mapOf(1 to 1), both[1].round.strokes)
        assertEquals(both, mergeRounds(listOf(later(2)), listOf(old)))
        // Slagen van het horloge die pas na het afsluiten binnenkomen, tellen nog mee.
        val late = mergeRounds(listOf(old.copy(end = SharedRound.End.FINISHED)), listOf(start.play(20, 2) { it.setStrokes(3) }))
        assertEquals(mapOf(1 to 1, 2 to 3), late.single().round.strokes)
        assertEquals(SharedRound.End.FINISHED, late.single().end)
        // Verwijderd op de telefoon: het horloge haalt hem niet terug.
        assertEquals(SharedRound.End.DISCARDED, old.copy(end = SharedRound.End.DISCARDED).merged(old.copy(end = SharedRound.End.FINISHED)).end)
        assertEquals(20, mergeRounds((1L..15).map(::later), (10L..30).map(::later)).size)
    }
}
