package nl.golfgps.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import nl.golfgps.core.Bag
import nl.golfgps.core.Club
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Fix
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Player
import nl.golfgps.core.Reading
import nl.golfgps.core.Round
import nl.golfgps.core.Tee
import nl.golfgps.core.Wind
import nl.golfgps.core.advice
import nl.golfgps.core.distance
import nl.golfgps.core.greenDistances
import nl.golfgps.core.reading
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Wat het horloge van de telefoon overneemt. Zonder telefoon: geen clubadvies en geen punten. */
@Serializable
data class PhoneData(
    val player: Player = Player(),
    val clubMeters: Map<String, Int> = emptyMap(),
    val bag: Bag = Bag(),
    /** Uit bij wedstrijden waar advies niet mag (golfregel 4.3a). */
    val showsClubs: Boolean = true,
    /** Verplaatste vlag per hole van de lopende ronde. */
    val flags: Map<Int, Coordinate> = emptyMap(),
) {
    val clubs: List<Club>
        get() = clubMeters.filter { (name, meters) -> name in bag.clubs && meters in 1..400 }.map { Club(it.key, it.value) }
}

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
    val isStale: Boolean = false,
)

class Model(val courses: List<Course>, private val dir: File, private val clock: () -> Instant = Instant::now) {
    var round by mutableStateOf(load<Round>("round"))
        private set
    /** Afgesloten rondes, nieuwste eerst. Het horloge toont ze niet, maar bewaart ze voor de telefoon. */
    var history = load<List<Round>>("history").orEmpty()
        private set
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

    fun choose(tee: Tee) {
        this.tee = tee
        save("tee", tee)
    }

    /** De voorkeurstee, of geel op een baan die deze kleur niet heeft. */
    fun tee(course: Course): Tee = if (tee in course.tees) tee else Tee.YELLOW

    fun start(course: Course, loop: Loop, isFull: Boolean) {
        finish()
        now = clock()
        round = Round.start(course.id, loop, isFull, tee(course), phone.player, on = now)
        save("round", round)
    }

    fun change(change: (Round) -> Round) {
        round = round?.let(change)
        save("round", round)
    }

    /** Bewaart de ronde. Zonder slagen valt er niets te bewaren. */
    fun finish() {
        val ended = round ?: return
        // Viel de app precies tussen deze twee stappen uit, dan staat de ronde er al.
        if (ended.playedHoles.isNotEmpty() && history.none { it.startedOn == ended.startedOn }) {
            history = listOf(ended) + history
            save("history", history)
        }
        round = null
        save("round", round)
        receive(phone.copy(flags = emptyMap()))
        wind = null
    }

    /** Een lopende ronde telt meteen met de nieuwe handicap, net als op de telefoon. */
    fun receive(data: PhoneData) {
        phone = data
        save("phone", data)
        if (round != null && round?.player != data.player) change { it.copy(player = data.player) }
    }

    fun display(): Display {
        val round = round ?: return Display()
        val hole = course.holes[round.hole - 1]
        problem?.let { return Display(note = it) }
        val reading = reading(fix, now, course)
        val age = fix?.let { Duration.between(it.time, now).seconds } ?: 0
        val from = when (reading) {
            // In een minuut loop je 80 meter: een oudere plek zegt niets meer.
            is Reading.Searching -> reading.last?.takeIf { age <= 60 }
            else -> reading.origin(hole.tees[round.tee] ?: hole.line.first())
        } ?: return Display(note = "Zoekt gps")

        val green = greenDistances(from, hole.green)
        val flag = phone.flags[round.hole]
        val isStale = reading is Reading.Searching || reading is Reading.Poor
        val advice = if (isStale || reading == Reading.Away || !phone.showsClubs) null
        else advice(from, hole, phone.clubs, wind, flag)
        return Display(
            toGo = flag?.let { distance(from, it).roundToInt() } ?: green.middle,
            front = green.front, back = green.back, isFlag = flag != null,
            club = advice?.club?.name, withWind = wind != null, isStale = isStale,
            note = when {
                reading == Reading.Away -> "vanaf tee ${round.tee.label.lowercase()}"
                age > 10 -> "$age s geleden"
                reading is Reading.Approximate -> "± ${reading.meters} m"
                reading is Reading.Poor -> "± ${reading.meters} m"
                else -> null
            },
        )
    }

    private inline fun <reified T> save(name: String, value: T?) {
        val file = File(dir, "$name.json")
        try {
            if (value == null) {
                file.delete()
                return
            }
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
