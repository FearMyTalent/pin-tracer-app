package nl.golfgps.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.max

/** De handicaptabellen verschillen voor heren en dames. */
@Serializable
enum class Gender {
    @SerialName("men") MEN,
    @SerialName("women") WOMEN,
}

/** `handicap` is de handicap index, zoals 18,4. `null`: nog niet ingevuld. */
@Serializable
data class Player(val gender: Gender = Gender.MEN, val handicap: Double? = null)

/**
 * De tee die de NGF aanraadt bij deze handicap (ngf.nl, Kies je tee), of anders de eerste kortere van `tees`, van lang naar kort.
 * `null` zonder handicap.
 */
fun Player.advisedTee(tees: List<Tee>): Tee? {
    val handicap = handicap ?: return null
    val advised = when (gender) {
        Gender.MEN -> if (handicap <= 10) Tee.WHITE else if (handicap <= 28) Tee.YELLOW else if (handicap <= 36) Tee.BLUE else Tee.RED
        Gender.WOMEN -> if (handicap <= 5) Tee.YELLOW else if (handicap <= 15) Tee.BLUE else if (handicap <= 45) Tee.RED else Tee.ORANGE
    }
    return tees.firstOrNull { it >= advised } ?: tees.lastOrNull()
}

/** Course rating en slope rating van een tee, uit de tabel van de club. `part` is "full" voor 18 holes, anders de lus. */
@Serializable
internal class Rating(val gender: Gender, val part: String, val tee: Tee, val cr: Double, val sr: Int)

private fun Course.holesIn(loop: Loop?) = holes.filter { loop == null || it.number in loop.holes }

/** Baanhandicap, over 18 holes (`loop` is `null`) of een lus van 9. `null` zonder handicap of als de club geen tabel heeft voor deze tee. */
fun Course.courseHandicap(player: Player, tee: Tee, loop: Loop?): Int? {
    val part = loop?.name?.lowercase() ?: "full"
    val handicap = player.handicap ?: return null
    val rating = ratings.firstOrNull { it.gender == player.gender && it.part == part && it.tee == tee } ?: return null
    val par = holesIn(loop).sumOf { it.par }
    val exact = (if (loop == null) handicap else handicap / 2) * rating.sr / 113 + rating.cr - par
    // Een half gaat omhoog, ook onder nul. Het kleine beetje erbij vangt afrondfouten van de computer op.
    return floor(exact + 0.5 + 1e-9).toInt()
}

/** Slagen die de speler op deze hole meekrijgt. Onder nul: slagen die hij teruggeeft, te beginnen op de makkelijkste hole. */
internal fun Course.extraStrokes(hole: Hole, courseHandicap: Int, loop: Loop?): Int {
    val played = holesIn(loop)
    val rank = played.count { it.strokeIndex <= hole.strokeIndex }
    return Math.floorDiv(courseHandicap - rank, played.size) + 1
}

private fun Round.loopOf(hole: Int): Loop? = if (isFull) null else Loop.of(hole)

/** Baanhandicap waarmee deze hole telt. Speel je na 9 holes door met de andere lus, dan heeft die een eigen baanhandicap. */
fun Round.courseHandicap(hole: Int, course: Course): Int? = player?.let { course.courseHandicap(it, tee, loopOf(hole)) }

fun Round.extraStrokes(hole: Hole, course: Course): Int? =
    courseHandicap(hole.number, course)?.let { course.extraStrokes(hole, it, loopOf(hole.number)) }

/** Stablefordpunten: 2 voor je eigen par, 1 meer of minder per slag, nooit onder nul. `null` zonder slagen of baanhandicap. */
fun Round.points(hole: Hole, course: Course): Int? {
    val count = strokes[hole.number] ?: return null
    val extra = extraStrokes(hole, course) ?: return null
    return max(0, 2 + hole.par + extra - count)
}

/** Punten over de holes met slagen. `null` als er niets te tellen valt. */
fun Round.points(course: Course): Int? =
    course.holes.mapNotNull { points(it, course) }.takeIf { it.isNotEmpty() }?.sum()
