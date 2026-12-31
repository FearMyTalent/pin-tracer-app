package nl.golfgps.core

import nl.golfgps.core.Advice.Place
import nl.golfgps.core.Advice.Reason
import nl.golfgps.core.Advice.Trouble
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

    @Test fun adviceLooksFurtherThanTheMeters() {
        fun hole(vararg hazards: Hazard, at: Int = 150, half: Int = 10) = hole(3, square(0, at, half), hazards = hazards.toList())
        fun water(y: Int, half: Int = 5) = Hazard(HazardKind.WATER, square(0, y, half))
        val driver = Club("D", 200)
        val hybrid = Club("5h", 168)
        val seven = Club("7i", 135)
        val eight = Club("8i", 110)
        val bag = listOf(driver, Club("3w", 180), hybrid, Club("6i", 150), seven, eight, Club("PW", 95), Club("GW", 80), Club("SW", 60))
        fun check(
            hole: Hole, clubs: List<Club>, byMeters: String, club: String, reason: Reason? = null, risk: Trouble? = null,
            to: Int? = null, isOnTee: Boolean = false,
        ) {
            val result = advice(player, hole, clubs, target = to?.let { at(0, it) }, isOnTee = isOnTee)
            assertEquals(listOf(byMeters, club, reason, risk), result?.let { listOf(it.byMeters.name, it.club.name, it.reason, it.risk) })
        }
        val old = listOf(driver, hybrid, seven, eight)
        check(hole(), old, "7i", "7i")
        // Water voor de green: de langere club.
        check(hole(water(128)), old, "7i", "5h", Reason.Danger(Trouble.WATER, Place.Front))
        // Alleen de driver blijft droog, maar die gaat ver over de green heen: dan alleen waarschuwen.
        check(hole(water(128)), listOf(driver, seven), "7i", "7i", risk = Trouble.WATER)
        // Water achter de green: de kortere.
        val two = listOf(Club("6i", 158), Club("7i", 145))
        check(hole(), two, "7i", "6i", Reason.ReachesGreen)
        check(hole(water(172)), two, "7i", "7i")
        // Naar je eigen punt: liever te kort dan erlangs. Een punt vlakbij telt niet.
        check(hole(), bag, "6i", "PW", Reason.Target(100), to = 100)
        check(hole(), bag, "6i", "8i", Reason.Target(125), to = 125)
        check(hole(), bag, "6i", "6i", Reason.Target(150), to = 150)
        check(hole(water(100)), bag, "6i", "SW", Reason.Target(112), to = 112)
        check(hole(), bag, "6i", "6i", to = 15)
        // Driver alleen vanaf de tee.
        check(hole(at = 210), bag, "D", "D", isOnTee = true)
        check(hole(at = 210), bag, "D", "3w", Reason.TeeOnly)
        check(hole(water(190, 8), at = 300), bag, "D", "6i", Reason.Danger(Trouble.WATER, Place.Ahead(200)), isOnTee = true)
        // In een bunker.
        val bunker = Hazard(HazardKind.BUNKER, square(0, 0, 5))
        check(hole(bunker, at = 20, half = 5), bag, "SW", "SW")
        check(hole(bunker, at = 40, half = 5), bag, "SW", "GW", Reason.InBunker)
        check(hole(bunker, at = 165, half = 5), bag, "5h", "6i", Reason.InBunker)
        // Te dichtbij voor een volle slag.
        check(hole(Hazard(HazardKind.BUNKER, square(0, 60, 5)), at = 30), bag, "SW", "SW")
        assertNull(advice(at(0, 150), hole(), bag))
        assertNull(advice(player, hole(), emptyList()))
        // De vlag achter op de green vraagt een langere club dan het midden.
        assertEquals(hybrid, advice(player, hole(), listOf(hybrid, seven), flag = at(0, 158))?.club)
        assertEquals(seven, advice(player, hole(), listOf(hybrid, seven), flag = at(0, 142))?.club)
    }

    @Test fun caddieKeepsTheDriverInTheBag() {
        fun block(west: Int, east: Int) = listOf(at(west, 100), at(east, 100), at(east, 260), at(west, 260))
        fun check(
            club: String, reason: Reason?, isCaddie: Boolean = true, water: List<Coordinate>? = null, fairway: List<Coordinate>? = null,
            boundary: List<Coordinate> = emptyList(),
        ) {
            val hole = hole(4, square(0, 330, 10), hazards = listOfNotNull(water?.let { Hazard(HazardKind.WATER, it) }))
                .copy(fairways = listOfNotNull(fairway), boundary = boundary)
            val clubs = listOf(Club("D", 200), Club("3w", 180), Club("7i", 135))
            assertEquals(club to reason, advice(player, hole, clubs, isOnTee = true, isCaddie = isCaddie)?.let { it.club.name to it.reason })
        }
        check("D", null)
        // Water of out of bounds langs de baan: de driver waaiert verder uit.
        check("3w", Reason.Danger(Trouble.WATER, Place.Along), water = block(13, 60))
        check("D", null, water = block(35, 60))
        check("3w", Reason.Danger(Trouble.OUT_OF_BOUNDS, Place.Along), boundary = listOf(at(-200, -50), at(13, -50), at(13, 400), at(-200, 400)))
        // Een smalle en een gewone fairway.
        check("3w", Reason.NarrowFairway, fairway = block(-8, 8))
        check("D", null, fairway = block(-15, 15))
        // Zonder caddie telt alleen de afstand.
        check("D", null, isCaddie = false, water = block(13, 60))
    }

    @Test fun driverOnlyFromTheTee() {
        assertTrue(isOnTee(at(0, 40), player, 0) && !isOnTee(at(0, 60), player, 0))
        // Een getopte bal, en opnieuw vanaf de tee.
        assertTrue(!isOnTee(at(0, 40), player, 1) && isOnTee(at(0, 5), player, 2))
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
