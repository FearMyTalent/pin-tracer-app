package nl.golfgps.phone

import nl.golfgps.core.Coordinate
import nl.golfgps.core.Hole
import nl.golfgps.core.bearing
import nl.golfgps.core.centroid
import nl.golfgps.core.distance
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/** Breedte van de wereld in kaartpunten: op zoomniveau 20 is een punt precies een beeldpunt van een tegel. */
const val WORLD = 268_435_456.0

/** Plek op de platte wereldkaart (Web Mercator), y naar het zuiden. */
data class MapPoint(val x: Double, val y: Double)

fun Coordinate.toMap() = MapPoint((lon + 180) / 360 * WORLD, (1 - asinh(tan(lat * PI / 180)) / PI) / 2 * WORLD)
fun MapPoint.toCoordinate() = Coordinate(atan(sinh(PI * (1 - 2 * y / WORLD))) * 180 / PI, x / WORLD * 360 - 180)

/** Kaartpunten per meter op deze breedtegraad. */
fun pointsPerMeter(lat: Double) = WORLD / (2 * PI * 6_378_137.0 * cos(lat * PI / 180))

/** Beeld van de kaart: `scale` in beeldpunten per kaartpunt, `heading` de kompasrichting die boven ligt. */
data class MapCamera(val center: MapPoint, val scale: Double, val heading: Double, val width: Double, val height: Double) {
    private val sin = sin(heading * PI / 180)
    private val cos = cos(heading * PI / 180)

    fun toScreen(p: MapPoint): MapPoint {
        val dx = (p.x - center.x) * scale
        val dy = (p.y - center.y) * scale
        return MapPoint(width / 2 + dx * cos + dy * sin, height / 2 - dx * sin + dy * cos)
    }

    fun toMap(p: MapPoint): MapPoint {
        val sx = (p.x - width / 2) / scale
        val sy = (p.y - height / 2) / scale
        return MapPoint(center.x + sx * cos - sy * sin, center.y + sx * sin + sy * cos)
    }

    /** Wat onder `from` lag, ligt daarna onder `to`: schuiven, zoomen en draaien tegelijk. */
    fun moved(from: MapPoint, to: MapPoint, zoom: Double, degrees: Double, scales: ClosedRange<Double>, area: MapArea): MapCamera {
        val held = toMap(from)
        val turned = copy(scale = (scale * zoom).coerceIn(scales), heading = heading - degrees)
        val now = turned.toMap(to)
        return turned.copy(
            center = MapPoint(
                (center.x + held.x - now.x).coerceIn(area.left, area.right),
                (center.y + held.y - now.y).coerceIn(area.top, area.bottom),
            ),
        )
    }
}

data class MapArea(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun grown(by: Double) = MapArea(left - by, top - by, right + by, bottom + by)

    companion object {
        fun of(points: List<MapPoint>) = MapArea(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
}

/** Ruimte langs de randen waar iets over de kaart heen ligt, in beeldpunten. */
data class MapInsets(val top: Double, val bottom: Double, val right: Double)

/** Waar het beeld begint: bij de speler, of bij de tee als die niet op deze hole is. */
fun frameStart(hole: Hole, tee: Coordinate, position: Coordinate?): Coordinate {
    val green = centroid(hole.green)
    return position?.takeIf { distance(it, green) < distance(tee, green) + 50 } ?: tee
}

/** Van `start` tot en met de green in beeld, of alleen de green. De green ligt boven. */
fun frame(hole: Hole, start: Coordinate, closeUp: Boolean, width: Double, height: Double, insets: MapInsets): MapCamera {
    val green = centroid(hole.green)
    val toGo = distance(start, green)
    val heading = bearing(start, green)
    // Een dogleg hoort in beeld, het stuk dat je al gespeeld hebt niet.
    val ahead = hole.line.filter { distance(it, green) < toGo }
    val points = (if (closeUp) hole.green else hole.green + ahead + start).map { it.toMap() }

    val a = heading * PI / 180
    val side = points.map { it.x * cos(a) + it.y * sin(a) }
    val up = points.map { it.x * sin(a) - it.y * cos(a) }
    // De green mag breed in beeld, om de helling te lezen.
    val margin = (if (closeUp) 3 else 12) * pointsPerMeter(start.lat)
    val across = side.max() - side.min() + 2 * margin
    val along = up.max() - up.min() + 2 * margin
    // Op een heel lage kaart blijft altijd een kwart van de hoogte over voor de hole.
    val bottom = min(insets.bottom, height * 0.75 - insets.top)
    val scale = max(across / (width - insets.right), along / (height - insets.top - bottom))
    val s = (side.min() + side.max() + insets.right * scale) / 2
    val f = (up.min() + up.max() + (insets.top - bottom) * scale) / 2
    return MapCamera(MapPoint(s * cos(a) + f * sin(a), s * sin(a) - f * cos(a)), 1 / scale, heading, width, height)
}
