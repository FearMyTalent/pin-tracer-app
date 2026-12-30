package nl.golfgps.phone

import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.distance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

class MapCameraTest {
    private val resources = File("../../App/Resources")
    private val courses = resources.resolve("courses").listFiles()!!.map { Course.parse(it.readText()) }
    private val insets = MapInsets(top = 300.0, bottom = 276.0, right = 228.0)
    private fun near(a: MapPoint, b: MapPoint) = assertTrue("$a $b", hypot(a.x - b.x, a.y - b.y) < 0.01)

    @Test fun mapAndBack() {
        val place = Coordinate(51.4912, 5.4095)
        assertTrue(distance(place, place.toMap().toCoordinate()) < 0.001)
        val north = Coordinate(place.lat + 0.001, place.lon)
        assertEquals(distance(place, north), (place.toMap().y - north.toMap().y) / pointsPerMeter(place.lat), 0.5)
    }

    @Test fun everyHoleHasAPhotoUnderIt() {
        val side = WORLD / (1 shl 19)
        for (course in courses) for (hole in course.holes) for (place in hole.line + hole.tees.values) {
            val p = place.toMap()
            assertTrue("${course.id} ${hole.number}", resources.resolve("tiles/19/${(p.x / side).toInt()}/${(p.y / side).toInt()}.jpg").exists())
        }
    }

    @Test fun framesEveryHoleBetweenTheButtons() {
        for (course in courses) for (hole in course.holes) for (tee in hole.tees.values) for (closeUp in listOf(false, true)) {
            val camera = frame(hole, tee, closeUp, 1080.0, 1500.0, insets)
            val label = "${course.id} ${hole.number}"
            for (place in if (closeUp) hole.green else hole.green + tee) {
                val p = camera.toScreen(place.toMap())
                assertTrue(label, p.x in 0.0..1080.0 - insets.right && p.y in insets.top..1500 - insets.bottom)
            }
            // De green ligt boven de tee.
            assertTrue(label, camera.toScreen(hole.green[0].toMap()).y < camera.toScreen(tee.toMap()).y)
        }
    }

    @Test fun aLowMapStillShowsTheHole() {
        val hole = courses[0].holes[0]
        val camera = frame(hole, hole.line[0], false, 1080.0, 800.0, MapInsets(top = 290.0, bottom = 520.0, right = 228.0))
        assertTrue(camera.scale > 0)
        for (place in hole.green + hole.line[0]) assertTrue(camera.toScreen(place.toMap()).y in 290.0..600.0)
    }

    @Test fun startsAtTheTeeWhenThePlayerIsElsewhere() {
        val hole = courses.first { it.id == "best-golf" }.holes[0]
        val tee = hole.tees.values.first()
        assertEquals(tee, frameStart(hole, tee, null))
        assertEquals(tee, frameStart(hole, tee, Coordinate(52.0, 5.0)))
        assertEquals(hole.green[0], frameStart(hole, tee, hole.green[0]))
    }

    @Test fun fingersHoldTheMap() {
        val hole = courses[0].holes[0]
        val camera = frame(hole, hole.line[0], false, 1080.0, 1500.0, insets)
        val edge = MapArea.of(hole.line.map { it.toMap() })
        val from = MapPoint(300.0, 900.0)
        val to = MapPoint(420.0, 700.0)
        near(from, camera.toScreen(camera.toMap(from)))
        val moved = camera.moved(from, to, zoom = 1.7, degrees = 25.0, scales = 0.0001..100.0, area = edge.grown(1e6))
        near(to, moved.toScreen(camera.toMap(from)))
        assertEquals(camera.scale * 1.7, moved.scale, 1e-9)
        // Een grens op het zoomen, en het midden blijft op de baan.
        assertEquals(camera.scale, camera.moved(from, from, 5.0, 0.0, 0.0001..camera.scale, edge).scale, 1e-9)
        val far = camera.moved(from, MapPoint(9e5, 9e5), 1.0, 0.0, 0.0001..100.0, edge).center
        assertTrue(far.x in edge.left..edge.right && far.y in edge.top..edge.bottom)
    }
}
