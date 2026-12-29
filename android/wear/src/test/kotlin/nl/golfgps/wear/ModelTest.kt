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
import nl.golfgps.core.points
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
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
        assertEquals("Zoekt gps", model.display().note)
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
        assertEquals(Triple(140, "40 s geleden", true), model.display().let { Triple(it.toGo, it.note, it.isStale) })
        time = time.plusSeconds(30)
        model.tick()
        assertEquals(null to "Zoekt gps", model.display().let { it.toGo to it.note })

        model.measure(4.0, Coordinate(52.3, 4.9))
        assertEquals("vanaf tee geel", model.display().note)
        model.problem = "Locatie staat uit"
        assertEquals(Display(note = "Locatie staat uit"), model.display())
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
