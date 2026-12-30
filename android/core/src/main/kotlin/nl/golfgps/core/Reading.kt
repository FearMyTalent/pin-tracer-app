package nl.golfgps.core

import java.time.Duration
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.roundToInt

/** `accuracy` in meters. Negatief betekent: ongeldig. */
data class Fix(val position: Coordinate, val accuracy: Double, val time: Instant)

sealed interface Reading {
    data class Good(val position: Coordinate) : Reading
    data class Approximate(val position: Coordinate, val meters: Int) : Reading
    data class Poor(val position: Coordinate, val meters: Int) : Reading
    data class Searching(val last: Coordinate?) : Reading
    /** Meer dan 1 km van de baan. */
    data object Away : Reading

    /**
     * Het punt van waaruit gemeten wordt. Ver van de baan en zonder enige plek is dat de gekozen tee.
     * Is er nog wel een laatste plek, dan is er geen: die plek is te oud om vanaf te meten.
     */
    fun origin(tee: Coordinate): Coordinate? = when (this) {
        is Good -> position
        is Approximate -> position
        is Poor -> position
        is Searching -> if (last == null) tee else null
        Away -> tee
    }
}

fun reading(fix: Fix?, now: Instant, course: Course): Reading {
    if (fix == null || fix.accuracy < 0) return Reading.Searching(null)
    // Trek de onnauwkeurigheid eraf: een grove eerste meting op de baan mag niet "vanaf tee" tonen.
    val gap = course.holes.minOf { distanceToLine(fix.position, it.line) }
    val isAway = gap - fix.accuracy > 1000
    // Een telefoon die stilligt meet soms een tijd niet: dan geldt de laatste plek nog even. Ver van de baan maakt
    // de precieze plek niet uit, maar een oude plek zegt daar ook niets over de afstand tot de green.
    if (Duration.between(fix.time, now) > Duration.ofSeconds(if (isAway) 600 else 30)) {
        return Reading.Searching(if (isAway) null else fix.position)
    }
    if (isAway) return Reading.Away

    val meters = ceil(fix.accuracy).toInt()
    return when {
        fix.accuracy <= 5 -> Reading.Good(fix.position)
        fix.accuracy <= 10 -> Reading.Approximate(fix.position, meters)
        else -> Reading.Poor(fix.position, meters)
    }
}

fun measure(reading: Reading, tee: Coordinate, target: Coordinate): Int? =
    reading.origin(tee)?.let { distance(it, target).roundToInt() }
