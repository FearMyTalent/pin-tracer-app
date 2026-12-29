package nl.golfgps.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

val resources = File(System.getProperty("resources"))
val courseIds = listOf("best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij")
fun courseText(id: String) = resources.resolve("courses/$id.geojson").readText()
fun course(id: String) = Course.parse(courseText(id))

class CourseTest {
    private val course = course("best-golf")

    /** Plat vlak in meters, los van de code in core. */
    private fun meters(c: Coordinate) = (c.lon - 5.4) * 111_320 * cos(51.49 * PI / 180) to (c.lat - 51.49) * 111_195

    private fun areaAndCenter(ring: List<Coordinate>): Triple<Double, Double, Double> {
        val p = ring.map(::meters)
        var a = 0.0
        var x = 0.0
        var y = 0.0
        for (i in p.indices) {
            val q = p[(i + 1) % p.size]
            val c = p[i].first * q.second - q.first * p[i].second
            a += c; x += (p[i].first + q.first) * c; y += (p[i].second + q.second) * c
        }
        return Triple(abs(a / 2), x / (3 * a), y / (3 * a))
    }

    @Test fun bestGolfHasFiveTeeColours() = assertEquals(5, Tee.entries.size)

    @Test fun everyGreenHasASlope() {
        // Hole 2 van De Loonsche Duynen is aangelegd na de hoogtemeting, zie NEWER in tools/fetch_slopes.py.
        for (id in courseIds) for (hole in 1..18) if (id != "loonsche-duynen" || hole != 2) {
            assertTrue(resources.resolve("slopes/$id-$hole.webp").exists(), "$id-$hole")
        }
    }

    @Test fun scorecard() {
        assertEquals((1..18).toList(), course.holes.map { it.number })
        assertEquals(37, course.holes.take(9).sumOf { it.par })
        assertEquals(35, course.holes.takeLast(9).sumOf { it.par })
        assertEquals((1..18).toList(), course.holes.map { it.strokeIndex }.sorted())
        assertEquals(4, course.holes[17].par)
        assertEquals(5817, course.holes.sumOf { it.lengths[Tee.YELLOW] ?: 0 })
        assertEquals(5351, course.holes.sumOf { it.lengths[Tee.BLUE] ?: 0 })
        assertEquals(322, course.holes[14].lengths[Tee.BLUE])
    }

    private class Card(val id: String, val yellow: Int, val par: Int, val tees: Int)

    /** Totaal vanaf geel, par en aantal teekleuren volgens de scorekaart. */
    @Test fun everyCourse() {
        for (card in listOf(
            Card("best-golf", 5817, 72, 5), Card("the-duke", 5466, 72, 5), Card("haverleij", 5672, 72, 5),
            Card("loonsche-duynen", 5931, 72, 5), Card("bonte-bij", 2170, 54, 2),
        )) {
            val course = course(card.id)
            assertEquals(card.id, course.id)
            assertEquals(card.yellow, course.holes.sumOf { it.lengths[Tee.YELLOW] ?: 0 })
            assertEquals(card.par, course.holes.sumOf { it.par })
            assertEquals((1..18).toList(), course.holes.map { it.strokeIndex }.sorted())
            assertEquals(card.tees, course.tees.size)
            assertEquals(card.id == "bonte-bij", course.isPlayedTwice)
            assertEquals(course.hazards.size, course.hazards.map { it.outline }.toSet().size)
            // Een hole die in de kaartgegevens andersom is getekend, krijgt de green van een andere hole.
            assertEquals(if (course.isPlayedTwice) 9 else 18, course.holes.map { it.green }.toSet().size)
            for (hole in course.holes) {
                val label = "${card.id} hole ${hole.number}"
                assertEquals(card.tees, hole.tees.size, label)
                assertTrue(hole.green.first() != hole.green.last(), label)
                // Vanaf elke tee en elk punt van de speellijn moet het scherm bruikbare getallen krijgen.
                for (place in hole.tees.values + hole.line) {
                    val d = greenDistances(place, hole.green)
                    val front = d.front
                    val back = d.back
                    if (front != null && back != null) assertTrue(d.middle in front..back, label)
                    assertTrue(playDirection(place, hole).isFinite(), label)
                    assertTrue(hazardsAhead(place, hole).all { 0 <= it.near && it.near <= it.far }, label)
                    for (mark in distanceMarks(place, hole) + listOf(30, 250).map { distanceMark(it, place, hole) }) {
                        assertTrue(mark.arc.all { abs(distance(place, it) - mark.meters) < 1 }, label)
                    }
                }
                val (area, x, y) = areaAndCenter(hole.green)
                assertTrue(area in 150.0..1200.0, label)
                for ((tee, position) in hole.tees) {
                    val p = meters(position)
                    assertTrue(hypot(p.first - x, p.second - y) <= hole.lengths.getValue(tee) + 25, "$label $tee")
                }
            }
        }
    }

    @Test fun blueTeeOfHole15() {
        val hole = course.holes[14]
        val d = greenDistances(hole.tees.getValue(Tee.BLUE), hole.green)
        assertTrue(d.middle in 317..327)
        assertTrue(d.front!! < d.middle && d.middle < d.back!!)
    }

    @Test fun missingShapeIsAnError() {
        val json = Json.parseToJsonElement(courseText("best-golf")).jsonObject
        for (kind in listOf("green", "hole")) {
            val features = json.getValue("features").jsonArray
            val missing = features.first { it.jsonObject.getValue("properties").jsonObject.getValue("kind").jsonPrimitive.content == kind }
            val broken = JsonObject(json + ("features" to JsonArray(features - missing)))
            assertFailsWith<CourseError> { Course.parse(broken.toString()) }
        }
    }
}
