package nl.golfgps.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Fix
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Packet
import nl.golfgps.core.PhoneData
import nl.golfgps.core.Reading
import nl.golfgps.core.Round
import nl.golfgps.core.SharedRound
import nl.golfgps.core.Tee
import nl.golfgps.core.Wind
import nl.golfgps.core.advice
import nl.golfgps.core.distance
import nl.golfgps.core.greenDistances
import nl.golfgps.core.mergeRounds
import nl.golfgps.core.reading
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Wat het afstandscherm toont bij de huidige gps-toestand. */
data class Display(
    /** Tot de vlag, of tot het midden van de green. */
    val toGo: Int? = null,
    val front: Int? = null,
    val back: Int? = null,
    val isFlag: Boolean = false,
    val club: String? = null,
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
    }

    /**
     * Of de gps aan moet. Bij een gedimd scherm (sinds `dimmedAt`) alleen nog tot de eerste goede meting: die duurt vaak langer dan
     * het scherm aan blijft. Na drie minuten stopt het zoeken, voor de batterij.
     */
    fun needsGps(dimmedAt: Instant?): Boolean {
        if (round == null || dimmedAt == null) return round != null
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
        // Een vlag telt alleen als de telefoon met dezelfde ronde bezig is.
        val isTogether = now != null && packet.rounds.any { it.end == null && it.isSameRound(now) }
        keep(if (isTogether) data else data.copy(flags = emptyMap()))
        // Een lopende ronde telt meteen met de nieuwe handicap, net als op de telefoon.
        change { it.copy(player = data.player) }
    }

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
        else advice(from, hole, phone.clubs, wind, flag)
        return Display(
            toGo = flag?.let { distance(from, it).roundToInt() } ?: green.middle,
            front = green.front, back = green.back, isFlag = flag != null,
            club = advice?.club?.name, withWind = wind != null, isStale = isStale,
            missing = if (place == null && reading != Reading.Away) problem ?: "zoekt gps" else null,
            note = when {
                place == null -> "vanaf tee ${round.tee.label.lowercase()}"
                age > 10 -> "$age s geleden"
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
