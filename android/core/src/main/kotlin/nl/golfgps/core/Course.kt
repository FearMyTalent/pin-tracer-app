package nl.golfgps.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

// Vertaald uit GolfCore van de iPhone-app. Verander een rekenregel altijd op beide plekken.

@Serializable
enum class Tee {
    @SerialName("white") WHITE,
    @SerialName("yellow") YELLOW,
    @SerialName("blue") BLUE,
    @SerialName("red") RED,
    @SerialName("orange") ORANGE,
}

@Serializable
data class Coordinate(val lat: Double, val lon: Double)

enum class HazardKind { BUNKER, WATER }

data class Hazard(val kind: HazardKind, val outline: List<Coordinate>)

data class Hole(
    val number: Int,
    val par: Int,
    val strokeIndex: Int,
    /** Een ontbrekende lengte heeft geen sleutel. */
    val lengths: Map<Tee, Int>,
    /** Van tee naar green. */
    val line: List<Coordinate>,
    val green: List<Coordinate>,
    val tees: Map<Tee, Coordinate>,
    val hazards: List<Hazard>,
    /** Leeg als de fairway niet op de kaart staat. */
    val fairways: List<List<Coordinate>> = emptyList(),
    /** De grens van het baanterrein. Leeg als die niet betrouwbaar op de kaart staat. */
    val boundary: List<Coordinate> = emptyList(),
)

class CourseError(missing: String) : Exception("Ontbreekt: $missing")

class Course private constructor(file: CourseFile) {
    val id = file.id
    val name = file.name
    val checkedOn = file.checkedOn
    val holes: List<Hole> = (1..18).map { file.hole(it) }
    /** Alle bunkers en al het water. Bij twee holes horend: toch maar een keer. */
    val hazards: List<Hazard> = holes.flatMap { it.hazards }.distinctBy { it.outline }
    internal val ratings = file.ratings

    /** Teekleuren van deze baan. */
    val tees: List<Tee> get() = Tee.entries.filter { it in holes[0].tees }
    /** Hole 10 t/m 18 is een tweede keer hole 1 t/m 9. */
    val isPlayedTwice: Boolean get() = holes[9].green == holes[0].green

    companion object {
        /** Gooit een fout als het bestand onleesbaar is of een hole niet compleet is. */
        fun parse(geoJson: String) = Course(lenientJson.decodeFromString<CourseFile>(geoJson))
    }
}

internal val lenientJson = Json { ignoreUnknownKeys = true }

@Serializable
private class CourseFile(
    val id: String, val name: String, val checkedOn: String, val ratings: List<Rating>, val features: List<Feature>,
    val boundary: List<List<Double>> = emptyList(),
) {
    fun hole(number: Int): Hole {
        val shapes = features.filter { it.properties.hole == number }
        fun first(kind: String) = shapes.firstOrNull { it.properties.kind == kind }?.takeIf { it.geometry.points.size > 1 }
            ?: throw CourseError("$kind van hole $number")

        val hole = first("hole")
        return Hole(
            number = number,
            par = hole.properties.par ?: throw CourseError("par van hole $number"),
            strokeIndex = hole.properties.si ?: throw CourseError("stroke index van hole $number"),
            lengths = Tee.entries.mapNotNull { tee -> hole.properties.lengths[tee.name.lowercase()]?.let { tee to it } }.toMap(),
            line = hole.geometry.points,
            green = first("green").geometry.points,
            tees = shapes.filter { it.properties.kind == "tee" }
                .flatMap { shape -> shape.properties.tees.map { it to shape.geometry.points.first() } }.toMap(),
            hazards = shapes.mapNotNull { shape ->
                HazardKind.entries.firstOrNull { it.name.lowercase() == shape.properties.kind }
                    ?.let { Hazard(it, shape.geometry.points) }
            },
            fairways = shapes.filter { it.properties.kind == "fairway" }.map { it.geometry.points },
            boundary = boundary.map { (lon, lat) -> Coordinate(lat, lon) },
        )
    }
}

@Serializable
private class Feature(val properties: Properties, val geometry: Geometry)

@Serializable
private class Properties(
    val kind: String,
    val hole: Int,
    val par: Int? = null,
    val si: Int? = null,
    val lengths: Map<String, Int> = emptyMap(),
    val tees: List<Tee> = emptyList(),
)

@Serializable
private class Geometry(val type: String, val coordinates: JsonArray) {
    val points: List<Coordinate> by lazy {
        val raw: List<JsonElement> = when (type) {
            "Point" -> listOf(coordinates)
            "LineString" -> coordinates
            else -> coordinates.firstOrNull()?.jsonArray.orEmpty()
                .let { if (it.size > 1 && it.first() == it.last()) it.dropLast(1) else it }
        }
        raw.map { Coordinate(lat = it.jsonArray[1].jsonPrimitive.double, lon = it.jsonArray[0].jsonPrimitive.double) }
    }
}
