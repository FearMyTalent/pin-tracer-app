package nl.golfgps.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** `name` is de korte naam, zoals "7i". `meters` is hoe ver de speler deze club slaat. */
data class Club(val name: String, val meters: Int)

/** De club die het dichtst bij deze afstand komt. Bij gelijk verschil de langste. */
fun suggestedClub(meters: Int, clubs: List<Club>): Club? =
    clubs.minWithOrNull(compareBy({ abs(it.meters - meters) }, { -it.meters }))

/** `byMeters` past het best bij alleen de meters tot de vlag of het midden van de green. */
data class Advice(
    val club: Club,
    val byMeters: Club,
    /** `null` als het advies gewoon bij de meters past, ook als wind en kou meetellen. */
    val reason: Reason? = null,
    /** Hier komt ook de club van het advies in terecht: er is geen betere. */
    val risk: Trouble? = null,
) {
    /** Waarom het advies een andere club is dan alleen op meters, voor op het scherm. */
    val text: String?
        get() = when (risk) {
            Trouble.WATER -> "Let op: ${club.name} komt in het water"
            Trouble.BUNKER -> "Let op: ${club.name} komt in een bunker"
            Trouble.OUT_OF_BOUNDS -> "Let op: ${club.name} komt buiten de baan"
            null -> when (reason) {
                is Reason.Target -> "Naar jouw punt, ${reason.meters} m"
                Reason.InBunker -> "Je ligt in een bunker"
                is Reason.Danger -> {
                    val name = when (reason.trouble) { Trouble.WATER -> "Water"; Trouble.BUNKER -> "Bunker"; Trouble.OUT_OF_BOUNDS -> "OB" }
                    when (reason.place) {
                        Place.Front -> "$name vóór de green"
                        Place.Side -> "$name naast de green"
                        Place.Behind -> "$name achter de green"
                        Place.Along -> "$name langs de fairway"
                        is Place.Ahead -> "$name op ${reason.place.meters} m"
                    }
                }
                Reason.NarrowFairway -> "Smalle fairway"
                Reason.TeeOnly -> "Driver alleen vanaf de tee"
                Reason.ReachesGreen -> "Meer kans op de green"
                Reason.StaysShort -> "Korter is hier beter"
                null -> null
            }
        }

    enum class Trouble { WATER, BUNKER, OUT_OF_BOUNDS }

    sealed interface Place {
        data object Front : Place
        data object Side : Place
        data object Behind : Place
        /** Links of rechts van waar de bal komt. */
        data object Along : Place
        /** Ver voor de green, op zoveel meter van de speler. */
        data class Ahead(val meters: Int) : Place
    }

    sealed interface Reason {
        /** Naar het punt dat de speler aantikte, op zoveel meter. */
        data class Target(val meters: Int) : Reason
        data object InBunker : Reason
        /** Een andere club zou hier in terechtkomen. */
        data class Danger(val trouble: Trouble, val place: Place) : Reason
        /** De fairway is te smal voor de driver. */
        data object NarrowFairway : Reason
        /** De driver kan alleen vanaf de tee. */
        data object TeeOnly : Reason
        /** Langer: ook een mindere slag haalt de green. */
        data object ReachesGreen : Reason
        /** Korter: de club die dichterbij komt, gaat over de green. */
        data object StaysShort : Reason
    }
}

private val longClubs = setOf("D", "3w", "5w", "7w", "3h", "4h", "5h", "3i", "4i", "5i")

private class Option(val club: Club) {
    var loss = 0.0
    var risk: Advice.Trouble? = null
    val dangers = mutableListOf<Pair<Double, Advice.Reason>>()
    val total get() = loss + dangers.sumOf { it.first }
}

/**
 * Clubadvies naar de vlag, het midden van de green of het punt dat de speler aantikte. `null` zonder clubs of als je op de green staat.
 * Per club telt niet alleen de goede slag, maar ook een die korter, langer of scheef gaat. De club met de minste kans op verlies wint.
 * Zonder `isCaddie` telt alleen de afstand, met wind en kou.
 */
// shortcut: hoe vaak een slag korter, langer of scheef gaat en wat een misser kost, is een schatting. Eigen cijfers kunnen zodra er genoeg gemeten slagen zijn.
fun advice(
    from: Coordinate, hole: Hole, clubs: List<Club>, wind: Wind? = null, flag: Coordinate? = null,
    target: Coordinate? = null, isOnTee: Boolean = false, isCaddie: Boolean = true,
): Advice? {
    if (contains(hole.green, from)) return null
    val byMeters = suggestedClub(distance(from, flag ?: centroid(hole.green)).roundToInt(), clubs) ?: return null

    // Een punt vlakbij is geen slag. Een punt op de green telt als vlag, een ander punt is om bewust kort te blijven.
    val point = target?.takeIf { distance(from, it) >= 20 }
    val isOnGreen = point == null || contains(hole.green, point)
    val goal = point ?: flag ?: centroid(hole.green)
    val toGoal = distance(from, goal)
    val direction = point?.let { bearing(from, it) } ?: playDirection(from, hole)
    val targetReason = point?.let { Advice.Reason.Target(toGoal.roundToInt()) }

    fun only(clubs: List<Club>, keep: (Club) -> Boolean) = clubs.filter(keep).ifEmpty { clubs }
    var allowed = only(clubs) { isOnTee || it.name != "D" }
    val isInBunker = isCaddie && !isOnTee && hole.hazards.any { it.kind == HazardKind.BUNKER && contains(it.outline, from) }
    if (isInBunker) {
        if (toGoal <= 50) {
            val wedges = if (toGoal < 25) listOf("SW") else listOf("GW", "PW", "SW")
            val club = wedges.firstNotNullOfOrNull { name -> clubs.firstOrNull { it.name == name } } ?: clubs.minBy { it.meters }
            return Advice(club, byMeters, targetReason ?: Advice.Reason.InBunker.takeIf { club != byMeters })
        }
        // De rand zit in de weg.
        allowed = only(allowed) { it.name !in longClubs }
    }

    // Zo ver komt elke club vandaag, met wind en kou.
    val factor = wind?.factor(direction) ?: 1.0
    fun reach(club: Club) = max(1.0, club.meters / factor)
    val nearest = allowed.minWith(compareBy({ abs(reach(it) - toGoal) }, { -it.meters }))
    if (!isCaddie) return Advice(nearest, nearest, targetReason)
    // Dichterbij dan de kortste club sla je zachter: dan zegt de slagafstand niet waar de bal komt.
    val shortest = allowed.minBy { it.meters }
    if (toGoal < reach(shortest)) return Advice(shortest, byMeters, targetReason)

    /** Recht op het doel af, of langs de hole als deze club daar nog lang niet komt. */
    fun spot(meters: Double, isStraight: Boolean): Coordinate {
        if (isStraight) {
            val part = meters / toGoal
            return Coordinate(from.lat + (goal.lat - from.lat) * part, from.lon + (goal.lon - from.lon) * part)
        }
        val arc = distanceMark(max(1, meters.roundToInt()), from, hole).arc
        return arc[arc.size / 2]
    }

    // shortcut: de grens van het baanterrein staat voor out of bounds. Witte palen op de baan zelf staan niet op de kaart.
    fun isOut(spot: Coordinate) = hole.boundary.isNotEmpty() && !contains(hole.boundary, spot)

    /** Waar de bal in terechtkomt, met speling opzij. Water is erger dan een bunker. */
    fun trouble(spot: Coordinate): Advice.Trouble? {
        fun hits(kind: HazardKind, margin: Int) = hole.hazards.any {
            it.kind == kind && (contains(it.outline, spot) || distanceToLine(spot, it.outline + it.outline.take(1)) <= margin)
        }
        return when {
            contains(hole.green, spot) -> null
            isOut(spot) -> Advice.Trouble.OUT_OF_BOUNDS
            hits(HazardKind.WATER, 12) -> Advice.Trouble.WATER
            hits(HazardKind.BUNKER, 8) -> Advice.Trouble.BUNKER
            else -> null
        }
    }

    /** Gemiddelde breedte van de fairway waar de bal komt. `null` als de fairway daar niet op de kaart staat. */
    fun fairwayWidth(meters: Double): Double? {
        val count = listOf(0.9, 1.0, 1.05).sumOf { part ->
            val r = meters * part
            val middle = bearing(from, spot(r, isStraight = false))
            (-12..12).count { step ->
                val side = point(r, middle + step * 2.5 / r * 180 / PI, from)
                hole.fairways.any { contains(it, side) }
            }
        }
        return if (count == 0) null else count * 2.5 / 3
    }

    /** Ongeveer hoeveel slagen het kost om hier te liggen. */
    fun loss(meters: Double, spot: Coordinate): Double {
        // Bij een eigen punt liever te kort dan erlangs.
        if (!isOnGreen) return if (meters <= toGoal) (toGoal - meters) / 100 else (meters - toGoal) * 3 / 100
        val left = distance(spot, goal)
        val miss = if (contains(hole.green, spot)) 0.0 else if (meters > toGoal) 0.6 else 0.3
        return min(left, 20.0) / 40 + max(0.0, left - 20) / 150 + miss
    }

    val green = greenDistances(from, hole.green)
    val front = green.front ?: green.middle
    val back = green.back ?: green.middle
    fun place(meters: Double) = when {
        meters > back -> Advice.Place.Behind
        meters >= front -> Advice.Place.Side
        meters > front - 40 -> Advice.Place.Front
        else -> Advice.Place.Ahead((meters / 10).roundToInt() * 10)
    }

    val options = allowed.map { club ->
        val option = Option(club)
        val meters = reach(club)
        val isStraight = !isOnGreen || meters >= 0.85 * toGoal
        // Een goede slag, een mindere en een die net iets verder gaat.
        for ((part, chance) in listOf(1.0 to 0.5, 0.9 to 0.35, 1.05 to 0.15)) {
            val spot = spot(meters * part, isStraight)
            option.loss += chance * loss(meters * part, spot)
            val trouble = trouble(spot) ?: continue
            val cost = when (trouble) { Advice.Trouble.OUT_OF_BOUNDS -> 2.0; Advice.Trouble.WATER -> 1.6; Advice.Trouble.BUNKER -> 0.4 }
            option.dangers += chance * cost to Advice.Reason.Danger(trouble, place(meters * part))
            if (part == 1.0) option.risk = trouble
        }
        // En een die naar links of rechts gaat: hoe verder de club komt, hoe verder ernaast.
        val middle = bearing(from, spot(meters, isStraight))
        val side = if (meters >= front) Advice.Place.Side else Advice.Place.Along
        for ((degrees, chance) in listOf(-8.5 to 0.1, -4.0 to 0.2, 4.0 to 0.2, 8.5 to 0.1)) {
            val spot = point(meters, middle + degrees, from)
            if (isOut(spot)) option.dangers += chance * 2 to Advice.Reason.Danger(Advice.Trouble.OUT_OF_BOUNDS, side)
            else if (hole.hazards.any { it.kind == HazardKind.WATER && contains(it.outline, spot) })
                option.dangers += chance * 1.6 to Advice.Reason.Danger(Advice.Trouble.WATER, side)
        }
        if (club.name == "D" && (fairwayWidth(meters) ?: 20.0) < 20) option.dangers += 0.3 to Advice.Reason.NarrowFairway
        option
    }

    // Afronden, anders beslist een verschil ver achter de komma.
    fun best(total: (Option) -> Double) = options.minWith(compareBy({ (total(it) * 1000).roundToInt() }, { -it.club.meters }))
    val chosen = best { it.total }
    val carefree = best { it.loss }
    val club = chosen.club
    val danger = carefree.dangers.maxByOrNull { it.first }?.second.takeIf { carefree.club != club }
    val reason = when {
        targetReason != null -> targetReason
        club == byMeters -> null
        isInBunker -> Advice.Reason.InBunker
        danger != null -> danger
        byMeters.name == "D" && !isOnTee -> Advice.Reason.TeeOnly
        nearest == club -> null
        nearest.meters < club.meters -> Advice.Reason.ReachesGreen
        else -> Advice.Reason.StaysShort
    }
    return Advice(club, byMeters, reason, chosen.risk)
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
