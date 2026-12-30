package nl.golfgps.core

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

/** Waar je stond bij een slag, en met welke club. Zonder club (chip, putt) is het alleen het eind van de vorige slag. */
@Serializable
data class Mark(val place: Coordinate, val club: String? = null)

/** Een gemeten slag, van deze plek tot de volgende. `stroke` 0 is de eerste slag van de hole. */
data class Shot(val hole: Int, val stroke: Int, val club: String, val meters: Int) {
    /** Een misser zegt niets over hoe ver je deze club slaat: korter dan de helft van wat de speler heeft ingevuld. */
    fun counts(filledIn: Int?): Boolean = filledIn == null || meters * 2 >= filledIn
}

/** De slag die hier begint, als ook de volgende plek bekend is. Onder de 20 meter zegt de gps te weinig. */
fun Round.shot(hole: Int, stroke: Int): Shot? {
    val from = mark(hole, stroke) ?: return null
    val club = from.club ?: return null
    val to = mark(hole, stroke + 1) ?: return null
    return distance(from.place, to.place).roundToInt().takeIf { it >= 20 }?.let { Shot(hole, stroke, club, it) }
}

/** Alle gemeten slagen van deze ronde, de nieuwste eerst. */
fun Round.shots(): List<Shot> = (firstLoop.holes + firstLoop.other.holes)
    .flatMap { hole -> marks[hole].orEmpty().indices.mapNotNull { shot(hole, it) } }.reversed()

/** `meters` is de mediaan van de laatste 20 slagen die meetellen, en `null` zolang het er geen 5 zijn. */
data class Measured(val count: Int, val meters: Int?)

/** `shots` van een club, de nieuwste eerst. */
fun measured(shots: List<Shot>, filledIn: Int?): Measured {
    val last = shots.filter { it.counts(filledIn) }.take(20).map { it.meters }.sorted()
    val middle = last.size / 2
    return Measured(last.size, if (last.size < 5) null else if (last.size % 2 == 1) last[middle] else ((last[middle - 1] + last[middle]) / 2.0).roundToInt())
}

/**
 * De plek van een slag: alleen een goede meting op de baan, van hooguit 5 seconden voor de tik.
 * Afgerond op 6 decimalen (10 cm), dat scheelt ruimte.
 */
fun strokePlace(fix: Fix?, tapped: Instant, course: Course): Coordinate? {
    if (fix == null || Duration.between(fix.time, tapped) > Duration.ofSeconds(5)) return null
    return when (val reading = reading(fix, fix.time, course)) {
        is Reading.Good -> reading.position.rounded()
        is Reading.Approximate -> reading.position.rounded()
        else -> null
    }
}

fun Coordinate.rounded() = Coordinate(Math.round(lat * 1e6) / 1e6, Math.round(lon * 1e6) / 1e6)
