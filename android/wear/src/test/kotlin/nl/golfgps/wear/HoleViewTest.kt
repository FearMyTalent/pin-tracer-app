package nl.golfgps.wear

import androidx.compose.ui.geometry.Offset
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.HazardKind
import nl.golfgps.core.Hole
import nl.golfgps.core.Tee
import nl.golfgps.core.centroid
import nl.golfgps.core.distance
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HoleViewTest {
    private val courses = Model.COURSES.map { Course.parse(File(System.getProperty("courses"), "$it.geojson").readText()) }
    private val index = Model.json.decodeFromString<Map<String, List<Double>>>(File("src/main/assets/holes/index.json").readText())

    /** Elke hole van elke baan, vanaf elke tee en op weg naar de green. */
    private fun forAll(check: (name: String, course: Course, hole: Hole, from: Coordinate, view: HoleView) -> Unit) {
        for (course in courses) for (hole in course.holes) {
            val green = centroid(hole.green)
            for ((tee, start) in hole.tees) for (part in listOf(0.0, 0.3, 0.6, 0.9, 1.0)) {
                val from = Coordinate(start.lat + (green.lat - start.lat) * part, start.lon + (green.lon - start.lon) * part)
                check("${course.id} ${hole.number} $tee $part", course, hole, from, HoleView(from, hole))
            }
        }
    }

    @Test fun `van jou tot en met de green past alles, met de green boven`() = forAll { name, _, hole, from, view ->
        val green = centroid(hole.green)
        val ahead = hole.line.filter { distance(it, green) < distance(from, green) }
        for (p in hole.green + ahead + from) {
            assertTrue((view.at(p) - HoleView.CENTER).getDistance() <= 33.01, name)
        }
        if (distance(from, green) > 30) {
            assertEquals(view.player.x, view.at(green).x, 0.1f, name)
            assertTrue(view.at(green).y < view.player.y, name)
        }
    }

    @Test fun `getallen vallen niet over elkaar of over het vakje, en blijven op het scherm`() = forAll { name, _, _, _, view ->
        val labels = view.arcs().mapNotNull { it.label }
        for ((i, label) in labels.withIndex()) {
            assertTrue(HoleView.isOnScreen(label), name)
            assertTrue((labels.drop(i + 1) + view.box + HoleView.CLOSE).none(label::overlaps), name)
        }
        assertTrue(HoleView.isOnScreen(view.box), name)
        // Allemaal aan dezelfde kant, en het vakje aan de andere.
        for (label in labels) if (view.arcs().size > 1) assertTrue(abs(label.center.x - view.box.center.x) > 10, name)
        assertTrue(view.arcs().isEmpty() || labels.isNotEmpty(), name)
    }

    @Test fun `ook ingezoomd vallen getallen nergens overheen`() = forAll { name, _, hole, _, view ->
        for (zoom in listOf(1.5f, 4f)) {
            val labels = view.arcs(Camera().moved(zoom, view.at(centroid(hole.green)))).mapNotNull { it.label }
            for ((i, label) in labels.withIndex()) {
                assertTrue(HoleView.isOnScreen(label), name)
                assertTrue((labels.drop(i + 1) + view.box + HoleView.CLOSE).none(label::overlaps), name)
            }
        }
    }

    @Test fun `ingezoomd houden de lijnen in beeld hun getal`() {
        val hole = courses.first { it.id == "best-golf" }.holes[3]
        val view = HoleView(hole.tees.getValue(Tee.YELLOW), hole)
        val seen = view.arcs(Camera().moved(2.5f, Offset(50f, 40f))).filter { it.label != null }.map { it.meters }
        assertEquals(listOf(150, 200, 250), seen)
    }

    @Test fun `zoomen houdt de plek onder je vinger vast en schuiven stopt bij de rand`() {
        val finger = Offset(60f, 30f)
        val near = Camera().moved(2f, finger)
        assertEquals(0f, (near.at(finger) - finger).getDistance(), 0.01f)
        assertEquals(Offset(10f, -5f), near.moved(1f, by = Offset(10f, -5f)).at(finger) - near.at(finger))
        assertEquals(4f, near.moved(9f).zoom)
        assertEquals(Camera(), near.moved(0.1f))
        // De rand van de hele kaart komt nooit voorbij de rand van het scherm.
        val edge = Camera().moved(2f).moved(1f, by = Offset(900f, 0f))
        assertEquals(0f, edge.at(Offset(0f, 50f)).x, 0.01f)
    }

    @Test fun `ingezoomd blijft de kaart liggen terwijl je loopt`() {
        val hole = courses.first { it.id == "best-golf" }.holes[3]
        val start = hole.tees.getValue(Tee.YELLOW)
        val green = centroid(hole.green)
        val later = Coordinate((start.lat + green.lat) / 2, (start.lon + green.lon) / 2)
        val before = HoleView(start, hole)
        val walked = HoleView(later, hole, start)
        assertEquals(before.at(green), walked.at(green))
        assertEquals(before.at(later), walked.player)
    }

    @Test fun `op Best Golf 4 vanaf geel blijft de vijver vrij`() {
        val hole = courses.first { it.id == "best-golf" }.holes[3]
        val view = HoleView(hole.tees.getValue(Tee.YELLOW), hole)
        val labels = view.arcs().map { assertNotNull(it.label, "${it.meters}") }
        assertEquals(listOf(50, 100, 150, 200, 250, 300), view.arcs().map { it.meters })
        assertTrue(labels.all { it.center.x < 50 } && view.box.center.x > 50)
        val ponds = hole.hazards.filter { it.kind == HazardKind.WATER }
        assertTrue(ponds.isNotEmpty())
        for (pond in ponds) {
            // Rand van de vijver, met tussenpunten.
            val edge = pond.outline.map(view::at).let { ring -> ring.zip(ring.drop(1) + ring.take(1)) }
                .flatMap { (a, b) -> (0..10).map { a + (b - a) * (it / 10f) } }
            for (label in labels) assertTrue(edge.none(label::contains), "$label")
        }
    }

    @Test fun `de luchtfoto vult het hele ronde scherm`() = forAll { name, course, hole, _, view ->
        val (south, west, north, east) = index.getValue(course.photo(hole.number))
        val corners = listOf(Coordinate(north, west), Coordinate(north, east), Coordinate(south, east), Coordinate(south, west)).map(view::at)
        for ((a, b) in corners.zip(corners.drop(1) + corners.take(1))) {
            val side = b - a
            val toCenter = Offset(50f, 50f) - a
            assertTrue((side.x * toCenter.y - side.y * toCenter.x) / side.getDistance() >= 50, name)
        }
    }

    @Test fun `er is voor elke hole precies een foto`() {
        val wanted = courses.flatMap { course -> course.holes.map { course.photo(it.number) } }.toSet()
        assertEquals(wanted, index.keys)
        for (name in wanted) assertTrue(File("src/main/assets/holes/$name.webp").length() > 10_000, name)
    }
}
