package nl.golfgps.wear

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.HazardKind
import nl.golfgps.core.Hole
import nl.golfgps.core.bearing
import nl.golfgps.core.centroid
import nl.golfgps.core.distance
import nl.golfgps.core.distanceMarks
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Boog over de hole op `meters` van de speler. `label` is `null` als er geen plaats voor is. */
class MapArc(val meters: Int, val points: List<Offset>, val label: Rect?)

/**
 * Waar alles staat op de kaart van de hole, in honderdsten van de schermbreedte. Je speelt van onder naar boven, en van jou tot en
 * met de green past alles in een cirkel op het ronde scherm.
 */
class HoleView(from: Coordinate, private val hole: Hole) {
    private val green = centroid(hole.green)
    private val toGreen = distance(from, green)
    // Een plat vlak in meters rond de speler.
    private val origin = from
    private val east = distance(from, Coordinate(from.lat, from.lon + 0.001)) * 1000
    private val north = distance(from, Coordinate(from.lat + 0.001, from.lon)) * 1000
    // Vlak bij de green draait de kaart anders bij elke stap: dan telt de richting waarin de hole loopt.
    private val up = (if (toGreen > 30) bearing(from, green) else bearing(hole.line[hole.line.size - 2], green)) * PI / 180
    private val route = listOf(from) + hole.line.filter { distance(it, green) < toGreen }
    private val middle: Pair<Double, Double>
    private val scale: Double

    init {
        val points = (route + hole.green).map(::meters)
        fun farthest(x: Double, y: Double) = points.maxBy { hypot(it.first - x, it.second - y) }
        // Ongeveer de kleinste cirkel om alle punten: schuif steeds een kleiner stukje naar het verste punt.
        var x = points.sumOf { it.first } / points.size
        var y = points.sumOf { it.second } / points.size
        for (step in 2..400) farthest(x, y).let {
            x += (it.first - x) / step
            y += (it.second - y) / step
        }
        middle = x to y
        // Dichterbij dan dit wordt de foto wazig.
        scale = RADIUS / max(45.0, farthest(x, y).let { hypot(it.first - x, it.second - y) })
    }

    private fun meters(p: Coordinate) = (p.lon - origin.lon) * east to (p.lat - origin.lat) * north

    fun at(p: Coordinate): Offset {
        val (x, y) = meters(p).let { it.first - middle.first to it.second - middle.second }
        return Offset(
            (CENTER.x + (x * cos(up) - y * sin(up)) * scale).toFloat(),
            (CENTER.y - (x * sin(up) + y * cos(up)) * scale).toFloat(),
        )
    }

    val player = at(from)
    // Alleen van deze hole. Water vrijhouden is belangrijker dan een bunker.
    private val hazards = hole.hazards.map { (if (it.kind == HazardKind.WATER) 4 else 1) to it.outline.map(::at) }
    private val placed = listOf(1, -1).map(::place).minBy { it.second }
    val arcs: List<MapArc> = placed.first
    /** Het vakje met de meters, aan de andere kant dan de getallen bij de bogen. */
    val box: Rect = placed.third

    /** De bogen met hun getal aan deze kant (1 is rechts), hoe slecht dat uitkomt, en het vakje. */
    private fun place(side: Int): Triple<List<MapArc>, Int, Rect> {
        val box = if (side > 0) BOX else BOX.translate(100 - BOX.left - BOX.right, 0f)
        val taken = mutableListOf(box, CLOSE, Rect(player, 4f))
        var cost = 0
        val step = if (50 * scale >= 9) 50 else 100
        val arcs = distanceMarks(origin, hole).filter { it.meters % step == 0 }.map { mark ->
            val ahead = at(mark.arc[mark.arc.size / 2]) - player
            val radius = ahead.getDistance().toDouble()
            val direction = atan2(ahead.y.toDouble(), ahead.x.toDouble())
            // Ook ver weg nog te zien.
            val half = max(20 * scale, 6.0) / radius
            val points = (-6..6).map { part ->
                val angle = direction + half * part / 6
                player + Offset((radius * cos(angle)).toFloat(), (radius * sin(angle)).toFloat())
            }
            val end = if (side > 0) points.last() else points.first()
            val width = if (mark.meters < 100) 9.5f else 12.5f
            val middle = end + Offset(side * (width / 2 + 1), 0f)
            val label = Rect(middle.x - width / 2, middle.y - 4, middle.x + width / 2, middle.y + 4)
            if (isOnScreen(label) && taken.none(label::overlaps)) {
                taken += label
                cost += covered(label)
                MapArc(mark.meters, points, label)
            } else {
                cost += 3
                MapArc(mark.meters, points, null)
            }
        }
        // Het vakje liever niet over de hole zelf.
        val path = route.map(::at).zipWithNext().flatMap { (a, b) -> (0..20).map { a + (b - a) * (it / 20f) } }
        return Triple(arcs, cost + covered(box) + 5 * path.count(box::contains), box)
    }

    /** Hoeveel bunker of water van deze hole er onder dit vakje ligt. */
    private fun covered(rect: Rect): Int = hazards.sumOf { (weight, ring) ->
        weight * (ring.count(rect::contains) + (0..8).count { inside(ring, Offset(rect.left + rect.width * (it % 3) / 2, rect.top + rect.height * (it / 3) / 2)) })
    }

    companion object {
        const val RADIUS = 33.0
        val CENTER = Offset(50f, 47f)
        val CLOSE = Rect(37f, 84f, 63f, 100f)
        private val BOX = Rect(2.5f, 42.5f, 23.5f, 57.5f)

        /** Binnen het ronde scherm. */
        fun isOnScreen(rect: Rect) = listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight)
            .all { (it - Offset(50f, 50f)).getDistance() < 49 }

        private fun inside(ring: List<Offset>, p: Offset) = ring.indices.count {
            val a = ring[it]
            val b = ring[(it + 1) % ring.size]
            (a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x)
        } % 2 == 1
    }
}

/** Naam van de luchtfoto. Een baan van 9 holes die je twee keer loopt, heeft er 9. */
fun Course.photo(hole: Int) = "$id-${if (isPlayedTwice) (hole - 1) % 9 + 1 else hole}"
