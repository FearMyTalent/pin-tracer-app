package nl.golfgps.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import nl.golfgps.core.Advice
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Fix
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Mark
import nl.golfgps.core.Packet
import nl.golfgps.core.PhoneData
import nl.golfgps.core.Reading
import nl.golfgps.core.Round
import nl.golfgps.core.SharedRound
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.Wind
import nl.golfgps.core.advice
import nl.golfgps.core.contains
import nl.golfgps.core.distance
import nl.golfgps.core.greenDistances
import nl.golfgps.core.isOnTee
import nl.golfgps.core.mergeRounds
import nl.golfgps.core.reading
import nl.golfgps.core.shot
import nl.golfgps.core.strokePlace
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** De laatst getikte slag, voor Slagen meten. `stroke` 0 is de eerste van de hole. */
private data class Tap(val hole: Int, val stroke: Int, val at: Instant, val isPlain: Boolean, val state: State = State.WAITS) {
    enum class State { WAITS, PLACED, MISSED }
}

/** Wat het afstandscherm toont bij de huidige gps-toestand. */
data class Display(
    /** Van waar gemeten wordt: de speler, of de tee. */
    val from: Coordinate? = null,
    /** Tot de vlag, of tot het midden van de green. */
    val toGo: Int? = null,
    val front: Int? = null,
    val back: Int? = null,
    val isFlag: Boolean = false,
    val club: String? = null,
    /** De club die alleen bij de meters past, als dat een andere is. */
    val byMeters: String? = null,
    /** Waarom het advies een andere club is. */
    val reason: String? = null,
    val withWind: Boolean = false,
    val note: String? = null,
    /** Waarom er vanaf de tee gemeten wordt, als er geen plek bekend is. */
    val missing: String? = null,
    val isStale: Boolean = false,
)

class Model(val courses: List<Course>, private val dir: File, private val clock: () -> Instant = Instant::now) {
    /** De laatste rondes, nieuwste eerst. De lopende heeft nog geen `end`. De andere bewaart het horloge voor de telefoon. */
    var rounds by mutableStateOf(load<List<SharedRound>>("rounds").orEmpty())
        private set
    private val current: SharedRound? get() = rounds.firstOrNull { it.end == null }
    /** De lopende ronde. */
    val round: Round? get() = current?.round
    /** Voorkeur voor de volgende ronde. */
    var tee by mutableStateOf(load<Tee>("tee") ?: Tee.YELLOW)
        private set
    var phone by mutableStateOf(load<PhoneData>("phone") ?: PhoneData())
        private set
    /** De telefoon stuurt de instellingen. Zonder telefoon zet je Slagen meten op het horloge zelf aan. */
    var isLinked by mutableStateOf(load<Boolean>("linked") == true)
        private set
    private var tap by mutableStateOf<Tap?>(null)
    var fix by mutableStateOf<Fix?>(null)
    var wind by mutableStateOf<Wind?>(null)
    /** Waarom er geen gps is, als de speler daar iets aan moet doen. */
    var problem by mutableStateOf<String?>(null)
    var now by mutableStateOf(clock())
        private set

    val course: Course get() = courses.firstOrNull { it.id == round?.course } ?: courses[0]
    val hole: Hole? get() = round?.let { course.holes[it.hole - 1] }

    init { tick() }

    fun tick() {
        now = clock()
        if (round?.isCurrent(now, ZoneId.systemDefault()) == false) finish()
        placeStroke()
    }

    /**
     * Of de gps aan moet. Bij een gedimd scherm (sinds `dimmedAt`) alleen nog tot de eerste goede meting: die duurt vaak langer dan
     * het scherm aan blijft. Na drie minuten stopt het zoeken, voor de batterij.
     */
    fun needsGps(dimmedAt: Instant?): Boolean {
        if (round == null || dimmedAt == null) return round != null
        if (tap?.state == Tap.State.WAITS) return true
        val isKnown = fix?.let { it.accuracy in 0.0..10.0 && Duration.between(it.time, dimmedAt).seconds < 60 } == true
        return !isKnown && Duration.between(dimmedAt, now).seconds < 180
    }

    fun choose(tee: Tee) {
        this.tee = tee
        save("tee", tee)
    }

    /** De voorkeurstee, of geel op een baan die deze kleur niet heeft. */
    fun tee(course: Course): Tee = if (tee in course.tees) tee else Tee.YELLOW

    fun start(course: Course, loop: Loop, isFull: Boolean) {
        finish()
        now = clock()
        keep(mergeRounds(listOf(SharedRound(Round.start(course.id, loop, isFull, tee(course), phone.player, on = now))), rounds))
    }

    fun change(change: (Round) -> Round) {
        // Loopt de klok van de telefoon iets voor, dan is deze wijziging toch de laatste.
        val time = maxOf(clock().toEpochMilli(), (current?.changed?.values?.maxOrNull() ?: 0) + 1)
        keep(rounds.map { if (it.end == null) it.updated(change(it.round), time) else it })
    }

    // MARK: Slagen

    /** Telt een slag. Met Slagen meten aan onthoudt de ronde ook waar je staat, en bij een gewone slag met welke club. */
    fun addStroke(kind: StrokeKind = StrokeKind.PLAIN) {
        change { it.addStroke(kind) }
        val round = round ?: return
        tap = if (phone.measuresShots && kind != StrokeKind.PENALTY) {
            Tap(round.hole, (round.strokes[round.hole] ?: 1) - 1, clock(), kind == StrokeKind.PLAIN)
        } else null
        placeStroke()
    }

    fun removeStroke() {
        change { it.removeStroke() }
        tap = null
    }

    /** Na het dimmen start de gps opnieuw. Daarom wacht een slag tot 15 seconden op een goede plek. */
    fun placeStroke() {
        val tap = tap?.takeIf { it.state == Tap.State.WAITS } ?: return
        val round = round
        // Andere hole, of slagen van de telefoon erbij: dan hoort de plek nergens meer bij.
        if (round?.hole != tap.hole || round.strokes[tap.hole] != tap.stroke + 1) {
            this.tap = null
            return
        }
        val place = strokePlace(fix, tap.at, course)
        if (Duration.between(tap.at, clock()).seconds >= 15) {
            this.tap = tap.copy(state = Tap.State.MISSED)
        } else if (place != null) {
            val hole = course.holes[tap.hole - 1]
            val club = if (tap.isPlain && phone.showsClubs) advise(place, hole, round, tap.stroke)?.club?.name else null
            this.tap = tap.copy(state = Tap.State.PLACED)
            change { it.setMark(tap.hole, tap.stroke, Mark(place, club)) }
        }
    }

    /** Hoe het meten ging, tot een minuut na de tik. Daarna staan daar weer je punten. */
    fun shotText(): String? {
        val tap = tap?.takeIf { it.hole == round?.hole && Duration.between(it.at, now).seconds < 60 } ?: return null
        if (tap.state == Tap.State.WAITS) return "zoekt gps"
        if (tap.state == Tap.State.MISSED) return "niet gemeten"
        val from = round?.mark(tap.hole, tap.stroke - 1) ?: return null
        val to = round?.mark(tap.hole, tap.stroke) ?: return null
        val meters = distance(from.place, to.place).roundToInt()
        val shot = round?.shot(tap.hole, tap.stroke - 1)
        return when {
            // Dichterbij zegt de gps te weinig.
            meters < 20 -> null
            shot == null -> "$meters m"
            shot.counts(phone.clubMeters[shot.club]) -> "$meters m met ${shot.club}"
            else -> "$meters m, telt niet"
        }
    }

    /** De plek van je laatste slag, als je daar een club bij kunt kiezen. Op de green sla je geen afstand meer. */
    val lastMark: Mark?
        get() {
            val round = round?.takeIf { phone.measuresShots && clubNames.isNotEmpty() } ?: return null
            val stroke = (round.strokes[round.hole] ?: 0) - 1
            val mark = round.mark(round.hole, stroke) ?: return null
            val isPlain = mark.club != null || tap?.let { it.isPlain && it.hole == round.hole && it.stroke == stroke } == true
            return mark.takeIf { isPlain && !contains(course.holes[round.hole - 1].green, it.place) }
        }

    /** Clubs in de tas, van ver naar dichtbij. Clubs zonder ingevulde afstand staan onderaan. */
    val clubNames: List<String> get() = (phone.bag.clubs - "P").sortedWith(compareBy({ -(phone.clubMeters[it] ?: 0) }, { it }))

    fun chooseClub(name: String) {
        val mark = lastMark ?: return
        change { it.setMark(it.hole, (it.strokes[it.hole] ?: 0) - 1, mark.copy(club = name)) }
    }

    fun measureShots(isOn: Boolean) {
        keep(phone.copy(measuresShots = isOn))
        tap = null
    }

    private fun keep(new: List<SharedRound>) {
        if (new == rounds) return
        rounds = new
        save("rounds", new)
    }

    /** Sluit de ronde af. De telefoon zet hem bij de eerdere rondes. */
    fun finish() {
        if (round == null) return
        keep(rounds.map { if (it.end == null) it.copy(end = SharedRound.End.FINISHED) else it })
        leave()
    }

    /** De vlaggen en de wind hoorden bij de vorige ronde. */
    private fun leave() {
        keep(phone.copy(flags = emptyMap()))
        wind = null
    }

    private fun keep(new: PhoneData) {
        if (new == phone) return
        phone = new
        save("phone", new)
    }

    /** Neemt over wat de telefoon stuurt. Per hole telt de laatste wijziging. */
    fun receive(packet: Packet) {
        val before = current
        keep(mergeRounds(rounds, packet.rounds, otherLeads = true))
        val now = current
        if (before != null && now?.isSameRound(before) != true) leave()
        val data = packet.phone ?: return
        if (!isLinked) {
            isLinked = true
            save("linked", true)
        }
        // Een vlag telt alleen als de telefoon met dezelfde ronde bezig is.
        val isTogether = now != null && packet.rounds.any { it.end == null && it.isSameRound(now) }
        keep(if (isTogether) data else data.copy(flags = emptyMap()))
        // Een lopende ronde telt meteen met de nieuwe handicap, net als op de telefoon.
        change { it.copy(player = data.player) }
    }

    private fun advise(place: Coordinate, hole: Hole, round: Round, strokes: Int): Advice? = advice(
        place, hole, phone.clubs, wind, phone.flags[hole.number],
        isOnTee = hole.tees[round.tee]?.let { isOnTee(place, it, strokes) } ?: false, isCaddie = phone.showsCaddie,
    )

    fun display(): Display {
        val round = round ?: return Display()
        val hole = course.holes[round.hole - 1]
        val reading = if (problem == null) reading(fix, now, course) else Reading.Searching(null)
        val age = fix?.let { Duration.between(it.time, now).seconds } ?: 0
        val tee = hole.tees[round.tee] ?: hole.line.first()
        val place = when (reading) {
            // In een minuut loop je 80 meter: een oudere plek zegt niets meer.
            is Reading.Searching -> reading.last?.takeIf { age <= 60 }
            Reading.Away -> null
            else -> reading.origin(tee)
        }
        val from = place ?: tee

        val green = greenDistances(from, hole.green)
        val flag = phone.flags[round.hole]
        val isStale = place != null && (reading is Reading.Searching || reading is Reading.Poor)
        val advice = if (isStale || place == null || !phone.showsClubs) null
        else advise(from, hole, round, round.strokes[round.hole] ?: 0)
        return Display(
            from = from,
            toGo = flag?.let { distance(from, it).roundToInt() } ?: green.middle,
            front = green.front, back = green.back, isFlag = flag != null,
            club = advice?.club?.name, byMeters = advice?.byMeters?.name?.takeIf { it != advice.club.name }, reason = advice?.text, withWind = wind != null, isStale = isStale,
            missing = if (place == null && reading != Reading.Away) problem ?: "zoekt gps" else null,
            note = when {
                place == null -> "vanaf tee ${round.tee.label.lowercase()}"
                age > 10 -> "$age s oud"
                reading is Reading.Approximate -> "± ${reading.meters} m"
                reading is Reading.Poor -> "± ${reading.meters} m"
                else -> null
            },
        )
    }

    private inline fun <reified T> save(name: String, value: T) {
        val file = File(dir, "$name.json")
        try {
            // Eerst helemaal wegschrijven, dan pas vervangen: valt het horloge uit, dan blijft de vorige versie heel.
            val new = File(dir, "$name.new")
            new.outputStream().use {
                it.write(json.encodeToString(value).toByteArray())
                it.fd.sync()
            }
            if (!new.renameTo(file)) throw IOException("Kan $name niet vervangen")
        } catch (error: IOException) {
            // Geheugen vol: doortellen kan, en de volgende slag probeert het opnieuw.
            System.err.println("Bewaren mislukt: $error")
        }
    }

    private inline fun <reified T> load(name: String): T? {
        val file = File(dir, "$name.json")
        if (!file.exists()) return null
        return try {
            json.decodeFromString<T>(file.readText())
        } catch (error: SerializationException) {
            // Onleesbaar na een update: bewaar het origineel voordat het overschreven wordt.
            file.renameTo(File(dir, "$name.unreadable"))
            null
        }
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true }
        val COURSES = listOf("best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij")
    }
}

val Tee.label: String
    get() = when (this) {
        Tee.WHITE -> "Wit"
        Tee.YELLOW -> "Geel"
        Tee.BLUE -> "Blauw"
        Tee.RED -> "Rood"
        Tee.ORANGE -> "Oranje"
    }
