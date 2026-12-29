package nl.golfgps.core

import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoundTest {
    private val noon = Instant.ofEpochSecond(1_798_455_600) // 28 december 2026, 12:00 in Nederland

    private fun start(loop: Loop = Loop.A, isFull: Boolean = false, tee: Tee = Tee.YELLOW, partners: List<Partner> = emptyList()) =
        Round.start("best-golf", loop, isFull, tee, partners = partners, on = noon)

    private fun Round.times(count: Int, change: Round.() -> Round) = (1..count).fold(this) { round, _ -> round.change() }
    private fun Round.saved() = Json.decodeFromString<Round>(Json.encodeToString(this))

    @Test fun loopsStartAndEnd() {
        var a = start()
        var b = start(Loop.B, tee = Tee.BLUE)
        assertTrue(a.hole == 1 && !a.canGoBack && a.canGoForward)
        assertTrue(b.hole == 10 && !b.canGoBack && b.canGoForward)
        b = b.back()
        assertEquals(10, b.hole)
        a = a.times(20) { forward() }
        b = b.times(20) { forward() }
        assertTrue(a.hole == 9 && a.canGoBack && !a.canGoForward)
        assertTrue(b.hole == 18 && b.canGoBack && !b.canGoForward)
        a = a.continueWithOtherLoop()
        b = b.continueWithOtherLoop()
        assertTrue(a.hole == 10 && a.loop == Loop.B)
        assertTrue(b.hole == 1 && b.loop == Loop.A)
    }

    @Test fun fullRoundRunsFromOneToEighteen() {
        var round = start(isFull = true).times(9) { forward() }
        assertTrue(round.hole == 10 && round.canGoBack)
        round = round.times(20) { forward() }
        assertTrue(round.hole == 18 && !round.canGoForward)
        round = round.times(20) { back() }
        assertTrue(round.hole == 1 && !round.canGoBack)
    }

    @Test fun fullRoundCanStartOnTheBackNine() {
        var round = start(Loop.B, isFull = true)
        assertTrue(round.hole == 10 && !round.canGoBack)
        val played = mutableListOf(round.hole)
        while (round.canGoForward) {
            round = round.forward()
            played += round.hole
        }
        assertEquals((10..18) + (1..9), played)
        // Ook na opslaan loopt de volgorde door over hole 18 en 1 heen.
        round = round.saved().times(9) { back() }
        assertEquals(18, round.hole)
        assertEquals(10, round.times(20) { back() }.hole)
    }

    /** Een 18-holesronde van voor de keuze van de eerste helft begon altijd op hole 1. */
    @Test fun readsFullRoundsSavedBeforeTheChoice() {
        val old = """{"hole":18,"startedOn":820148400,"tee":"yellow","strokes":{},"full":true,"courseID":"the-duke"}"""
        val round = Json.decodeFromString<Round>(old)
        assertEquals(noon, round.startedOn)
        assertTrue(round.holes == (1..18).toList() && !round.canGoForward)
    }

    /** Rondes van de eerste versie op de iPhone moeten leesbaar blijven. */
    @Test fun readsRoundsSavedBeforeFullRounds() {
        val round = Json.decodeFromString<Round>("""{"hole":10,"startedOn":820148400,"tee":"yellow","strokes":{"10":6}}""")
        assertNull(round.player)
        assertTrue(!round.isFull && round.strokes == mapOf(10 to 6) && round.holes == (10..18).toList() && round.course == "best-golf")
    }

    @Test fun selectingAHoleChangesTheLoop() {
        val round = start().select(12)
        assertTrue(round.hole == 12 && round.loop == Loop.B)
        assertEquals(12, round.select(19).hole)
    }

    @Test fun onlyCurrentOnTheSameDutchDay() {
        val zone = ZoneId.of("Europe/Amsterdam")
        assertTrue(start().isCurrent(noon.plusSeconds(42_840), zone)) // 11,9 uur
        assertFalse(start().isCurrent(noon.plusSeconds(43_560), zone)) // 12,1 uur
    }

    @Test fun survivesSaving() {
        val round = Round.start("the-duke", Loop.B, tee = Tee.BLUE, on = noon.plusNanos(123_456_789)).forward().addStroke()
        assertEquals(round, round.saved())
        assertEquals("the-duke", round.course)
    }

    @Test fun strokesAndScore() {
        val course = course("best-golf")
        var round = start().removeStroke()
        assertEquals(Score(0, 0), round.score(course))
        round = round.times(7) { addStroke() }.removeStroke()
        round = round.select(3).times(2) { addStroke() } // hole 2 overgeslagen: telt niet mee
        assertEquals(mapOf(1 to 6, 3 to 2), round.strokes)
        assertEquals(Score(8, 8), round.score(course)) // par 5 en par 3
        round = round.times(2) { removeStroke() }
        assertEquals(mapOf(1 to 6), round.strokes)
        assertEquals(Score(6, 5), round.score(course))
        assertEquals(1, round.score(course).toPar)
    }

    @Test fun partnersCountForThemselves() {
        val course = course("best-golf")
        val jan = Player(handicap = 18.4)
        var round = start(partners = listOf(Partner("Jan", Tee.BLUE, jan), Partner("Eva", Tee.RED, Player(Gender.WOMEN))))
        round = round.times(5) { addStroke(seat = 1) }
        assertTrue(round.strokes.isEmpty() && round.playedHoles == setOf(1))
        round = round.removeStroke(2).addStroke(seat = 2).removeStroke(2).setStrokes(4).setStrokes(6, 2)
        assertTrue(round.strokes == mapOf(1 to 4) && round.roundOf(1).strokes == mapOf(1 to 5) && round.roundOf(2).strokes == mapOf(1 to 6))
        round = round.setStrokes(0).setStrokes(0, 2).forward().times(3) { addStroke() }
        assertEquals(round, round.saved())
        round = round.saved()

        assertTrue(round.playedHoles == setOf(1, 2) && round.partners.map { it.name } == listOf("Jan", "Eva"))
        assertTrue(round.roundOf(0).strokes == mapOf(2 to 3) && round.roundOf(0).points(course) == null)
        assertTrue(round.roundOf(1).strokes == mapOf(1 to 5) && round.roundOf(1).tee == Tee.BLUE)
        // Zelfde punten als wanneer Jan zelf met de app speelt.
        val own = Round.start("best-golf", Loop.A, tee = Tee.BLUE, player = jan, on = noon).times(5) { addStroke() }
        assertNotNull(own.points(course))
        assertEquals(own.points(course), round.roundOf(1).points(course))
        assertTrue(round.roundOf(2).strokes.isEmpty() && round.roundOf(2).points(course) == null)
        assertTrue(round.roundOf(1).partners.isEmpty())
    }

    @Test fun penaltiesChipsAndPutts() {
        fun Round.kinds() = listOf(StrokeKind.PENALTY, StrokeKind.CHIP, StrokeKind.PUTT).map { count(it) }
        var round = start(partners = listOf(Partner("Jan"))).addStroke().addStroke(StrokeKind.PENALTY).addStroke()
        for (kind in listOf(StrokeKind.CHIP, StrokeKind.PUTT, StrokeKind.PUTT)) round = round.addStroke(kind)
        assertEquals(mapOf(1 to 6), round.strokes)
        assertEquals(listOf(1, 1, 2), round.kinds())
        // Min haalt de laatste weg: eerst de putts, dan de chip, en daarna een gewone slag.
        round = round.times(3) { removeStroke() }
        assertEquals(mapOf(1 to 3), round.strokes)
        assertEquals(listOf(1, 0, 0), round.kinds())
        round = round.removeStroke()
        assertTrue(round.strokes == mapOf(1 to 2) && round.count(StrokeKind.PENALTY) == 1)
        round = round.setStrokes(1)
        assertEquals(0, round.count(StrokeKind.PENALTY))
        round = round.addStroke()
        assertTrue(round.strokes == mapOf(1 to 2) && round.count(StrokeKind.PENALTY) == 0)

        round = round.forward().addStroke(StrokeKind.PUTT).addStroke(StrokeKind.PENALTY, seat = 1).saved()
        assertEquals(listOf(1, 0, 1), listOf(null, 1, 2).map { round.count(StrokeKind.PUTT, it) })
        assertTrue(round.roundOf(1).strokes == mapOf(2 to 1) && round.roundOf(1).count(StrokeKind.PENALTY) == 1 && round.count(StrokeKind.PENALTY) == 0)
        round = round.times(2) { removeStroke(1) }
        assertTrue(round.roundOf(1).strokes.isEmpty() && round.roundOf(1).count(StrokeKind.PENALTY) == 0)
    }

    @Test fun nextHoleFollowsThePlayingOrder() {
        val round = start(Loop.B, isFull = true)
        assertEquals(11, round.nextHole)
        assertEquals(1, round.select(18).nextHole)
        assertNull(round.select(9).nextHole)
    }
}
