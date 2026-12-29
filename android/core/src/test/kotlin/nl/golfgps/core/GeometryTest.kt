package nl.golfgps.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val player = Coordinate(51.49, 5.41)

/** Punt op `x` meter oost en `y` meter noord van de speler. Meters per graad volgens WGS84 op 51,49° NB. */
private fun at(x: Int, y: Int) = Coordinate(player.lat + y / 111_257.6, player.lon + x / 69_454.0)

private fun square(x: Int, y: Int, half: Int) =
    listOf(at(x - half, y - half), at(x + half, y - half), at(x + half, y + half), at(x - half, y + half))

private fun hole(par: Int, green: List<Coordinate>, line: List<Coordinate> = emptyList(), hazards: List<Hazard> = emptyList()) =
    Hole(1, par, 1, emptyMap(), line, green, emptyMap(), hazards)

class GeometryTest {
    private val green = square(0, 100, 10)

    @Test fun realMeters() {
        assertEquals(1000.0, distance(player, at(0, 1000)), 0.5)
        assertEquals(1000.0, distance(player, at(1000, 0)), 0.5)
    }

    @Test fun compass() {
        assertEquals(90.0, bearing(player, at(100, 0)), 0.1)
        assertEquals(180.0, bearing(player, at(0, -100)), 0.1)
        assertEquals(270.0, bearing(player, at(-100, 0)), 0.1)
    }

    @Test fun greenFromEverySide() {
        for ((x, y) in listOf(0 to 0, 100 to 100, -100 to 100, 0 to 200)) {
            assertEquals(GreenDistances(90, 100, 110), greenDistances(at(x, y), green))
        }
    }

    @Test fun onTheGreen() = assertEquals(GreenDistances(null, 5, null), greenDistances(at(0, 95), green))

    /** Van opzij kruist de lijn beide armen van de U: vier kruispunten. */
    @Test fun uShapedGreen() {
        val u = listOf(at(-20, 80), at(20, 80), at(20, 120), at(10, 120), at(10, 85), at(-10, 85), at(-10, 120), at(-20, 120))
        assertEquals(GreenDistances(80, 100, 120), greenDistances(at(-100, 97), u))
    }

    @Test fun threeNearestHazardsAhead() {
        fun bunker(y: Int) = Hazard(HazardKind.BUNKER, square(0, y, 5))
        val water = Hazard(HazardKind.WATER, square(0, 100, 5))
        val hole = hole(4, square(0, 300, 10), hazards = listOf(bunker(250), water, bunker(-50), bunker(200), bunker(150)))
        assertEquals(
            listOf(
                HazardDistance(HazardKind.WATER, 95, 105),
                HazardDistance(HazardKind.BUNKER, 145, 155),
                HazardDistance(HazardKind.BUNKER, 195, 205),
            ),
            hazardsAhead(player, hole),
        )
        assertEquals(0, hazardsAhead(at(0, 98), hole).first().near)
    }

    @Test fun asksForTheNextHoleOnlyAtItsTee() {
        val hole = hole(3, square(0, 150, 10))
        assertTrue(isAtGreen(at(0, 150), hole) && isAtGreen(at(0, 132), hole) && !isAtGreen(at(0, 125), hole))
        val tee = at(40, 150)
        assertTrue(isAtNextTee(at(38, 160), tee, hole))
        assertFalse(isAtNextTee(at(70, 150), tee, hole))
        // Nog op de green, terwijl de volgende tee er vlak naast ligt.
        assertFalse(isAtNextTee(at(8, 150), at(25, 150), hole))
    }

    @Test fun adviceAvoidsWaterAndBunkers() {
        fun hole(vararg hazards: Hazard) = hole(3, square(0, 150, 10), hazards = hazards.toList())
        fun check(expected: List<Any?>?, hole: Hole, vararg clubs: Club, from: Int = 0) =
            assertEquals(expected, advice(at(0, from), hole, clubs.toList())?.let { listOf(it.club.name, it.avoided?.name, it.hazard) })
        val driver = Club("D", 200)
        val hybrid = Club("5h", 168)
        val seven = Club("7i", 135)
        val eight = Club("8i", 110)
        val water = Hazard(HazardKind.WATER, square(0, 128, 5))
        val bunker = Hazard(HazardKind.BUNKER, square(0, 128, 5))

        check(listOf("7i", null, null), hole(), driver, hybrid, seven, eight)
        check(listOf("5h", "7i", HazardKind.WATER), hole(water), driver, hybrid, seven, eight)
        check(listOf("8i", "7i", HazardKind.BUNKER), hole(bunker), driver, seven, eight)
        check(listOf("8i", "7i", HazardKind.WATER), hole(bunker, water), seven, eight)
        // Alleen de driver blijft droog, maar die gaat ver over de green heen: dan alleen waarschuwen.
        check(listOf("7i", "7i", HazardKind.WATER), hole(water), driver, seven)
        // Landt op de green, vlak achter de bunker.
        check(listOf("6i", null, null), hole(bunker), Club("6i", 142))
        // Te dichtbij voor een volle slag.
        check(listOf("8i", null, null), hole(Hazard(HazardKind.BUNKER, square(0, 170, 5))), eight, from = 60)
        check(null, hole(water), seven, from = 150)
        assertNull(advice(player, hole(water), emptyList()))
        // De vlag achter op de green vraagt een langere club dan het midden.
        assertEquals(hybrid, advice(player, hole(), listOf(hybrid, seven), flag = at(0, 158))?.club)
        assertEquals(seven, advice(player, hole(), listOf(hybrid, seven), wind = null, flag = at(0, 142))?.club)
    }

    @Test fun playsTowardsTheBendFirst() {
        val hole = hole(4, square(150, 200, 10), line = listOf(at(0, 5), at(0, 200), at(150, 200)))
        assertTrue(playDirection(player, hole) < 0.1)
        // Bijna bij de knik, of erlangs: naar de green.
        assertEquals(86.0, playDirection(at(0, 190), hole), 1.0)
        assertEquals(90.0, playDirection(at(50, 200), hole), 0.1)
        // Naast de baan, 42 m van de knik: niet dwars terug naar de knik.
        assertEquals(76.0, playDirection(at(30, 170), hole), 1.0)
    }

    @Test fun marksEveryFiftyMetersUpToTheGreen() {
        fun hole(line: List<Coordinate>, y: Int, x: Int = 0) = hole(4, square(x, y, 10), line)
        val straight = distanceMarks(player, hole(listOf(at(0, -100), at(0, 170)), 170))
        assertEquals(listOf(50, 100, 150), straight.map { it.meters })
        for (mark in straight) {
            assertTrue(mark.arc.all { abs(distance(player, it) - mark.meters) < 0.5 })
            assertTrue(distance(mark.arc[4], at(0, mark.meters)) < 0.5)
        }
        // Voorkant op 159 m: de lijn van 150 zou tegen de green liggen.
        assertEquals(listOf(50, 100), distanceMarks(player, hole(emptyList(), 169)).map { it.meters })
        assertTrue(distanceMarks(player, hole(emptyList(), 40)).isEmpty())

        // Een club die verder gaat dan de green.
        val long = distanceMark(200, player, hole(emptyList(), 100))
        assertTrue(distance(long.arc[4], at(0, 200)) < 0.5)

        // Knik na 120 m naar rechts: de boog van 100 ligt nog recht vooruit, die van 150 om de hoek.
        val bent = distanceMarks(player, hole(listOf(at(0, 0), at(0, 120), at(200, 120)), 120, 200))
        assertTrue(distance(bent[1].arc[4], at(0, 100)) < 0.5)
        assertTrue(distance(bent[2].arc[4], at(90, 120)) < 0.5)
    }
}
