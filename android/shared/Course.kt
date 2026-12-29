package nl.golfgps.app

import org.json.JSONObject
import kotlin.math.*

data class Point(val lat: Double, val lon: Double)
data class Hole(val par: Int, val green: List<Point>)
data class Course(val name: String, val holes: List<Hole>)
data class Distances(val front: Int?, val middle: Int, val back: Int?)

fun parseCourse(json: String): Course {
    val root = JSONObject(json)
    val features = root.getJSONArray("features").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    fun find(kind: String, hole: Int) = features.first {
        val p = it.getJSONObject("properties")
        p.getString("kind") == kind && p.getInt("hole") == hole
    }
    return Course(root.getString("name"), (1..18).map { n ->
        val ring = find("green", n).getJSONObject("geometry").getJSONArray("coordinates").getJSONArray(0)
        var green = (0 until ring.length()).map { ring.getJSONArray(it).let { c -> Point(c.getDouble(1), c.getDouble(0)) } }
        if (green.size > 1 && green.first() == green.last()) green = green.dropLast(1)
        Hole(find("hole", n).getJSONObject("properties").getInt("par"), green)
    })
}

/** Voor, midden en achter, gemeten in de lijn van speler naar het midden van de green. */
fun greenDistances(p: Point, green: List<Point>): Distances {
    val kx = 111_320.0 * cos(Math.toRadians(p.lat))
    val xy = green.map { (it.lon - p.lon) * kx to (it.lat - p.lat) * 111_195.0 }
    val edges = xy.indices.map { xy[it] to xy[(it + 1) % xy.size] }

    // Zwaartepunt van de veelhoek.
    var area = 0.0; var cx = 0.0; var cy = 0.0
    for ((a, b) in edges) {
        val cross = a.first * b.second - b.first * a.second
        area += cross
        cx += (a.first + b.first) * cross
        cy += (a.second + b.second) * cross
    }
    cx /= 3 * area; cy /= 3 * area
    val middle = hypot(cx, cy)

    val inside = edges.count { (a, b) ->
        (a.second > 0) != (b.second > 0) &&
            a.first - a.second * (b.first - a.first) / (b.second - a.second) > 0
    } % 2 == 1
    if (inside) return Distances(null, middle.roundToInt(), null)

    fun turn(q: Pair<Double, Double>) =
        (q.first * cx + q.second * cy) / middle to (q.first * cy - q.second * cx) / middle
    val crossings = edges.mapNotNull { (from, to) ->
        val a = turn(from); val b = turn(to)
        if ((a.second > 0) == (b.second > 0)) null
        else (a.first + a.second / (a.second - b.second) * (b.first - a.first)).takeIf { it > 0 }
    }
    return Distances(crossings.minOrNull()?.roundToInt(), middle.roundToInt(), crossings.maxOrNull()?.roundToInt())
}
