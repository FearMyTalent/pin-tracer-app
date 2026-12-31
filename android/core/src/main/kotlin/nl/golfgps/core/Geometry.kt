package nl.golfgps.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private class Point(val x: Double, val y: Double)

/** Plat vlak in meters rond `origin`. Met de afgeplatte aarde (WGS84), want een bol geeft hier 3 m fout per km. */
private fun plane(origin: Coordinate): (Coordinate) -> Point {
    val a = 6_378_137.0
    val e2 = 0.006_694_379_990_14
    val lat = origin.lat * PI / 180
    val w = 1 - e2 * sin(lat) * sin(lat)
    val north = a * (1 - e2) / w.pow(1.5) * PI / 180
    val east = a / sqrt(w) * cos(lat) * PI / 180
    return { Point((it.lon - origin.lon) * east, (it.lat - origin.lat) * north) }
}

private fun <T> edges(ring: List<T>): List<Pair<T, T>> = ring.zip(ring.drop(1) + ring.take(1))

fun distance(a: Coordinate, b: Coordinate): Double = plane(a)(b).let { hypot(it.x, it.y) }

/** Kleinste afstand tot een lijn van minstens twee punten. */
internal fun distanceToLine(p: Coordinate, line: List<Coordinate>): Double =
    line.map(plane(p)).zipWithNext(::distanceFromOrigin).minOrNull() ?: Double.POSITIVE_INFINITY

/** Kompasrichting, van 0 tot 360. */
fun bearing(from: Coordinate, to: Coordinate): Double =
    plane(from)(to).let { (atan2(it.x, it.y) * 180 / PI + 360) % 360 }

/** Het punt op zoveel meter, in een kompasrichting. */
internal fun point(meters: Double, bearing: Double, from: Coordinate): Coordinate {
    val unit = plane(from)(Coordinate(from.lat + 1, from.lon + 1))
    val angle = bearing * PI / 180
    return Coordinate(from.lat + meters * cos(angle) / unit.y, from.lon + meters * sin(angle) / unit.x)
}

/** Zwaartepunt van het vlak. */
fun centroid(ring: List<Coordinate>): Coordinate {
    // Rekenen ten opzichte van het eerste punt, anders gaat de precisie verloren.
    val o = ring[0]
    var area = 0.0
    var lat = 0.0
    var lon = 0.0
    for ((p, q) in edges(ring.map { Coordinate(it.lat - o.lat, it.lon - o.lon) })) {
        val c = p.lon * q.lat - q.lon * p.lat
        area += c
        lat += (p.lat + q.lat) * c
        lon += (p.lon + q.lon) * c
    }
    if (area == 0.0) return o
    return Coordinate(o.lat + lat / (3 * area), o.lon + lon / (3 * area))
}

fun contains(ring: List<Coordinate>, p: Coordinate): Boolean = edges(ring).count { (a, b) ->
    (a.lat > p.lat) != (b.lat > p.lat) && p.lon < a.lon + (p.lat - a.lat) / (b.lat - a.lat) * (b.lon - a.lon)
} % 2 == 1

/** `front` en `back` zijn `null` als je op de green staat. */
data class GreenDistances(val front: Int?, val middle: Int, val back: Int?)

fun greenDistances(from: Coordinate, green: List<Coordinate>): GreenDistances {
    val flat = plane(from)
    val center = flat(centroid(green))
    val middle = hypot(center.x, center.y)
    if (contains(green, from)) return GreenDistances(null, middle.roundToInt(), null)

    // Draai het vlak zo dat het midden recht vooruit ligt: `y` is meters vooruit, `x` ernaast.
    val turned = green.map(flat).map {
        Point(x = (it.x * center.y - it.y * center.x) / middle, y = (it.x * center.x + it.y * center.y) / middle)
    }
    val crossings = edges(turned).filter { (a, b) -> (a.x > 0) != (b.x > 0) }
        .map { (a, b) -> a.y + a.x / (a.x - b.x) * (b.y - a.y) }.filter { it > 0 }
    return GreenDistances(crossings.minOrNull()?.roundToInt(), middle.roundToInt(), crossings.maxOrNull()?.roundToInt())
}

/** Dichtste en verste rand. */
data class HazardDistance(val kind: HazardKind, val near: Int, val far: Int)

/** Hooguit drie hindernissen die dichter bij de green liggen dan jij, dichtstbij eerst. */
fun hazardsAhead(from: Coordinate, hole: Hole): List<HazardDistance> {
    val flat = plane(from)
    val green = centroid(hole.green)
    val toGreen = distance(from, green)
    return hole.hazards
        .filter { distance(centroid(it.outline), green) < toGreen }
        .map { hazard ->
            val ring = hazard.outline.map(flat)
            val near = if (contains(hazard.outline, from)) 0.0 else edges(ring).minOf { (a, b) -> distanceFromOrigin(a, b) }
            HazardDistance(hazard.kind, near.roundToInt(), ring.maxOf { hypot(it.x, it.y) }.roundToInt())
        }
        .sortedWith(compareBy({ it.near }, { it.far }))
        .take(3)
}

/** Kompasrichting waarin je vanaf hier speelt: naar de eerste knik die nog komt, anders naar de green. */
fun playDirection(from: Coordinate, hole: Hole): Double {
    val green = centroid(hole.green)
    val toGreen = distance(from, green)
    // Naar een knik dichterbij sla je niet, en naast de baan wijst die de verkeerde kant op. Dan telt de volgende knik of de green.
    val next = hole.line.firstOrNull { distance(it, green) < toGreen && distance(from, it) > 60 }
    return bearing(from, next ?: green)
}

/** Op de green of er vlak naast. */
fun isAtGreen(p: Coordinate, hole: Hole): Boolean =
    contains(hole.green, p) || distanceToLine(p, hole.green + hole.green.take(1)) <= 10

/** Bij de volgende tee, en niet meer op de green die er vlak naast kan liggen. */
fun isAtNextTee(p: Coordinate, tee: Coordinate, from: Hole): Boolean =
    distance(p, tee) <= 25 && distance(p, tee) < distance(p, centroid(from.green)) && !isAtGreen(p, from)

/**
 * Nog op de tee. De markers staan soms ver van de tee op de kaart, maar na je eerste slag telt alleen de tee zelf:
 * daar sla je na een verloren bal opnieuw.
 */
fun isOnTee(p: Coordinate, tee: Coordinate, strokes: Int): Boolean = distance(p, tee) <= if (strokes == 0) 50 else 15

/** Boog dwars over de hole. Elk punt van `arc` ligt op `meters` van de speler. */
data class DistanceMark(val meters: Int, val arc: List<Coordinate>)

/** Elke 50 m een boog over de speellijn, tot vlak voor de green. */
fun distanceMarks(from: Coordinate, hole: Hole): List<DistanceMark> {
    val front = greenDistances(from, hole.green).front ?: 0
    return (50..front - 10 step 50).map { distanceMark(it, from, hole) }
}

/** Boog op `meters` (meer dan 0) van de speler, waar de speellijn die afstand bereikt. Voorbij de green in de richting van de green. */
fun distanceMark(meters: Int, from: Coordinate, hole: Hole): DistanceMark {
    val flat = plane(from)
    val green = centroid(hole.green)
    val toGreen = distance(from, green)
    // Vanaf de speler langs de knikken die nog komen, zodat de bogen bij een dogleg op de fairway liggen.
    val path = listOf(Point(0.0, 0.0)) + (hole.line.filter { distance(it, green) < toGreen } + green).map(flat)

    val r = meters.toDouble()
    val cross = path.zipWithNext().firstOrNull { (_, b) -> hypot(b.x, b.y) >= r }?.let { (a, b) ->
        // Waar dit stuk van de lijn de cirkel uit gaat.
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length2 = dx * dx + dy * dy
        val along = a.x * dx + a.y * dy
        val t = (-along + sqrt(along * along - length2 * (a.x * a.x + a.y * a.y - r * r))) / length2
        Point(a.x + t * dx, a.y + t * dy)
    } ?: path.last()
    val arc = (-20..20 step 5).map { side -> point(r, (atan2(cross.x, cross.y) + side / r) * 180 / PI, from) }
    return DistanceMark(meters, arc)
}

private fun distanceFromOrigin(a: Point, b: Point): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val length2 = dx * dx + dy * dy
    val t = if (length2 == 0.0) 0.0 else (-(a.x * dx + a.y * dy) / length2).coerceIn(0.0, 1.0)
    return hypot(a.x + t * dx, a.y + t * dy)
}
