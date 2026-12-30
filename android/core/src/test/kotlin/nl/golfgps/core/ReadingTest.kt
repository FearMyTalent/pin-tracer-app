package nl.golfgps.core

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingTest {
    private val now = Instant.ofEpochSecond(1_798_455_600)
    private val course = course("best-golf")
    private val tee = course.holes[0].tees.getValue(Tee.YELLOW)

    private fun read(accuracy: Double, age: Long = 0, at: Coordinate = tee) =
        reading(Fix(at, accuracy, now.minusSeconds(age)), now, course)

    /** Punt ten noorden van de noordelijkste speellijn, dus de afstand tot de baan is precies `meters`. */
    private fun north(meters: Int): Coordinate {
        val top = course.holes.flatMap { it.line }.maxBy { it.lat }
        return Coordinate(top.lat + meters / 111_257.6, top.lon)
    }

    @Test fun accuracyLimits() {
        assertEquals(Reading.Good(tee), read(5.0))
        assertEquals(Reading.Approximate(tee, 6), read(5.1))
        assertEquals(Reading.Approximate(tee, 10), read(10.0))
        assertEquals(Reading.Poor(tee, 11), read(10.1))
    }

    @Test fun missingInvalidOrOldFix() {
        assertEquals(Reading.Searching(null), reading(null, now, course))
        assertEquals(Reading.Searching(null), read(-1.0))
        assertEquals(Reading.Good(tee), read(5.0, age = 30))
        assertEquals(Reading.Searching(tee), read(5.0, age = 31))
    }

    @Test fun farFromTheCourse() {
        assertEquals(Reading.Good(north(900)), read(5.0, at = north(900)))
        assertEquals(Reading.Away, read(5.0, at = north(1100)))
        assertEquals(Reading.Away, read(5.0, age = 600, at = north(1100)))
        assertEquals(Reading.Searching(null), read(5.0, age = 601, at = north(1100)))
        assertEquals(Reading.Poor(north(1100), 3000), read(3000.0, at = north(1100)))
    }

    @Test fun measuring() {
        val hole = course.holes[14]
        val blue = hole.tees.getValue(Tee.BLUE)
        val red = hole.tees.getValue(Tee.RED)
        val green = centroid(hole.green)
        assertNull(measure(Reading.Searching(blue), blue, green))
        // Nog nooit een plek gehad: dan vanaf de tee.
        assertEquals(measure(Reading.Away, blue, green), measure(Reading.Searching(null), blue, green))
        assertEquals(measure(Reading.Away, red, green), measure(Reading.Good(red), blue, green))
        assertTrue(measure(Reading.Away, blue, green)!! in 317..327)
    }

    /** Een andere tee geeft thuis andere afstanden tot dezelfde hindernissen. */
    @Test fun hazardsDependOnTheTee() {
        val hole = course.holes[0]
        val white = Reading.Away.origin(hole.tees.getValue(Tee.WHITE))!!
        val orange = Reading.Away.origin(hole.tees.getValue(Tee.ORANGE))!!
        assertNotEquals(hazardsAhead(white, hole), hazardsAhead(orange, hole))
    }
}
