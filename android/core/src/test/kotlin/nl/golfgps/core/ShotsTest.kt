package nl.golfgps.core

import kotlinx.serialization.json.Json
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShotsTest {
    private val noon = Instant.ofEpochSecond(1_798_455_600)
    private val start = Round.start("best-golf", Loop.A, tee = Tee.YELLOW, partners = listOf(Partner("Jan")), on = noon)

    /** Zoveel meter ten noorden van een vast punt. */
    private fun at(meters: Int) = Coordinate(51.49 + meters / 111_257.6, 5.41).rounded()
    private fun Round.hit(meters: Int?, club: String? = null, kind: StrokeKind = StrokeKind.PLAIN): Round =
        addStroke(kind).let { it.setMark(hole, it.strokes.getValue(hole) - 1, meters?.let { Mark(at(it), club) }) }

    @Test fun distanceFromPlusToPlus() {
        val round = start.hit(0, "D").hit(187, "7i").hit(317, kind = StrokeKind.CHIP).hit(340, kind = StrokeKind.PUTT)
        assertEquals(listOf(Shot(1, 1, "7i", 130), Shot(1, 0, "D", 187)), round.shots())
        assertEquals(round, Json.decodeFromString<Round>(Json.encodeToString(round)))
        // Een tikje van minder dan 20 meter is geen slag.
        assertNull(start.hit(0, "SW").hit(19).shot(1, 0))
        assertEquals(20, start.hit(0, "SW").hit(20).shot(1, 0)?.meters)
    }

    @Test fun aStrokeWithoutPlaceBreaksTheChain() {
        // Strafslag, geen goede gps, of par in een keer.
        for (gap in listOf(start.hit(0, "D").addStroke(StrokeKind.PENALTY), start.hit(0, "D").hit(null), start.hit(0, "D").setStrokes(2))) {
            assertTrue(gap.hit(150, "7i").shots().isEmpty())
            assertEquals(Mark(at(150), "7i"), gap.hit(150, "7i").mark(1, 2))
        }
        // De volgende hole begint opnieuw.
        assertTrue(start.hit(0, "D").forward().hit(200, "7i").shots().isEmpty())
    }

    @Test fun removingStrokes() {
        val round = start.hit(0, "D").hit(187, "7i").hit(317)
        val less = round.removeStroke()
        assertEquals(listOf("D"), less.shots().map { it.club })
        // De plek van een weggehaalde slag komt niet terug.
        assertNull(less.addStroke().mark(1, 2))
        assertTrue(round.setStrokes(0).marks.isEmpty())
        // Een foute slag: zonder club telt hij niet, maar de slag ervoor eindigt er nog wel.
        assertEquals(listOf("D"), round.setMark(1, 1, round.mark(1, 1)?.copy(club = null)).shots().map { it.club })
        assertEquals(round, round.setMark(1, 3, Mark(at(400))))
        assertTrue(round.roundOf(1).shots().isEmpty() && round.addStroke(seat = 1).shots().size == 2)
    }

    @Test fun newestShotFirst() {
        // Begonnen op hole 10: hole 1 komt daarna.
        val round = Round.start("best-golf", Loop.B, isFull = true, tee = Tee.YELLOW, on = noon).select(1).hit(0, "7i").hit(140).select(18).hit(0, "7i").hit(120)
        assertEquals(listOf(140, 120), round.shots().map { it.meters })
    }

    @Test fun medianOfTheLastTwenty() {
        fun of(vararg meters: Int) = meters.map { Shot(1, 0, "7i", it) }
        assertEquals(Measured(4, null), measured(of(130, 131, 132, 133), 130))
        assertEquals(Measured(5, 132), measured(of(150, 130, 131, 132, 133), 130))
        assertEquals(Measured(6, 133), measured(of(150, 130, 131, 132, 133, 140), 130)) // 132,5
        // Missers tellen niet: korter dan de helft van 130.
        assertEquals(Measured(5, 132), measured(of(64, 150, 130, 131, 132, 133), 130))
        assertEquals(6, measured(of(65, 150, 130, 131, 132, 133), 130).count)
        assertEquals(6, measured(of(64, 150, 130, 131, 132, 133), null).count)
        assertEquals(Measured(20, 100), measured(List(20) { Shot(1, 0, "7i", 100) } + List(30) { Shot(1, 0, "7i", 180) }, null))
    }

    @Test fun onlyAGoodPlaceCounts() {
        val course = course("best-golf")
        val tee = course.holes[0].tees.getValue(Tee.YELLOW)
        fun place(accuracy: Double, secondsAfterTap: Long, at: Coordinate = tee) = strokePlace(Fix(at, accuracy, noon.plusSeconds(secondsAfterTap)), noon, course)
        assertEquals(tee.rounded(), place(4.0, 0))
        assertNotNull(place(10.0, -5))
        assertNotNull(place(4.0, 9))
        assertNull(place(4.0, -6))
        assertNull(place(10.1, 0))
        assertNull(place(-1.0, 0))
        assertNull(place(4.0, 0, Coordinate(52.0, 5.0)))
        assertNull(strokePlace(null, noon, course))
        assertTrue(distance(tee, tee.rounded()) < 0.1)
    }

    @Test fun placesTravelWithTheStrokes() {
        val phone = SharedRound(start).updated(start.hit(0, "D"), 10)
        val watch = SharedRound(start).updated(start.hit(0, "D").hit(187, "7i"), 20)
        assertEquals(watch.round.marks, phone.merged(watch).round.marks)
        assertEquals(watch.round.marks, watch.merged(phone).round.marks)
        // Alleen een andere club is ook een wijziging.
        val other = watch.updated(watch.round.setMark(1, 0, Mark(at(0), "3w")), 30)
        assertEquals(30, other.changed[1])
        assertEquals("3w", watch.merged(other).round.mark(1, 0)?.club)
    }

    @Test fun placesLeftOutAreNotErased() {
        val full = SharedRound(start).updated(start.hit(0, "D").hit(187, "7i").hit(317), 10)
        val bare = full.copy(round = full.round.copy(marks = emptyMap()), hasMarks = false)
        assertEquals(full.round.marks, full.merged(bare).round.marks)
        assertEquals(full.round.marks, bare.merged(full).round.marks)
        assertTrue(bare.merged(full).hasMarks)
        // Ook als de ander daarna nog iets wijzigde: de plekken blijven, zo ver als er slagen zijn.
        val shorter = bare.copy(round = bare.round.removeStroke(), changed = mapOf(1 to 20L))
        assertEquals(full.round.marks.getValue(1).take(2), full.merged(shorter).round.marks[1])
        // Wel gewist als de ander de plekken echt weghaalde.
        assertTrue(full.merged(full.updated(full.round.setStrokes(0), 30)).round.marks.isEmpty())
    }

    @Test fun aPacketStaysUnderTheLimit() {
        var round = Round.start("loonsche-duynen", Loop.A, isFull = true, tee = Tee.YELLOW, partners = List(3) { Partner("Een lange naam") }, on = noon)
        for (hole in 1..18) {
            round = round.select(hole)
            for (stroke in 0..9) {
                round = round.hit(stroke * 50, "PW", if (stroke > 6) StrokeKind.PUTT else StrokeKind.PLAIN)
                for (seat in 1..3) round = round.addStroke(StrokeKind.PENALTY, seat)
            }
        }
        val rounds = (0L..19).map { SharedRound(round.copy(startedOn = noon.minusSeconds(it * 86_400)), (1..18).associateWith { 1_798_455_600_000 }, SharedRound.End.FINISHED, hasMarks = true) }
        val bytes = Packet(PhoneData(), rounds).encode()
        assertTrue(bytes.size <= Packet.MAX_BYTES, "${bytes.size}")
        val sent = Packet.decode(bytes).rounds
        assertEquals(rounds.take(3), sent.take(3))
        assertTrue(sent.drop(3).all { !it.hasMarks && it.round.marks.isEmpty() })
        // Niets gaat verloren bij wie alles al had.
        assertEquals(rounds, mergeRounds(rounds, sent))
        // Gewone rondes passen alle twintig.
        val normal = rounds.map { shared -> shared.copy(round = shared.round.copy(partners = emptyList())) }
        assertEquals(20, Packet.decode(Packet(PhoneData(), normal).encode()).rounds.size)
    }
}
