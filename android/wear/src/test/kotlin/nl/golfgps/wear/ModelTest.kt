package nl.golfgps.wear

import nl.golfgps.core.Bag
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Fix
import nl.golfgps.core.Loop
import nl.golfgps.core.Packet
import nl.golfgps.core.PhoneData
import nl.golfgps.core.Player
import nl.golfgps.core.Round
import nl.golfgps.core.SharedRound
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.centroid
import nl.golfgps.core.greenDistances
import nl.golfgps.core.points
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val courses = Model.COURSES.map { Course.parse(File(System.getProperty("courses"), "$it.geojson").readText()) }
    private val haverleij = courses.first { it.id == "haverleij" }
    private var time = Instant.parse("2026-06-01T10:00:00Z")
    private fun model() = Model(courses, folder.root) { time }
    private val fromPhone = PhoneData(Player(handicap = 18.4), mapOf("6i" to 140, "7i" to 130, "D" to 200), Bag.of(listOf("6i", "7i", "P")))

    /** Zoveel meter ten zuiden van het midden van de green van hole 1. */
    private fun south(meters: Double) = centroid(haverleij.holes[0].green).let { Coordinate(it.lat - meters / 111_250, it.lon) }
    private fun Model.measure(accuracy: Double, at: Coordinate = south(140.0)) { fix = Fix(at, accuracy, time); tick() }

    @Test fun `slagen blijven bewaard als de app stopt`() {
        model().apply {
            choose(Tee.BLUE)
            start(haverleij, Loop.B, isFull = true)
            change { it.addStroke().addStroke(StrokeKind.PENALTY).addStroke(StrokeKind.PUTT) }
            change { it.forward().addStroke() }
        }
        val round = assertNotNull(model().round)
        assertEquals(mapOf(10 to 3, 11 to 1), round.strokes)
        assertEquals(listOf(1, 1), listOf(StrokeKind.PENALTY, StrokeKind.PUTT).map { round.count(it, onHole = 10) })
        assertEquals(11 to Tee.BLUE, round.hole to round.tee)
    }

    @Test fun `een afgesloten ronde blijft bewaard voor de telefoon, ook die van gisteren`() {
        val model = model().apply { start(haverleij, Loop.A, isFull = false); change { it.addStroke() }; finish() }
        assertNull(model().round)
        time = time.plusSeconds(60)
        model.start(haverleij, Loop.A, isFull = true)
        model.change { it.addStroke().addStroke() }
        time = time.plusSeconds(86_400)
        model.tick()
        assertNull(model.round)
        assertEquals(listOf(2, 1), model().rounds.map { it.round.strokes[1] })
        assertTrue(model().rounds.all { it.end == SharedRound.End.FINISHED })
    }

    @Test fun `een onleesbaar bestand gaat niet verloren`() {
        File(folder.root, "rounds.json").writeText("kapot")
        assertNull(model().round)
        assertEquals("kapot", File(folder.root, "rounds.unreadable").readText())
    }

    @Test fun `gegevens van de telefoon tellen meteen mee en blijven bewaard`() {
        val model = model().apply { start(haverleij, Loop.A, isFull = true); change { it.addStroke() } }
        assertNull(model.round!!.points(haverleij))
        model.receive(Packet(fromPhone))
        assertNotNull(model.round!!.points(haverleij))
        // De driver zit niet in de tas.
        assertEquals(setOf("6i", "7i"), model().phone.clubs.map { it.name }.toSet())
    }

    @Test fun `afstand en club volgen de gps`() {
        val model = model().apply { receive(Packet(fromPhone)); start(haverleij, Loop.A, isFull = true) }
        model.assertFromTee("zoekt gps")
        model.measure(4.0)
        val good = model.display()
        assertEquals(140, good.toGo)
        assertTrue(good.front!! < 140 && good.back!! > 140)
        assertEquals(null to false, good.note to good.isStale)
        assertNotNull(good.club)

        model.measure(8.0)
        assertEquals("± 8 m" to false, model.display().let { it.note to it.isStale })
        assertNotNull(model.display().club)
        model.measure(14.0)
        assertEquals("± 14 m" to true, model.display().let { it.note to it.isStale })
        assertNull(model.display().club)

        // Arm omhoog na een tijd lopen: eerst doffer, en na een minuut geen oud getal meer.
        model.measure(4.0)
        time = time.plusSeconds(40)
        model.tick()
        assertEquals(Triple(140, "40 s oud", true), model.display().let { Triple(it.toGo, it.note, it.isStale) })
        time = time.plusSeconds(30)
        model.tick()
        model.assertFromTee("zoekt gps")
        model.measure(4.0)
        assertEquals(140 to null, model.display().let { it.toGo to it.missing })

        model.measure(4.0, Coordinate(52.3, 4.9))
        assertEquals("vanaf tee geel" to null, model.display().let { it.note to it.missing })
        model.measure(4.0)
        model.problem = "Locatie staat uit"
        model.assertFromTee("Locatie staat uit")
    }

    /** Op hole 1, zonder bruikbare plek. */
    private fun Model.assertFromTee(missing: String) {
        val hole = haverleij.holes[0]
        val green = greenDistances(hole.tees.getValue(Tee.YELLOW), hole.green)
        assertEquals(Display(hole.tees.getValue(Tee.YELLOW), green.middle, green.front, green.back, note = "vanaf tee geel", missing = missing), display())
    }

    @Test fun `gedimd zoekt de gps door tot de eerste goede meting`() {
        val model = model()
        assertFalse(model.needsGps(null))
        model.start(haverleij, Loop.A, isFull = true)
        assertTrue(model.needsGps(null))
        val dimmed = time
        time = time.plusSeconds(30)
        model.measure(25.0)
        assertTrue(model.needsGps(dimmed))
        model.measure(8.0)
        assertFalse(model.needsGps(dimmed))
        // Die plek is oud als het scherm later weer dimt. Na drie minuten zoeken is het genoeg.
        time = time.plusSeconds(600)
        model.tick()
        val later = time
        assertTrue(model.needsGps(later))
        time = time.plusSeconds(180)
        model.tick()
        assertFalse(model.needsGps(later))
    }

    @Test fun `vlag en clubs uit komen van de telefoon`() {
        val model = model().apply { start(haverleij, Loop.A, isFull = true); measure(4.0) }
        val packet = Packet(fromPhone.copy(showsClubs = false, flags = mapOf(1 to south(10.0))), model.rounds)
        model.receive(packet)
        assertEquals(Triple(130, true, null), model.display().let { Triple(it.toGo, it.isFlag, it.club) })
        // Een vlag hoort bij deze ronde, ook als de telefoon er nog mee bezig is.
        model.finish()
        assertTrue(model().phone.flags.isEmpty())
        time = time.plusSeconds(60)
        model.start(haverleij, Loop.A, isFull = true)
        model.receive(packet)
        assertTrue(model.phone.flags.isEmpty())
    }

    @Test fun `slagen van telefoon en horloge komen samen, zonder dubbele of verdwenen slagen`() {
        val model = model().apply { start(haverleij, Loop.A, isFull = true) }
        val start = model.rounds.single()
        fun phonePlays(hole: Int, strokes: Int, seconds: Long) =
            Packet(rounds = listOf(start.updated(start.round.select(hole).setStrokes(strokes), time.plusSeconds(seconds).toEpochMilli())))
        model.change { it.addStroke().addStroke() }
        // Een andere hole komt erbij, een oudere wijziging op dezelfde hole telt niet, een nieuwere wel.
        model.receive(phonePlays(2, 4, 0))
        model.receive(phonePlays(1, 9, -60))
        assertEquals(mapOf(1 to 2, 2 to 4), model.round?.strokes)
        repeat(2) { model.receive(phonePlays(1, 5, 60)) }
        assertEquals(mapOf(1 to 5, 2 to 4), model().round?.strokes)
        assertEquals(1, model.round?.hole)
        // De klok van de telefoon liep een minuut voor. Een tik op het horloge daarna blijft staan.
        model.change { it.addStroke() }
        model.receive(phonePlays(1, 5, 60))
        assertEquals(6, model.round?.strokes?.get(1))
    }

    private fun measuring(data: PhoneData? = fromPhone.copy(measuresShots = true)) = model().apply {
        if (data == null) measureShots(true) else receive(Packet(data))
        start(haverleij, Loop.A, isFull = true)
    }

    @Test fun `de plus meet hoe ver de vorige slag ging`() {
        val model = measuring()
        model.measure(4.0, south(270.0))
        model.addStroke()
        assertEquals(null to "6i", model.shotText() to model.lastMark?.club)
        time = time.plusSeconds(120)
        model.measure(8.0, south(140.0))
        model.addStroke()
        assertEquals("130 m met 6i", model.shotText())
        // Een andere club kiezen gaat over de laatste slag, en blijft bewaard.
        model.chooseClub("7i")
        assertEquals("7i", model().round?.mark(1, 1)?.club)
        assertEquals("6i", model().round?.mark(1, 0)?.club)
        time = time.plusSeconds(60)
        model.tick()
        assertNull(model.shotText())
        // Min haalt ook de plek weg.
        model.removeStroke()
        assertNull(model.round?.mark(1, 1))
        // Een misser telt niet mee, een chip heeft geen club.
        model.measure(4.0, south(230.0))
        model.addStroke(StrokeKind.CHIP)
        assertEquals("40 m, telt niet", model.shotText())
        assertNull(model.lastMark)
    }

    @Test fun `een slag wacht op de gps, hooguit 15 seconden`() {
        val model = measuring()
        model.measure(4.0, south(270.0))
        time = time.plusSeconds(20)
        model.tick()
        model.addStroke()
        // Die plek is te oud. Ook als het scherm dimt, zoekt de gps door.
        assertEquals("zoekt gps", model.shotText())
        assertTrue(model.needsGps(time))
        time = time.plusSeconds(8)
        model.measure(14.0, south(268.0))
        assertEquals("zoekt gps", model.shotText())
        model.measure(6.0, south(268.0))
        assertNotNull(model.round?.mark(1, 0))
        assertNull(model.shotText())

        time = time.plusSeconds(120)
        model.tick()
        model.addStroke()
        time = time.plusSeconds(15)
        model.measure(4.0)
        assertEquals("niet gemeten", model.shotText())
        assertNull(model.round?.mark(1, 1))
        assertEquals(2, model.round?.strokes?.get(1))
    }

    @Test fun `strafslag, min en een andere hole stoppen het meten`() {
        val model = measuring()
        val stops = listOf<() -> Unit>({ model.addStroke(StrokeKind.PENALTY) }, { model.removeStroke() }, { model.change(Round::forward) })
        for (stop in stops) {
            time = time.plusSeconds(60)
            model.tick()
            model.addStroke()
            assertEquals("zoekt gps", model.shotText())
            stop()
            model.measure(4.0)
            assertNull(model.shotText())
            assertTrue((0..9).all { model.round?.mark(1, it) == null && model.round?.mark(2, it) == null })
        }
    }

    @Test fun `slagen meten uit, zonder telefoon, en ver van de baan`() {
        val off = measuring(fromPhone)
        off.measure(4.0)
        off.addStroke()
        assertNull(off.round?.mark(1, 0))
        assertNull(off.shotText())
        off.finish()
        time = time.plusSeconds(60)

        // Zonder tas geen club, wel meters.
        folder.newFolder("los")
        val alone = Model(courses, File(folder.root, "los")) { time }
        alone.measureShots(true)
        assertFalse(alone.isLinked)
        alone.start(haverleij, Loop.A, isFull = true)
        alone.measure(4.0, south(270.0))
        alone.addStroke()
        assertNull(alone.lastMark)
        time = time.plusSeconds(60)
        alone.measure(4.0, south(140.0))
        alone.addStroke()
        assertEquals("130 m", alone.shotText())
        time = time.plusSeconds(60)
        alone.measure(4.0, Coordinate(52.3, 4.9))
        alone.addStroke()
        assertEquals("zoekt gps", alone.shotText())
        // Daarna leidt de telefoon.
        alone.receive(Packet(fromPhone))
        assertTrue(alone.isLinked)
        assertFalse(alone.phone.measuresShots)
    }

    @Test fun `ronde beginnen en afsluiten op de telefoon`() {
        val model = model()
        val played = SharedRound(Round.start("the-duke", Loop.B, tee = Tee.BLUE, on = time))
        model.receive(Packet(fromPhone, listOf(played)))
        assertEquals("the-duke" to 10, model.course.id to model.round?.hole)
        assertEquals(18.4, model.round?.player?.handicap)
        model.change { it.addStroke() }
        model.receive(Packet(fromPhone, listOf(played.copy(end = SharedRound.End.FINISHED))))
        assertNull(model.round)
        assertEquals(mapOf(10 to 1), model.rounds.single().round.strokes)
    }
}
