package nl.golfgps.core

import kotlinx.serialization.Serializable

/** Alles wat de telefoon of het horloge naar de ander stuurt, als JSON. */
@Serializable
data class Packet(
    /** Alleen van de telefoon naar het horloge. */
    val phone: PhoneData? = null,
    val rounds: List<SharedRound> = emptyList(),
) {
    /**
     * Klaar om te versturen. Een bericht mag niet groter zijn dan 100 kB. Daarom gaan de plekken van je slagen alleen mee
     * met de nieuwste drie rondes. Is het dan nog te groot, dan blijven de oudste rondes weg: de ander houdt wat hij al had.
     */
    fun encode(): ByteArray {
        val sent = rounds.mapIndexed { index, shared -> if (index < 3) shared else shared.copy(round = shared.round.copy(marks = emptyMap()), hasMarks = false) }
        return (sent.size downTo 0).firstNotNullOf { count ->
            lenientJson.encodeToString(copy(rounds = sent.take(count))).toByteArray().takeIf { it.size <= MAX_BYTES || count == 0 }
        }
    }

    companion object {
        const val MAX_BYTES = 90_000

        /** Gooit een `IllegalArgumentException` als het bericht onleesbaar is. */
        fun decode(bytes: ByteArray): Packet = lenientJson.decodeFromString(bytes.decodeToString())
    }
}

/** Wat het horloge van de telefoon overneemt. */
@Serializable
data class PhoneData(
    val player: Player = Player(),
    val clubMeters: Map<String, Int> = emptyMap(),
    val bag: Bag = Bag(),
    /** Uit bij wedstrijden waar advies niet mag (golfregel 4.3a). */
    val showsClubs: Boolean = true,
    /** Uit: het advies kijkt alleen naar de afstand. */
    val showsCaddie: Boolean = true,
    /** Verplaatste vlag per hole van de lopende ronde. */
    val flags: Map<Int, Coordinate> = emptyMap(),
    /** De plus onthoudt ook waar je staat. */
    val measuresShots: Boolean = false,
) {
    /** Clubs in de tas met een bruikbare afstand, van ver naar dichtbij. */
    val clubs: List<Club>
        get() = clubMeters.filter { (name, meters) -> name in bag.clubs && meters in 1..400 }.map { Club(it.key, it.value) }
            .sortedByDescending { it.meters }
}

/** Een ronde zoals telefoon en horloge die uitwisselen. */
@Serializable
data class SharedRound(
    val round: Round,
    /** Wanneer je eigen slagen op een hole voor het laatst wijzigden, in milliseconden sinds 1970. */
    val changed: Map<Int, Long> = emptyMap(),
    /** De ronde is op een van de twee afgesloten of weggegooid. Weggooien gaat voor: anders komt een verwijderde ronde terug. */
    val end: End? = null,
    /** De plekken van je slagen horen erbij. Zonder dit zijn ze niet meegestuurd, en dan blijven die van de ander staan. */
    val hasMarks: Boolean = false,
) {
    @Serializable
    enum class End { FINISHED, DISCARDED }

    /** Dezelfde ronde na een wijziging op dit apparaat: onthoudt de tijd bij elke hole met andere slagen. */
    fun updated(new: Round, now: Long): SharedRound {
        val holes = (1..18).filter { round.strokes[it] != new.strokes[it] || round.kinds[it] != new.kinds[it] || round.marks[it] != new.marks[it] }
        return copy(round = new, changed = changed + holes.associateWith { now }, hasMarks = true)
    }

    fun isSameRound(other: SharedRound): Boolean = round.startedOn == other.round.startedOn && round.course == other.round.course

    /**
     * Voegt de slagen van het andere apparaat toe: per hole telt de laatste wijziging. Op welke hole je staat, blijft van dit apparaat.
     * Tee, handicap en medespelers komen van de telefoon: het horloge geeft `otherLeads` mee.
     */
    fun merged(other: SharedRound, otherLeads: Boolean = false): SharedRound {
        require(isSameRound(other)) { "Twee verschillende rondes" }
        var strokes = round.strokes
        var kinds = round.kinds
        // Bij precies dezelfde tijd tellen de meeste slagen, zodat beide apparaten op hetzelfde uitkomen.
        fun SharedRound.rank(hole: Int) = compareValuesBy(this, other, { it.changed[hole] ?: 0L }, { it.round.strokes[hole] ?: 0 })
        var marks = round.marks
        for (hole in other.changed.keys) {
            val rank = rank(hole)
            if (rank < 0) {
                strokes = other.round.strokes[hole]?.let { strokes + (hole to it) } ?: (strokes - hole)
                kinds = other.round.kinds[hole]?.let { kinds + (hole to it) } ?: (kinds - hole)
            }
            // De plekken horen bij de slagen die tellen. Heeft die kant ze niet, dan die van de ander, zo ver als er slagen zijn.
            val theirs = other.round.marks[hole].orEmpty()
            val ours = marks[hole].orEmpty()
            val kept = (if (rank < 0) theirs.takeIf { other.hasMarks } ?: ours else if (rank == 0) ours.ifEmpty { theirs } else ours.takeIf { hasMarks } ?: theirs)
                .take(strokes[hole] ?: 0)
            marks = if (kept.isEmpty()) marks - hole else marks + (hole to kept)
        }
        val times = (changed.keys + other.changed.keys).associateWith { maxOf(changed[it] ?: 0L, other.changed[it] ?: 0L) }
        val base = if (otherLeads) other.round else round
        return SharedRound(base.copy(hole = round.hole, strokes = strokes, kinds = kinds, marks = marks), times, listOfNotNull(end, other.end).maxOrNull(), hasMarks || other.hasMarks)
    }
}

/**
 * De laatste twintig rondes van beide apparaten samen, nieuwste eerst. Hooguit een ronde loopt nog: begint er op het ene apparaat
 * een nieuwe, dan is de oude op het andere ook afgesloten.
 */
fun mergeRounds(mine: List<SharedRound>, theirs: List<SharedRound>, otherLeads: Boolean = false): List<SharedRound> {
    val known = mine.map { own -> theirs.firstOrNull(own::isSameRound)?.let { own.merged(it, otherLeads) } ?: own }
    val all = (known + theirs.filter { new -> mine.none(new::isSameRound) }).sortedByDescending { it.round.startedOn }.take(20)
    return all.mapIndexed { index, shared -> if (index > 0 && shared.end == null) shared.copy(end = SharedRound.End.FINISHED) else shared }
}
