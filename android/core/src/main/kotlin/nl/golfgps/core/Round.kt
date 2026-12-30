package nl.golfgps.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@Serializable
enum class Loop(val holes: IntRange) {
    @SerialName("a") A(1..9),
    @SerialName("b") B(10..18);

    val other: Loop get() = if (this == A) B else A

    companion object {
        /** De lus waar deze hole in ligt. */
        fun of(hole: Int) = if (hole <= 9) A else B
    }
}

data class Score(val strokes: Int, val par: Int) {
    val toPar: Int get() = strokes - par
}

/** Soort slag. Elke soort telt als één slag voor de score. */
@Serializable
enum class StrokeKind {
    @SerialName("plain") PLAIN,
    @SerialName("penalty") PENALTY,
    @SerialName("chip") CHIP,
    @SerialName("putt") PUTT,
}

/** Een medespeler, met een eigen tee en handicap. */
@Serializable
data class Partner(
    val name: String = "",
    val tee: Tee = Tee.YELLOW,
    val player: Player = Player(),
    val id: String = UUID.randomUUID().toString(),
    val strokes: Map<Int, Int> = emptyMap(),
    internal val kinds: Map<Int, List<StrokeKind>> = emptyMap(),
)

/** Een ronde verandert nooit zelf: elke functie geeft een nieuwe ronde terug. Bewaard in dezelfde vorm als op de iPhone. */
@Serializable
data class Round(
    val hole: Int,
    @Serializable(AppleDate::class) val startedOn: Instant,
    val tee: Tee,
    /** Slagen per hole. Een hole zonder slagen heeft geen sleutel. */
    val strokes: Map<Int, Int> = emptyMap(),
    /** De speler zoals die was tijdens deze ronde, voor de Stablefordpunten. */
    val player: Player? = null,
    @SerialName("full") val isFull: Boolean = false,
    /** De eerste versies hadden alleen Best Golf. */
    @SerialName("courseID") val course: String = "best-golf",
    /** Bij 18 holes: de helft waar je begint. */
    internal val firstLoop: Loop = Loop.A,
    @SerialName("mates") val partners: List<Partner> = emptyList(),
    /** Soort van de eerste slagen per hole, in volgorde. Slagen daarna zijn gewoon. */
    internal val kinds: Map<Int, List<StrokeKind>> = emptyMap(),
    /** Waar je stond bij de eerste slagen per hole, in volgorde. Alleen voor jezelf. `null` of te kort: niet gemeten. */
    internal val marks: Map<Int, List<Mark?>> = emptyMap(),
) {
    /** De ronde zoals die telt voor een speler: 0 ben je zelf, daarna komen de medespelers. */
    fun roundOf(seat: Int): Round {
        if (seat == 0) return copy(partners = emptyList())
        val mate = partners[seat - 1]
        return copy(partners = emptyList(), tee = mate.tee, player = mate.player, strokes = mate.strokes, kinds = mate.kinds, marks = emptyMap())
    }

    /** Holes waar iemand slagen heeft. */
    val playedHoles: Set<Int> get() = partners.fold(strokes.keys.toSet()) { holes, mate -> holes + mate.strokes.keys }

    val loop: Loop get() = Loop.of(hole)
    /** De holes in speelvolgorde. Vorige en volgende blijven hierbinnen. */
    val holes: List<Int> get() = if (isFull) firstLoop.holes + firstLoop.other.holes else loop.holes.toList()
    val canGoBack: Boolean get() = hole != holes.first()
    val canGoForward: Boolean get() = hole != holes.last()
    val nextHole: Int? get() = if (canGoForward) hole % 18 + 1 else null

    fun back(): Round = if (canGoBack) copy(hole = if (hole == 1) 18 else hole - 1) else this
    fun forward(): Round = copy(hole = nextHole ?: hole)
    fun select(hole: Int): Round = if (hole in 1..18) copy(hole = hole) else this
    fun continueWithOtherLoop(): Round = copy(hole = loop.other.holes.first)

    fun addStroke(kind: StrokeKind = StrokeKind.PLAIN, seat: Int = 0): Round {
        val before = roundOf(seat).strokes[hole] ?: 0
        val added = setStrokes(before + 1, seat)
        if (kind == StrokeKind.PLAIN) return added
        val known = roundOf(seat).kinds[hole].orEmpty()
        return added.setKinds(known + List(before - known.size) { StrokeKind.PLAIN } + kind, seat)
    }

    /** Haalt de laatste slag weg, ook als dat een strafslag, chip of putt was. */
    fun removeStroke(seat: Int = 0): Round = setStrokes((roundOf(seat).strokes[hole] ?: 0) - 1, seat)

    /** Slagen op deze hole. Nul of minder: nog niet gespeeld. */
    fun setStrokes(count: Int, seat: Int = 0): Round {
        val own = roundOf(seat)
        val new = if (count > 0) own.strokes + (hole to count) else own.strokes - hole
        val changed = if (seat == 0) copy(strokes = new).setMarks(hole, marks[hole].orEmpty().take(count.coerceAtLeast(0))) else changePartner(seat) { it.copy(strokes = new) }
        val known = own.kinds[hole].orEmpty()
        return if (known.size > count) changed.setKinds(known.take(count.coerceAtLeast(0)), seat) else changed
    }

    private fun setKinds(new: List<StrokeKind>, seat: Int): Round {
        val known = roundOf(seat).kinds
        val all = if (new.isEmpty()) known - hole else known + (hole to new)
        return if (seat == 0) copy(kinds = all) else changePartner(seat) { it.copy(kinds = all) }
    }

    /** Waar je stond bij deze slag, 0 is de eerste. */
    fun mark(hole: Int, stroke: Int): Mark? = marks[hole]?.getOrNull(stroke)

    /** Bewaart waar je stond bij een slag die al geteld is, of wijzigt de club. */
    fun setMark(hole: Int, stroke: Int, mark: Mark?): Round {
        if (stroke !in 0..<(strokes[hole] ?: 0)) return this
        val known = marks[hole].orEmpty()
        return setMarks(hole, (known + List((stroke + 1 - known.size).coerceAtLeast(0)) { null }).mapIndexed { index, old -> if (index == stroke) mark else old })
    }

    private fun setMarks(hole: Int, new: List<Mark?>): Round = copy(marks = if (new.all { it == null }) marks - hole else marks + (hole to new))

    private fun changePartner(seat: Int, change: (Partner) -> Partner) =
        copy(partners = partners.mapIndexed { index, mate -> if (index == seat - 1) change(mate) else mate })

    /** Hoeveel slagen van deze soort je zelf had: op één hole, of in de hele ronde. */
    fun count(kind: StrokeKind, onHole: Int? = null): Int =
        (if (onHole == null) kinds.values.flatten() else kinds[onHole].orEmpty()).count { it == kind }

    /** Totaal en score tegenover par, over de holes met slagen. */
    fun score(course: Course): Score =
        Score(strokes = strokes.values.sum(), par = course.holes.filter { it.number in strokes }.sumOf { it.par })

    fun isCurrent(now: Instant, zone: ZoneId): Boolean =
        startedOn.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()

    companion object {
        /** `isFull`: 18 holes, te beginnen met deze helft. */
        fun start(
            course: String, loop: Loop, isFull: Boolean = false, tee: Tee, player: Player? = null,
            partners: List<Partner> = emptyList(), on: Instant,
        ) = Round(
            hole = loop.holes.first, startedOn = Instant.ofEpochMilli(on.toEpochMilli()), tee = tee, player = player,
            isFull = isFull, course = course, firstLoop = loop, partners = partners,
        )
    }
}

/** Seconden sinds 1 januari 2001, zoals de iPhone-app een datum bewaart. */
internal object AppleDate : KSerializer<Instant> {
    private const val EPOCH_2001 = 978_307_200_000L
    override val descriptor = PrimitiveSerialDescriptor("AppleDate", PrimitiveKind.DOUBLE)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeDouble((value.toEpochMilli() - EPOCH_2001) / 1000.0)
    override fun deserialize(decoder: Decoder): Instant =
        Instant.ofEpochMilli(Math.round(decoder.decodeDouble() * 1000) + EPOCH_2001)
}
