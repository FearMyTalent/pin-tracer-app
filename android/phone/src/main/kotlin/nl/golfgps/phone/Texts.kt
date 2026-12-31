package nl.golfgps.phone

import nl.golfgps.core.Course
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Round
import nl.golfgps.core.Score
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.points
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val dutch: Locale = Locale.forLanguageTag("nl-NL")

fun dateText(date: Instant, pattern: String): String = DateTimeFormatter.ofPattern(pattern, dutch).format(date.atZone(ZoneId.systemDefault()))

val Tee.label: String
    get() = when (this) {
        Tee.WHITE -> "Wit"
        Tee.YELLOW -> "Geel"
        Tee.BLUE -> "Blauw"
        Tee.RED -> "Rood"
        Tee.ORANGE -> "Oranje"
    }

fun Course.label(loop: Loop): String {
    val isFirst = loop == Loop.A
    return when {
        id == "best-golf" -> if (isFirst) "Lus A" else "Lus B"
        id == "haverleij" || id == "loonsche-duynen" -> if (isFirst) "Gele lus" else "Rode lus"
        isPlayedTwice -> if (isFirst) "Eerste keer rond" else "Tweede keer rond"
        else -> if (isFirst) "Eerste 9" else "Tweede 9"
    }
}

fun Course.label(round: Round): String = if (round.isFull) "18 holes" else label(round.loop)

/** "1 punt" of "17 punten". */
fun pointsText(points: Int): String = if (points == 1) "1 punt" else "$points punten"

fun handicapText(handicap: Double): String = String.format(dutch, "%.1f", handicap)

/** Leest "18,4" of "18.4". `null` als het geen handicap van 0 tot en met 54 is. */
fun readHandicap(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..54.0 }

/** "+4", "-1" of "par". */
val Score.toParText: String get() = if (toPar == 0) "par" else if (toPar > 0) "+$toPar" else "$toPar"

fun toParText(hole: Hole, round: Round): String = round.strokes[hole.number]?.let { Score(it, hole.par).toParText }.orEmpty()

/** De ronde per speler, jijzelf eerst. */
val Round.seats: List<Round> get() = (0..partners.size).map(::roundOf)
val Round.names: List<String> get() = listOf("Ik") + partners.map { it.name }

/** Lussen met slagen, en tijdens het spelen ook de lus waar je nu bent. */
fun Round.loops(withCurrent: Boolean = false): List<Loop> =
    Loop.entries.filter { loop -> isFull || (withCurrent && loop == this.loop) || playedHoles.any { it in loop.holes } }

/** Een regel onder de scorekaart, met een waarde per speler. */
class Total(val title: String, val values: List<String>)

fun Int?.orDash(): String = this?.toString() ?: "–"

fun Round.totals(course: Course): List<Total> {
    val points = seats.map { it.points(course) }
    return listOfNotNull(
        Total("Slagen", seats.map { if (it.strokes.isEmpty()) "–" else "${it.score(course).strokes}" }),
        Total("T.o.v. par", seats.map { if (it.strokes.isEmpty()) "–" else it.score(course).toParText }),
        if (points.any { it != null }) Total("Punten", points.map { it.orDash() }) else null,
    )
}

/** Extra kolommen op de kaart van een speler: wat aan staat bij de instellingen, en wat in deze ronde geteld is. */
fun Round.kindColumns(showsPenalties: Boolean, showsPutts: Boolean): List<StrokeKind> = listOfNotNull(
    StrokeKind.PENALTY.takeIf { showsPenalties || count(it) > 0 },
    StrokeKind.CHIP.takeIf { showsPutts || count(it) > 0 },
    StrokeKind.PUTT.takeIf { showsPutts || count(it) > 0 },
)

/** Gouden regel onder de kaart van een speler, vanaf de kolom Par. Par telt alleen de gespeelde holes. */
class CardTotal(round: Round, course: Course, hasPoints: Boolean, kinds: List<StrokeKind>) {
    private val score = round.score(course).takeIf { round.strokes.isNotEmpty() }
    private val points = round.points(course)
    private val counts = kinds.map { it to if (score == null) null else round.count(it) }

    val cells = listOf(score?.par.orDash(), score?.strokes.orDash(), score?.toParText ?: "–") + if (hasPoints) listOf("", points.orDash()) else emptyList()
    val kindCells = counts.map { it.second.orDash() }
    /** Wat een schermlezer voorleest. */
    val label = if (score == null) "Totaal: nog geen slagen" else "Totaal: " + (
        listOf("par ${score.par}", "${score.strokes} slagen", "ten opzichte van par ${score.toParText}") +
            listOfNotNull(points?.takeIf { hasPoints }?.let(::pointsText)) +
            counts.map { (kind, count) ->
                when (kind) {
                    StrokeKind.CHIP -> "$count chips"
                    StrokeKind.PUTT -> "$count putts"
                    else -> "$count strafslagen"
                }
            }
        ).joinToString()
}

/** Strafslagen, chips en putts, met een waarde per speler. Alleen de soorten die iemand heeft geteld. */
fun kindTotals(seats: List<Round>): List<Total> =
    listOf("Strafslagen" to StrokeKind.PENALTY, "Chips" to StrokeKind.CHIP, "Putts" to StrokeKind.PUTT)
        .filter { (_, kind) -> seats.any { it.count(kind) > 0 } }
        .map { (title, kind) -> Total(title, seats.map { "${it.count(kind)}" }) }
