package nl.golfgps.core

import kotlinx.serialization.json.Json
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StablefordTest {
    private class Row(val id: String, val gender: Gender, val handicap: Double, val tee: Tee, val loop: Loop?, val expected: Int)

    /** Overgenomen uit de handicaptabellen van de clubs, vooral rond de grenzen van een regel. */
    private val table = listOf(
        Row("best-golf", Gender.MEN, 18.4, Tee.YELLOW, null, 23), Row("best-golf", Gender.MEN, 18.3, Tee.YELLOW, null, 22),
        Row("best-golf", Gender.MEN, 18.4, Tee.YELLOW, Loop.A, 11), Row("best-golf", Gender.MEN, 53.9, Tee.WHITE, Loop.B, 36),
        Row("the-duke", Gender.WOMEN, 24.0, Tee.BLUE, Loop.B, 16), Row("haverleij", Gender.WOMEN, 0.5, Tee.BLUE, null, 3),
        Row("haverleij", Gender.WOMEN, 0.4, Tee.BLUE, null, 2), Row("loonsche-duynen", Gender.MEN, 54.0, Tee.WHITE, null, 65),
        Row("loonsche-duynen", Gender.MEN, 36.0, Tee.RED, Loop.B, 16), Row("bonte-bij", Gender.MEN, 2.2, Tee.YELLOW, Loop.A, 0),
        Row("bonte-bij", Gender.MEN, 2.1, Tee.YELLOW, Loop.A, -1), Row("bonte-bij", Gender.WOMEN, 54.0, Tee.YELLOW, null, 39),
    )

    private fun start(id: String, loop: Loop, isFull: Boolean, tee: Tee, handicap: Double) =
        Round.start(id, loop, isFull, tee, Player(handicap = handicap), on = Instant.now())

    @Test fun courseHandicap() {
        for (row in table) assertEquals(
            row.expected, course(row.id).courseHandicap(Player(row.gender, row.handicap), row.tee, row.loop), "${row.id} ${row.handicap}",
        )
    }

    @Test fun noCourseHandicapWithoutTable() {
        assertNull(course("bonte-bij").courseHandicap(Player(handicap = 20.0), Tee.RED, null))
        assertNull(course("best-golf").courseHandicap(Player(Gender.WOMEN, 20.0), Tee.WHITE, null))
        assertNull(course("best-golf").courseHandicap(Player(), Tee.YELLOW, null))
    }

    /** Alle extra slagen samen zijn de baanhandicap, en de moeilijkste holes krijgen er het eerst een. */
    @Test fun extraStrokesAddUp() {
        for (id in courseIds) {
            val course = course(id)
            for (tee in course.tees) for (handicap in listOf(0.0, 4.5, 18.4, 36.0, 54.0)) {
                for ((loop, isFull) in listOf(Loop.A to false, Loop.B to false, Loop.A to true)) {
                    val round = start(id, loop, isFull, tee, handicap)
                    val holes = course.holes.filter { it.number in round.holes }.sortedBy { it.strokeIndex }
                    val extra = holes.mapNotNull { round.extraStrokes(it, course) }
                    val total = round.courseHandicap(round.hole, course)
                    if (total == null) {
                        assertTrue(extra.isEmpty())
                        continue
                    }
                    assertEquals(holes.size, extra.size)
                    assertEquals(total, extra.sum())
                    assertTrue(extra == extra.sortedDescending() && extra.first() - extra.last() <= 1)
                }
            }
        }
    }

    @Test fun points() {
        val course = course("best-golf")
        // Baanhandicap 23: de vijf moeilijkste holes krijgen twee slagen, de rest een.
        var round = start("best-golf", Loop.A, true, Tee.YELLOW, 18.4)
        assertNull(round.points(course))
        val hard = course.holes.first { it.strokeIndex == 5 }
        val easy = course.holes.first { it.strokeIndex == 6 }
        assertTrue(round.extraStrokes(hard, course) == 2 && round.extraStrokes(easy, course) == 1)
        fun play(hole: Hole, count: Int) {
            round = round.select(hole.number)
            while (hole.number in round.strokes) round = round.removeStroke()
            repeat(count) { round = round.addStroke() }
        }
        for ((over, expected) in listOf(-1 to 4, 0 to 3, 1 to 2, 2 to 1, 3 to 0, 6 to 0)) {
            play(easy, easy.par + over)
            assertEquals(expected, round.points(easy, course))
        }
        play(easy, easy.par + 1)
        play(hard, hard.par)
        assertEquals(6, round.points(course))

        // Tot en met versie 1.3 op de iPhone werd de speler niet bij de ronde bewaard.
        round = round.copy(player = null)
        assertTrue(round.points(course) == null && round.extraStrokes(hard, course) == null)
    }

    /** Doorspelen met de andere lus: die heeft een eigen baanhandicap. */
    @Test fun eachLoopHasItsOwnCourseHandicap() {
        val course = course("best-golf")
        val round = start("best-golf", Loop.A, false, Tee.YELLOW, 18.4)
        val player = Player(handicap = 18.4)
        assertEquals(course.courseHandicap(player, Tee.YELLOW, Loop.A), round.courseHandicap(9, course))
        assertEquals(course.courseHandicap(player, Tee.YELLOW, Loop.B), round.courseHandicap(10, course))
        assertEquals(player, Json.decodeFromString<Round>(Json.encodeToString(round)).player)
    }

    /** Tabel van de NGF. De grens hoort bij de langere tee. */
    @Test fun teeForYourHandicap() {
        fun check(gender: Gender, vararg expected: Pair<Double, Tee>) {
            for ((handicap, tee) in expected) assertEquals(tee, Player(gender, handicap).advisedTee(Tee.entries), "$gender $handicap")
        }
        check(
            Gender.MEN, 0.0 to Tee.WHITE, 10.0 to Tee.WHITE, 10.1 to Tee.YELLOW, 28.0 to Tee.YELLOW, 28.1 to Tee.BLUE,
            36.0 to Tee.BLUE, 36.1 to Tee.RED, 54.0 to Tee.RED,
        )
        check(
            Gender.WOMEN, 5.0 to Tee.YELLOW, 5.1 to Tee.BLUE, 15.0 to Tee.BLUE, 15.1 to Tee.RED, 45.0 to Tee.RED, 45.1 to Tee.ORANGE, 54.0 to Tee.ORANGE,
        )
        assertNull(Player().advisedTee(Tee.entries))
        // De Bonte Bij heeft alleen geel en rood: de eerste kortere, en anders de kortste.
        val few = course("bonte-bij").tees
        assertEquals(listOf(Tee.YELLOW, Tee.RED), few)
        assertEquals(Tee.YELLOW, Player(handicap = 5.0).advisedTee(few))
        assertEquals(Tee.RED, Player(handicap = 30.0).advisedTee(few))
        assertEquals(Tee.RED, Player(Gender.WOMEN, 50.0).advisedTee(few))
    }
}
