package nl.golfgps.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** `name` is de korte naam, zoals "7i". `meters` is hoe ver de speler deze club slaat. */
data class Club(val name: String, val meters: Int)

/** De club die het dichtst bij deze afstand komt. Bij gelijk verschil de langste. */
fun suggestedClub(meters: Int, clubs: List<Club>): Club? =
    clubs.minWithOrNull(compareBy({ abs(it.meters - meters) }, { -it.meters }))

/** `avoided` is de club die beter bij de afstand past, maar in deze hindernis komt. */
data class Advice(val club: Club, val avoided: Club? = null, val hazard: HazardKind? = null)

/**
 * Clubadvies tot de vlag, en zonder vlag tot het midden van de green, om water en bunkers heen. `null` zonder clubs of als je op de green staat.
 * Met wind rekent hij met hoe ver elke club dan komt.
 */
fun advice(from: Coordinate, hole: Hole, clubs: List<Club>, wind: Wind? = null, flag: Coordinate? = null): Advice? {
    if (wind == null) return calmAdvice(from, hole, clubs, flag)
    val factor = wind.factor(playDirection(from, hole))
    val blown = clubs.map { Club(it.name, max(1, (it.meters / factor).roundToInt())) }
    val result = calmAdvice(from, hole, blown, flag) ?: return null
    // Laat de slagafstand zien die de speler zelf heeft ingevuld.
    fun own(club: Club) = clubs.firstOrNull { it.name == club.name } ?: club
    return Advice(own(result.club), result.avoided?.let(::own), result.hazard)
}

private fun calmAdvice(from: Coordinate, hole: Hole, clubs: List<Club>, flag: Coordinate?): Advice? {
    val green = greenDistances(from, hole.green)
    val toGo = flag?.let { distance(from, it).roundToInt() } ?: green.middle
    val back = green.back ?: return null
    val best = suggestedClub(toGo, clubs) ?: return null

    // shortcut: rekent met waar de bal ligt als je recht slaat, met 8 m speling. Meenemen hoe ver iemand afwijkt kan zodra de app slagen meet.
    fun trouble(club: Club): HazardKind? {
        val arc = distanceMark(club.meters, from, hole).arc
        val spot = arc[arc.size / 2]
        if (contains(hole.green, spot)) return null
        val hit = hole.hazards.filter {
            contains(it.outline, spot) || distanceToLine(spot, it.outline + it.outline.take(1)) <= 8
        }
        return if (hit.any { it.kind == HazardKind.WATER }) HazardKind.WATER else hit.firstOrNull()?.kind
    }

    // Dichterbij dan de kortste club sla je zachter: dan zegt de slagafstand niet waar de bal komt.
    if (toGo < clubs.minOf { it.meters }) return Advice(best)
    val hazard = trouble(best) ?: return Advice(best)
    // Ver over de green heen is geen uitweg.
    val safe = clubs.filter { it.meters <= back + 10 && trouble(it) == null }
    return Advice(suggestedClub(toGo, safe) ?: best, avoided = best, hazard = hazard)
}

/** De clubs die meegaan de baan op. Meer dan 14 mag niet (golfregel 4.1b), de putter telt mee. */
@Serializable
data class Bag(val clubs: Set<String> = emptySet()) {
    val isFull: Boolean get() = clubs.size >= LIMIT
    fun add(name: String): Bag = if (isFull) this else Bag(clubs + name)
    fun toggle(name: String): Bag = if (name in clubs) Bag(clubs - name) else add(name)

    companion object {
        const val LIMIT = 14
        fun of(names: List<String>): Bag = names.fold(Bag(), Bag::add)
    }
}
