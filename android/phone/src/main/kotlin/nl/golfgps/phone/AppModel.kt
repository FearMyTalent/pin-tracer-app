package nl.golfgps.phone

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import nl.golfgps.core.Bag
import nl.golfgps.core.Club
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Mark
import nl.golfgps.core.Packet
import nl.golfgps.core.Partner
import nl.golfgps.core.PhoneData
import nl.golfgps.core.Player
import nl.golfgps.core.Reading
import nl.golfgps.core.Round
import nl.golfgps.core.SharedRound
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.advice
import nl.golfgps.core.isAtGreen
import nl.golfgps.core.isAtNextTee
import nl.golfgps.core.isOnTee
import nl.golfgps.core.mergeRounds
import nl.golfgps.core.reading
import nl.golfgps.core.rounded
import nl.golfgps.core.shots
import nl.golfgps.core.strokePlace
import java.time.Instant
import java.time.ZoneId

/** Blijft bestaan zolang de app draait, ook als Android het scherm opnieuw maakt. */
class PinTracerApp : Application() {
    val model by lazy { AppModel(this) }
}

class AppModel(context: Context) {
    // De baanbestanden zitten in de app en zijn getest: zonder die bestanden is er geen app.
    val courses: List<Course> = listOf("best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij").map { id ->
        Course.parse(context.assets.open("courses/$id.geojson").bufferedReader().use { it.readText() })
    }
    val location = LocationSource(context)
    val weather = Weather()
    private val store = context.getSharedPreferences("pintracer", Context.MODE_PRIVATE)

    /** De laatste rondes, zoals het horloge die ook heeft. De lopende heeft nog geen `end`. */
    private var shared by store.saved("shared") { emptyList<SharedRound>() }
    private val current: SharedRound? get() = shared.firstOrNull { it.end == null }
    /** De lopende ronde. */
    val round: Round? get() = current?.round
    var history by store.saved("history") { emptyList<Round>() }
        private set
    /** Voorkeur voor de volgende ronde. */
    var tee by store.saved("tee") { Tee.YELLOW }
    /** Slagafstand per korte clubnaam. */
    var clubMeters by store.saved("clubs") { emptyMap<String, Int>() }
    /** Clubs in de tas. Alleen die doen mee op de kaart en in het advies. */
    var bag by store.saved("bag") { Bag.of(listOf("P")) }
    private var savedPlayer by store.saved("player") { Player() }
    /** Medespelers van eerdere rondes, om weer aan te vinken. */
    var partners by store.saved("partners") { emptyList<Partner>() }
    /** Per baan en hole, zie `noteKey`. */
    private var notes by store.saved("notes") { emptyMap<String, String>() }
    /** Banen die bovenaan het beginscherm staan. */
    var pinned by store.saved("pinned") { emptyList<String>() }
        private set
    /** Waar de vlag vandaag staat, per hole van deze ronde. */
    private var flags by store.saved("flags") { emptyMap<Int, Coordinate>() }

    var showsBunkers by store.saved("showsBunkers") { true }
    var showsWater by store.saved("showsWater") { true }
    var showsLines by store.saved("showsLines") { true }
    var showsHazards by store.saved("showsHazards") { false }
    var showsClubs by store.saved("showsClubs") { true }
    var showsWind by store.saved("showsWind") { true }
    /** Uit: het advies kijkt alleen naar de afstand. */
    var showsCaddie by store.saved("showsCaddie") { true }
    var showsSlope by store.saved("showsSlope") { true }
    var showsPenalties by store.saved("showsPenalties") { true }
    var showsPutts by store.saved("showsPutts") { false }
    /** De plus onthoudt ook waar je staat. */
    var measuresShots by store.saved("measuresShots") { false }
    /** Alleen het getal, de slagen en de scorekaart. */
    var showsSimple by store.saved("showsSimple") { false }

    /** Korte naam van de club waarvan het bereik op de kaart staat. */
    var club by mutableStateOf<String?>(null)
    var target by mutableStateOf<Coordinate?>(null)
    /** Met een dubbeltik vastgezet: hier staat de speler, wat de gps ook zegt. */
    var spot by mutableStateOf<Coordinate?>(null)
        private set
    var following by mutableStateOf(true)
    /** Alleen de green in beeld. */
    var closeUp by mutableStateOf(false)
    var now: Instant by mutableStateOf(Instant.now())
        private set
    /** De speler staat bij de volgende tee: vraag of hij verder wil. */
    var asksForNextHole by mutableStateOf(false)
        private set
    /** De laatste slag, voor de balk boven de knoppen. */
    var shotNote by mutableStateOf<ShotNote?>(null)
        private set
    private var tappedAt = Instant.MIN
    /** Het punt waar de laatste slag naartoe ging. */
    private var aimedAt: Coordinate? = null
    private var wasAtGreen = false
    /** Holes waar de speler niet verder wilde: daar vraagt de app het niet nog een keer. */
    private var stays = emptySet<Int>()

    // Midden in een ronde ga je direct verder op de hole.
    private var holeIsOpen by mutableStateOf(round != null)
    /** Het holescherm staat open. Zonder dit staat een lopende ronde klaar op het beginscherm. */
    var isPlaying: Boolean
        get() = holeIsOpen
        set(value) {
            holeIsOpen = value
            // Het holescherm begint altijd bij de hole, ook als je de kaart eerder had verschoven.
            following = true
        }

    /** Een lopende ronde telt meteen met de nieuwe handicap. Eerdere rondes houden hun punten. */
    var player: Player
        get() = savedPlayer
        set(value) {
            savedPlayer = value
            score { it.copy(player = value) }
        }

    fun start(loop: Loop, isFull: Boolean = false, on: Course, with: List<Partner> = emptyList()) {
        finish()
        stays = emptySet()
        val round = Round.start(
            course = on.id, loop = loop, isFull = isFull, tee = teeOn(on), player = player,
            partners = with.map { it.copy(tee = teeOn(on, it.tee)) }, on = Instant.now(),
        )
        shared = mergeRounds(listOf(SharedRound(round)), shared)
        isPlaying = true
    }

    fun courseOf(round: Round?): Course = courses.firstOrNull { it.id == round?.course } ?: courses[0]

    fun togglePin(course: Course) {
        pinned = if (course.id in pinned) pinned - course.id else pinned + course.id
    }

    val pinnedCourses: List<Course> get() = pinned.mapNotNull { id -> courses.firstOrNull { it.id == id } }
    val otherCourses: List<Course> get() = courses.filter { it.id !in pinned }

    /** De voorkeurstee, of geel op een baan die deze kleur niet heeft. */
    fun teeOn(course: Course, tee: Tee = this.tee): Tee = if (tee in course.tees) tee else Tee.YELLOW

    /** Notitie bij de hole van de lopende ronde. Leeg: geen notitie. */
    var note: String
        get() = noteKey?.let { notes[it] }.orEmpty()
        set(value) {
            val key = noteKey ?: return
            val text = value.trim()
            notes = if (text.isEmpty()) notes - key else notes + (key to text)
        }

    // Bij een tweede keer rond is het dezelfde hole.
    private val noteKey: String?
        get() = round?.let { "${course.id}/${if (course.isPlayedTwice) (it.hole - 1) % 9 + 1 else it.hole}" }

    /** `null`: de speler heeft de vlag niet verplaatst, dan staat hij in het midden van de green. */
    var flag: Coordinate?
        get() = round?.let { flags[it.hole] }
        set(value) {
            val hole = round?.hole ?: return
            flags = if (value == null) flags - hole else flags + (hole to value)
        }

    /** Wijzigt de slagen, en laat de hole verder staan zoals hij staat. */
    fun score(change: (Round) -> Round) {
        val old = current ?: return
        val new = old.updated(change(old.round), System.currentTimeMillis())
        shared = shared.map { if (it === old) new else it }
    }

    /** Een slag erbij. Met slagen meten aan onthoudt de app ook waar je staat. */
    fun addStroke(kind: StrokeKind, seat: Int) {
        score { it.addStroke(kind, seat) }
        if (seat != 0) return
        aimedAt = target
        // Na je slag geldt weer de green.
        if (kind != StrokeKind.PENALTY) target = null
        if (!measuresShots) return
        if (kind == StrokeKind.PENALTY) {
            if (shotNote?.state == ShotNote.State.WAITING) shotNote = null
            return
        }
        val round = round ?: return
        tappedAt = Instant.now()
        shotNote = ShotNote(round.hole, round.strokes.getValue(round.hole) - 1, kind == StrokeKind.PLAIN, ShotNote.State.WAITING)
        findPlace()
    }

    /** Zet het aantal slagen, ook lager. Zonder plek, dus de keten van gemeten slagen stopt hier. */
    fun setStrokes(count: Int, seat: Int) {
        score { it.setStrokes(count, seat) }
        if (seat == 0) shotNote = null
    }

    /** Net uit je zak heeft de telefoon nog geen goede plek: dan wacht de app er 10 seconden op. */
    private fun findPlace() {
        val note = shotNote?.takeIf { it.state == ShotNote.State.WAITING } ?: return
        val place = spot?.rounded() ?: if (location.problem == null) strokePlace(location.fix, tappedAt, course) else null
        val state = when {
            place != null -> ShotNote.State.MEASURED
            location.problem == null && reading == Reading.Away -> ShotNote.State.AWAY
            location.problem != null || Instant.now() > tappedAt.plusSeconds(10) -> ShotNote.State.FAILED
            else -> return
        }
        if (place != null) score { it.setMark(note.hole, note.stroke, Mark(place, if (note.isPlain) advisedClub(place, note.stroke) else null)) }
        shotNote = note.copy(state = state)
    }

    private fun advisedClub(place: Coordinate, strokes: Int): String? {
        val hole = hole?.takeIf { showsClubs } ?: return null
        val isOnTee = hole.tees[round?.tee]?.let { isOnTee(place, it, strokes) } ?: false
        return advice(place, hole, clubs, if (showsWind) weather.wind(course, now) else null, flag, aimedAt, isOnTee, showsCaddie)?.club?.name
    }

    /** Je sloeg met een andere club dan het advies. */
    fun chooseClub(note: ShotNote, club: String) =
        score { round -> round.setMark(note.hole, note.stroke, round.mark(note.hole, note.stroke)?.copy(club = club)) }

    /** Alle gemeten slagen per club, de nieuwste eerst. */
    fun shotsPerClub(): Map<String, List<StoredShot>> =
        (listOfNotNull(round) + history).flatMap { round -> round.shots().map { StoredShot(round, it) } }.groupBy { it.shot.club }

    /** Een foute slag telt niet meer mee. De slag ervoor eindigt nog wel op deze plek. */
    fun forgetShot(stored: StoredShot) {
        fun isSame(round: Round) = round.startedOn == stored.round.startedOn && round.course == stored.round.course
        fun change(round: Round) = round.setMark(stored.shot.hole, stored.shot.stroke, round.mark(stored.shot.hole, stored.shot.stroke)?.copy(club = null))
        shared = shared.map { if (isSame(it.round)) it.updated(change(it.round), System.currentTimeMillis()) else it }
        history = history.map { if (isSame(it)) change(it) else it }
    }

    /** Wijzigt de ronde en toont de hole van die ronde opnieuw. */
    fun show(change: (Round) -> Round) {
        score(change)
        resetView()
    }

    private fun resetView() {
        target = null
        spot = null
        club = null
        following = true
        closeUp = false
        wasAtGreen = false
        asksForNextHole = false
        shotNote = null
    }

    fun stay() {
        round?.let { stays = stays + it.hole }
        asksForNextHole = false
    }

    /**
     * Vraagt pas bij de volgende tee, en alleen als deze hole gespeeld lijkt: de speler was op de green of heeft slagen ingevuld.
     * Alleen de green is niet genoeg, want met de telefoon in je zak meet de app niet.
     */
    private fun isAtNextTee(): Boolean {
        val round = round ?: return false
        val hole = hole ?: return false
        val next = round.nextHole ?: return false
        val tee = course.holes[next - 1].tees[round.tee] ?: return false
        if (!isPlaying || spot != null || round.hole in stays) return false
        val place = when (val reading = reading) {
            is Reading.Good -> reading.position
            is Reading.Approximate -> reading.position
            else -> return false
        }
        if (isAtGreen(place, hole)) wasAtGreen = true
        return (wasAtGreen || round.hole in round.playedHoles) && isAtNextTee(place, tee, hole)
    }

    fun lock(place: Coordinate) {
        spot = place
        following = true
    }

    fun unlock() {
        spot = null
        following = true
    }

    fun resetGps() {
        unlock()
        location.restart()
    }

    /** Bewaart de ronde bij de eerdere rondes. Zonder slagen valt er niets te bewaren. */
    fun finish() = end(SharedRound.End.FINISHED)

    /** Gooit de lopende ronde weg, ook de slagen. */
    fun discard() = end(SharedRound.End.DISCARDED)

    private fun end(how: SharedRound.End) {
        adopt(shared.map { if (it.end == null) it.copy(end = how) else it })
        leave()
    }

    /** Terug naar het beginscherm, zonder lopende ronde. */
    private fun leave() {
        flags = emptyMap()
        resetView()
        isPlaying = false
    }

    /** Verwijdert een eerdere ronde. Ook het horloge haalt hem dan niet meer terug. */
    fun forget(round: Round) {
        shared = shared.map { if (it.round.startedOn == round.startedOn) it.copy(end = SharedRound.End.DISCARDED) else it }
        history -= round
    }

    /** Neemt de rondes over, en zet wat klaar is bij de eerdere rondes. */
    private fun adopt(rounds: List<SharedRound>) {
        shared = rounds
        val ended = rounds.filter { it.end != null }
        val kept = ended.filter { it.end == SharedRound.End.FINISHED && it.round.playedHoles.isNotEmpty() }.map { it.round }
        val new = (history.filter { old -> ended.none { it.round.startedOn == old.startedOn } } + kept).sortedByDescending { it.startedOn }
        if (new != history) history = new
    }

    /** Wat het horloge van de telefoon moet weten. */
    fun packet() = Packet(PhoneData(player, clubMeters, bag, showsClubs, showsCaddie, flags, measuresShots), shared)

    /** Slagen en rondes van het horloge. */
    fun receive(packet: Packet) {
        val before = current
        adopt(mergeRounds(shared, packet.rounds))
        val now = current
        if (now != null && (before == null || !now.isSameRound(before))) {
            // Op het horloge begonnen: de handicap en de kaart horen bij de telefoon.
            flags = emptyMap()
            score { it.copy(player = player) }
            resetView()
        } else if (now == null && before != null) {
            leave()
        }
    }

    /** Elke seconde, zolang de app op het scherm staat. */
    fun tick() {
        now = Instant.now()
        if (round?.isCurrent(now, ZoneId.systemDefault()) == false) finish()
        location.check(needed = isPlaying)
        findPlace()
        asksForNextHole = isAtNextTee()
    }

    /** De baan van de lopende ronde. */
    val course: Course get() = courseOf(round)
    val hole: Hole? get() = round?.let { course.holes[it.hole - 1] }
    /** Clubs met een bruikbare afstand, van ver naar dichtbij. */
    val clubs: List<Club> get() = packet().phone!!.clubs
    val reading: Reading get() = spot?.let { Reading.Good(it) } ?: reading(location.fix, now, course)
}
