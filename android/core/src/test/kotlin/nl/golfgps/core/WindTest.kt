package nl.golfgps.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class WindTest {
    @Test fun windCountsAlongTheHole() {
        val west = Wind(speed = 5.0, from = 270.0)
        // Dezelfde wind, vier speelrichtingen.
        for ((direction, side, meters) in listOf(
            Triple(270.0, Wind.Side.AGAINST, 167), Triple(90.0, Wind.Side.BEHIND, 142),
            Triple(0.0, Wind.Side.LEFT, 150), Triple(180.0, Wind.Side.RIGHT, 150),
        )) {
            assertEquals(side, west.side(direction))
            assertEquals(meters, west.plays(150, direction))
        }
        // Pijltje op het scherm: omhoog is recht mee, naar rechts is van links.
        assertEquals(0.0, west.turn(90.0))
        assertEquals(90.0, west.turn(0.0))
        // Over het noorden heen.
        assertEquals(Wind.Side.AGAINST, Wind(5.0, 350.0).side(10.0))
        assertEquals(150, Wind(0.0, 0.0).plays(150, 0.0))
        // Bij 5 graden komt de bal minder ver, warmer dan 20 telt niet.
        assertEquals(155, Wind(0.0, 0.0, 5.0).plays(150, 0.0))
        assertEquals(150, Wind(0.0, 0.0, 30.0).plays(150, 0.0))
    }

    @Test fun readsOpenMeteo() {
        val answer = """{"latitude":51.5,"current_units":{"wind_speed_10m":"m/s"},"current":{"time":"2026-12-29T13:15","interval":900,"temperature_2m":3.5,"wind_speed_10m":4.27,"wind_direction_10m":231}}"""
        assertEquals(Wind(4.27, 231.0, 3.5), Wind.fromOpenMeteo(answer))
        assertFails { Wind.fromOpenMeteo("""{"error":true}""") }
    }

    @Test fun adviceTakesALongerClubAgainstTheWind() {
        val start = Coordinate(51.49, 5.41)
        val north = 1 / 111_270.0
        fun at(y: Int, side: Int) = Coordinate(start.lat + y * north, start.lon + side * north)
        val green = listOf(at(140, -15), at(140, 15), at(160, 15), at(160, -15))
        val hole = Hole(1, 3, 1, emptyMap(), emptyList(), green, emptyMap(), emptyList())
        val clubs = listOf(Club("5h", 168), Club("7i", 150), Club("8i", 140))
        fun club(wind: Wind?) = advice(start, hole, clubs, wind)?.club
        assertEquals("7i", club(null)?.name)
        // Met de slagafstand uit de tas, niet de omgerekende.
        assertEquals(clubs[0], club(Wind(5.0, 0.0)))
        assertEquals(clubs[2], club(Wind(5.0, 180.0)))
    }
}
