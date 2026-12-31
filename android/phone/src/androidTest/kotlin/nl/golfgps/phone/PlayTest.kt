package nl.golfgps.phone

import android.graphics.Bitmap
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.platform.app.InstrumentationRegistry
import nl.golfgps.core.Bag
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Loop
import nl.golfgps.core.Mark
import nl.golfgps.core.Packet
import nl.golfgps.core.Partner
import nl.golfgps.core.Player
import nl.golfgps.core.Round
import nl.golfgps.core.SharedRound
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.Wind
import nl.golfgps.core.centroid
import nl.golfgps.core.distance
import nl.golfgps.core.greenDistances
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import kotlin.concurrent.thread

/** Tikt op de echte knoppen, met een nagebootste gps. De beelden komen in het log van de workflow. */
class PlayTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val model = (context.applicationContext as PinTracerApp).model
    private val shots = context.filesDir.resolve("shots").apply { mkdirs() }
    private val home = Coordinate(52.0, 5.0)
    private val hole6 = Coordinate(51.495807, 5.405653)
    @Volatile private var place: Coordinate? = null
    @Volatile private var isRunning = true
    private var sender: Thread? = null

    @Before fun prepare() {
        device.executeShellCommand("appops set ${context.packageName} android:mock_location allow").close()
        Thread.sleep(500)
        val manager = context.getSystemService(LocationManager::class.java)
        // De getallen: weinig stroom, nauwkeurig. De nieuwe schrijfwijze bestaat pas vanaf Android 12.
        manager.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, 1, 1)
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        sender = thread {
            while (isRunning) {
                place?.let { here ->
                    manager.setTestProviderLocation(LocationManager.GPS_PROVIDER, Location(LocationManager.GPS_PROVIDER).apply {
                        latitude = here.lat
                        longitude = here.lon
                        accuracy = 4f
                        time = System.currentTimeMillis()
                        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                    })
                }
                Thread.sleep(500)
            }
        }
        rule.runOnIdle {
            model.discard()
            model.history.forEach(model::forget)
            model.partners = emptyList()
            model.clubMeters = emptyMap()
            model.bag = Bag.of(listOf("P"))
            model.player = Player()
            model.tee = Tee.YELLOW
            model.showsSimple = false
            model.measuresShots = false
            model.showsCaddie = true
            model.weather.demo = Wind(7.0, 320.0)
        }
    }

    @After fun stop() {
        isRunning = false
        sender?.join()
        context.getSystemService(LocationManager::class.java).removeTestProvider(LocationManager.GPS_PROVIDER)
    }

    private fun shown(text: String) = hasContentDescription(text, substring = true).or(hasText(text, substring = true))
    private fun exactly(text: String) = hasContentDescription(text).or(hasText(text))
    private fun exists(what: SemanticsMatcher) = rule.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    private fun find(what: SemanticsMatcher): SemanticsNodeInteraction {
        rule.waitUntil(what.description, 15_000) { exists(what) }
        return rule.onAllNodes(what).onFirst()
    }

    private fun button(text: String) = find(shown(text).and(hasClickAction()))
    private fun tap(text: String) = find(exactly(text).and(hasClickAction())).performClick()
    private fun expect(text: String) = find(shown(text))
    private fun gone(text: String) = rule.waitUntil("weg: $text", 15_000) { !exists(shown(text)) }
    private fun waitFor(what: String, condition: () -> Boolean) = rule.waitUntil(what, 15_000, condition)
    private fun choose(item: String) {
        tap("Meer")
        tap(item)
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private val map get() = find(shown("Kaart van hole"))

    /** Het invulvak staat boven de knop Klaar, en die staat boven het toetsenbord. */
    private fun staysFree(field: String) {
        val text = hasContentDescription(field).and(hasSetTextAction())
        find(hasText("Klaar"))
        waitFor("$field is vrij") {
            val done = rule.onAllNodes(hasText("Klaar")).fetchSemanticsNodes().firstOrNull() ?: return@waitFor false
            rule.onNode(text).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height <= done.positionInRoot.y }
        }
    }

    private fun save(name: String) = shots.resolve("$name.png").outputStream().use { device.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1500) // de luchtfoto wordt buiten de hoofdthread gelezen
        rule.waitForIdle()
        Thread.sleep(500) // tot het laatste beeld ook echt op het scherm staat
        save(name)
    }

    /** Een ronde tot en met deze hole, met verzonnen slagen en afstanden. */
    private fun demo(hole: Int, course: String = "best-golf", partners: Boolean = false, tee: Tee = Tee.YELLOW, at: Coordinate = home) {
        place = at
        rule.runOnIdle {
            model.clubMeters = mapOf("D" to 200, "3w" to 180, "5h" to 160, "6i" to 140, "7i" to 130, "8i" to 120, "9i" to 110, "PW" to 95, "SW" to 70)
            model.bag = Bag.of(listOf("P") + model.clubMeters.keys)
            model.player = Player(handicap = 18.4)
            model.tee = tee
            val played = model.courses.first { it.id == course }
            val mates = if (partners) listOf(Partner("Jan", player = model.player), Partner("Eva", Tee.RED), Partner("Christiaan", Tee.WHITE, model.player)) else emptyList()
            model.start(Loop.of(hole), on = played, with = mates)
            for (number in model.round!!.holes.filter { it <= hole }) {
                model.show { it.select(number) }
                for (seat in 0..mates.size) {
                    val count = (played.holes[number - 1].par + (number + seat) % 3 - (if (number == hole) 2 else 0)).coerceAtLeast(1)
                    for (stroke in 1..count) {
                        val kind = when {
                            number == hole -> if (stroke == 2) StrokeKind.PENALTY else StrokeKind.PLAIN
                            stroke > count - 2 -> StrokeKind.PUTT
                            else -> StrokeKind.PLAIN
                        }
                        model.score { it.addStroke(kind, seat) }
                    }
                }
            }
        }
        waitFor("gps") { model.location.fix?.position == at }
    }

    @Test fun setUpBagHandicapAndPins() {
        shot("begin")
        tap("Tas")
        expect("1 van 14 clubs") // alleen de putter
        find(hasContentDescription("IJzer 7, meters")).performScrollTo().performTextInput("140")
        expect("2 van 14 clubs")
        tap("IJzer 7")
        expect("1 van 14 clubs")
        tap("IJzer 7")
        find(hasContentDescription("IJzer 7")).assertIsOn()
        find(hasText("Klaar"))
        staysFree("IJzer 7, meters")
        shot("tas")
        // Het toetsenbord gaat weg met de knop, en door zelf te scrollen.
        tap("Klaar")
        waitFor("toetsenbord weg") { !exists(hasText("Klaar")) }
        find(hasContentDescription("IJzer 7, meters")).performClick()
        find(hasText("Klaar"))
        find(hasContentDescription("IJzer 5")).performTouchInput { swipe(center, center - Offset(0f, 300f), 300) }
        waitFor("toetsenbord weg na scrollen") { !exists(hasText("Klaar")) }
        assertEquals(mapOf("7i" to 140), model.clubMeters)

        rule.waitForIdle()
        if (exists(exactly("Toon de tabbladen"))) tap("Toon de tabbladen")
        tap("Meer")
        expect("Versie 0.")
        shot("meer")
        button("Mijn handicap").performClick()
        val handicap = find(hasContentDescription("Handicap").and(hasSetTextAction()))
        handicap.performTextInput("184")
        expect("Vul een getal in van 0 tot en met 54")
        handicap.performTextReplacement("18,4")
        gone("Vul een getal in van 0 tot en met 54")
        expect("Advies: speel van tee geel")
        staysFree("Handicap")
        shot("handicap")
        tap("Terug")
        expect("18,4")
        button("Wat is er nieuw").performClick()
        expect("Eerste versie voor Android")
        shot("nieuw")
        back()

        tap("Banen")
        button("Pinnen: The Duke").performScrollTo().performClick()
        expect("Gepinde banen")
        shot("gepind")
        button("Losmaken: The Duke").performScrollTo().performClick()
        gone("Gepinde banen")

        // De Bonte Bij heeft twee teekleuren en geen losse tweede 9.
        // Helemaal naar beneden, anders ligt de zwevende balk over de laatste baan.
        button("Best Golf").performTouchInput { swipe(center, center - Offset(0f, 900f), 200) }
        button("Golfpark De Bonte Bij").performClick()
        expect("Twee keer rond")
        assertFalse(exists(hasText("Blauw")))
        assertFalse(exists(shown("Tweede 9")))
        shot("bontebij")
        back()

        // Ingedrukt houden: meteen beginnen.
        button("Best Golf").performScrollTo()
        button("The Duke").performTouchInput { longClick() }
        tap("Start hole 10 t/m 18")
        expect("Slagen: 0")
        assertEquals(10, model.round?.hole)
        choose("Beginscherm")

        // Een lopende ronde verwijderen: eerst annuleren, dan echt.
        for (answer in listOf("Annuleer", "Verwijder")) {
            button("Verder op hole 10").performTouchInput { swipeLeft() }
            tap("Verwijder")
            expect("Ronde verwijderen?")
            // De knop in de vraag staat boven op die in de lijst.
            rule.onAllNodes(hasText(answer).and(hasClickAction())).onLast().performClick()
            gone("Ronde verwijderen?")
        }
        gone("Verder op hole 10")
        assertNull(model.round)
        tap("Rondes")
        expect("Nog geen rondes")
    }

    @Test fun playARound() {
        rule.runOnIdle {
            model.player = Player(handicap = 18.4)
            model.clubMeters = mapOf("7i" to 140, "D" to 200)
            model.bag = Bag.of(listOf("P", "7i", "D"))
        }
        place = Coordinate(51.491289, 5.409513)
        button("Best Golf").performScrollTo().performClick()
        tap("Blauw")
        expect("Baanhandicap")
        expect("Advies bij handicap 18,4: tee geel")
        assertEquals(Tee.BLUE, model.tee) // alleen advies
        button("Medespeler toevoegen").performScrollTo().performClick()
        find(hasText("Bewaar")).assertIsNotEnabled()
        find(hasContentDescription("Naam").and(hasSetTextAction())).performTextInput("Jan")
        find(hasText("Bewaar")).assertIsEnabled()
        shot("medespeler")
        tap("Bewaar")
        expect("Wijzig Jan")
        shot("keuze")
        button("Start op hole 1").performScrollTo().performClick()

        // Slagen tellen, voor jezelf en voor Jan.
        repeat(3) { tap("Slag erbij") }
        tap("Slag eraf")
        expect("Slagen: 2")
        expect("punten")
        tap("Jan, – slagen")
        expect("Slagen: 0")
        repeat(2) { tap("Slag erbij") }
        find(hasContentDescription("Slag erbij")).performTouchInput { longClick() }
        shot("strafslag")
        tap("Slag met strafslag (+2)")
        expect("Jan, 4 slagen")
        expect("Ik, 2 slagen")

        // Vegen wisselt van hole. Begint de veeg op de plus, dan telt dat geen slag.
        find(hasContentDescription("Slag erbij")).performTouchInput { swipe(center, center - Offset(700f, 0f), 200) }
        waitFor("hole 2") { model.round?.hole == 2 }
        expect("Slagen: 0")
        find(hasContentDescription("Strafslag erbij")).performTouchInput { swipe(center, center + Offset(700f, 0f), 200) }
        waitFor("hole 1") { model.round?.hole == 1 }
        expect("Slagen: 2")

        // De lijst met holes.
        tap("Hole 1")
        expect("Hole 1, par 5, 2 slagen")
        shot("holes")
        button("Hole 3, par").performClick()
        waitFor("hole 3") { model.round?.hole == 3 }
        rule.runOnIdle { model.show { it.select(2) } }

        // Een strafslag telt als slag, en min haalt hem weer weg.
        tap("Strafslag erbij")
        expect("Totaal 3")
        tap("Slag eraf")
        expect("Totaal 2")
        tap("Slag erbij")

        choose("Notitie")
        find(hasContentDescription("Notitie").and(hasSetTextAction())).performTextInput("Links houden")
        tap("Bewaar")
        expect("Links houden")
        find(hasText("7 m/s", substring = true))
        shot("notitie")
        rule.runOnIdle { model.note = "" }

        choose("Instellingen")
        for (title in listOf("Clubs en advies", "Afstand tot bunkers en water", "Bunkers op de kaart", "Chips en putts")) {
            button(title).performScrollTo().performClick()
        }
        shot("instellingen")
        tap("Sluit")
        expect("Putt erbij")
        gone("7 m/s")
        shot("zonder")
        rule.runOnIdle {
            model.showsClubs = true
            model.showsHazards = false
            model.showsBunkers = true
            model.showsPutts = false
        }

        // Eenvoudig scherm: groot getal, kaart open en weer dicht.
        choose("Instellingen")
        button("Eenvoudig scherm").performScrollTo().performClick()
        tap("Sluit")
        tap("Kaart")
        expect("Kaart van hole 2")
        tap("Groot getal")
        gone("Kaart van hole")
        shot("eenvoudig")
        rule.runOnIdle { model.showsSimple = false }

        // Scorekaart, ronde afsluiten en delen.
        button("Totaal 3").performClick()
        expect("Strafslagen")
        shot("groepkaart")
        tap("Ik")
        expect("Baanhandicap ")
        find(hasContentDescription("Totaal: par 9, 3 slagen, ten opzichte van par -6, 12 punten, 0 strafslagen"))
        shot("mijnkaart")
        tap("Terug")
        tap("Ronde afsluiten")
        tap("Afsluiten")
        waitFor("afgesloten") { model.round == null }
        assertEquals(1, model.history.size)
        tap("Rondes")
        shot("rondes")
        button("holes, tee blauw").performClick()
        tap("Delen")
        val picture = context.cacheDir.resolve("shared/Scorekaart.png")
        waitFor("plaatje") { picture.length() > 10_000 }
        Thread.sleep(2500)
        picture.copyTo(shots.resolve("deel.png"), overwrite = true)
        save("delen")
    }

    @Test fun useTheMap() {
        demo(6, at = hole6)
        expect("Midden green ")
        shot("hole6")

        // Meten met een tik, en weghalen met een tik op het richtpunt.
        map.performTouchInput { click(percentOffset(0.4f, 0.45f)) }
        expect("verwijder de meting")
        tap("Clublijst uitklappen")
        button("8i, 120 meter").performScrollTo().performClick()
        // Het advies geldt nu voor dit punt.
        find(shown("Naar jouw punt").or(shown("Let op")))
        shot("meten")
        map.performTouchInput { click(percentOffset(0.4f, 0.45f)) }
        gone("verwijder de meting")
        button("Clubs: vul in").performScrollTo().performClick()
        expect("van 14 clubs")
        tap("Sluit")

        // Knijpen en schuiven, en terug naar de hole.
        map.performTouchInput { pinch(center - Offset(200f, 0f), center - Offset(60f, 0f), center + Offset(200f, 0f), center + Offset(60f, 0f)) }
        assertFalse(model.following)
        shot("uitgezoomd")
        repeat(3) { map.performTouchInput { swipe(percentOffset(0.4f, 0.4f), percentOffset(0.4f, 0.7f)) } }
        shot("weggeschoven")
        assertNull(model.target)
        tap("Terug naar de hole")
        assertTrue(model.following)

        // De vlag verslepen op de green. Naast de green gaat hij terug naar het midden.
        tap("Green")
        shot("green")
        assertNull(model.flag)
        dragFlag(meters = 5)
        assertNotNull(model.flag)
        assertTrue(model.following)
        expect("Vlag ")
        shot("vlag")
        dragFlag(meters = 30)
        assertNull(model.flag)
        tap("Hele hole")

        // Plek vastzetten met een dubbeltik.
        Thread.sleep(500)
        map.performTouchInput { doubleClick(percentOffset(0.45f, 0.5f)) }
        expect("Plek vastgezet")
        assertNull(model.target)
        shot("vast")
        tap("Losmaken")
        gone("Plek vastgezet")
        choose("Gps opnieuw")
        waitFor("gps") { !model.location.isRestarting }

        // Geen metingen meer: eerst een melding, dan vervaagt de afstand.
        place = null
        expect("Laatste meting")
        rule.waitUntil("geen gps", 40_000) { exists(shown("Geen gps")) }
        shot("geengps")
    }

    /** Sleept de vlag naar beneden, vanaf de plek waar het scherm hem tekent. */
    private fun dragFlag(meters: Int) {
        val size = map.fetchSemanticsNode().size
        val dp = context.resources.displayMetrics.density.toDouble()
        @Suppress("DEPRECATION") val bar = rule.activity.window.decorView.rootWindowInsets.systemWindowInsetTop
        val hole = model.hole!!
        val start = frameStart(hole, hole.tees.getValue(model.round!!.tee), model.location.fix?.position)
        val camera = frame(hole, start, true, size.width.toDouble(), size.height.toDouble(), MapInsets(bar + 72 * dp, 92 * dp, 0.0))
        val foot = camera.toScreen((model.flag ?: centroid(hole.green)).toMap())
        val by = (meters * pointsPerMeter(start.lat) * camera.scale).toFloat()
        val from = Offset(foot.x.toFloat(), foot.y.toFloat() - 10)
        map.performTouchInput { swipe(from, from + Offset(0f, by), 400) }
        rule.waitForIdle()
    }

    @Test fun otherCoursesAndNextHole() {
        demo(9, "the-duke", at = Coordinate(51.7185, 5.5638))
        shot("duke")
        // De kaart met alle negen kolommen, ook op een smalle telefoon.
        rule.runOnIdle { model.showsPutts = true }
        button("Totaal ").performClick()
        for (title in listOf("Hole", "Par", "Slag", "+/-", "Extra", "Punt", "Straf", "Chip", "Putt")) find(hasText(title))
        assertFalse(exists(hasText("Strafslagen")))
        shot("kaartbreed")
        find(shown("Totaal: par ")).performScrollTo()
        shot("kaarttotaal")
        tap("Sluit")
        rule.runOnIdle { model.showsPutts = false }
        demo(16, "haverleij")
        expect("Niet op de baan")
        shot("haverleij")
        // Out of bounds vlak naast de fairway: geen driver, behalve zonder caddie.
        demo(14, "loonsche-duynen")
        expect("Op meters: D")
        expect("OB langs de fairway")
        shot("caddie")
        rule.runOnIdle { model.showsCaddie = false }
        expect("Advies: D")
        gone("Op meters")
        rule.runOnIdle { model.showsCaddie = true }
        demo(4, "bonte-bij", tee = Tee.BLUE)
        assertEquals(Tee.YELLOW, model.round?.tee)
        shot("bontebijhole")
        demo(6, partners = true, at = hole6)
        shot("groep")

        // Bij de volgende tee vraagt de app of je verder wilt.
        place = model.course.holes[6].tees.getValue(Tee.YELLOW)
        expect("Naar hole 7?")
        shot("volgende")
        tap("Nee")
        gone("Naar hole 7?")
        assertEquals(6, model.round?.hole)

        // Een halve ronde: aan het eind door naar de andere lus.
        rule.runOnIdle { model.show { it.select(9) } }
        tap("Verder met lus B")
        waitFor("hole 10") { model.round?.hole == 10 }
        find(hasContentDescription("Vorige hole")).assertIsNotEnabled()
        find(hasContentDescription("Slag erbij")).performTouchInput { swipeRight() }
        assertEquals(10, model.round?.hole)
        map.performTouchInput { swipe(percentOffset(0.4f, 0.7f), percentOffset(0.4f, 0.4f)) }
        assertFalse(model.following)
    }

    /** Nog geen enkele plek, of de locatie staat uit: dan meet de app vanaf de tee. */
    @Test fun measuresFromTheTeeWithoutGps() {
        place = null
        rule.runOnIdle { model.start(Loop.A, on = model.courses[0]) }
        expect("Geen gps: gemeten vanaf tee geel")
        assertNull(model.location.fix)
        val hole = model.hole!!
        val fromTee = greenDistances(hole.tees.getValue(Tee.YELLOW), hole.green).middle
        expect("Midden green $fromTee meter")
        map.performTouchInput { click(percentOffset(0.4f, 0.45f)) }
        expect(" m, verwijder de meting")
        shot("zondergps")
        val manager = context.getSystemService(LocationManager::class.java)
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false)
        expect("Locatie uit: gemeten vanaf tee geel")
        expect("Midden green $fromTee meter")
        button("Instellingen")
        shot("locatieuit")
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        place = hole6
        waitFor("gps") { model.location.fix != null }
        gone("gemeten vanaf tee")
    }

    /** Zonder echt horloge: wat er gebeurt met een bericht dat ervandaan komt. */
    @Test fun strokesFromTheWatch() {
        demo(6, at = hole6)
        val start = SharedRound(model.round!!)
        fun later(hole: Int, strokes: Int, ms: Long = 60_000) =
            start.updated(start.round.select(hole).setStrokes(strokes), System.currentTimeMillis() + ms)
        rule.runOnIdle { model.receive(Packet(rounds = listOf(later(6, 9)))) }
        expect("Slagen: 9")
        assertEquals(6, model.round?.hole)
        // Een oudere wijziging verandert niets.
        rule.runOnIdle { model.receive(Packet(rounds = listOf(later(6, 2, -600_000)))) }
        assertEquals(9, model.round!!.strokes[6])
        // Afgesloten op het horloge, met nog een hole erbij: de telefoon sluit hem ook af.
        rule.runOnIdle { model.receive(Packet(rounds = listOf(later(7, 4).copy(end = SharedRound.End.FINISHED)))) }
        expect("Kies je golfbaan")
        assertEquals(4, model.history.single().strokes[7])
        assertEquals(9, model.history.single().strokes[6])
        // Verwijderd op de telefoon komt niet terug.
        rule.runOnIdle {
            model.forget(model.history.single())
            model.receive(Packet(rounds = listOf(later(7, 4).copy(end = SharedRound.End.FINISHED))))
        }
        assertTrue(model.history.isEmpty())
        // Een ronde die op het horloge begint, staat klaar op de telefoon.
        val new = SharedRound(Round.start("the-duke", Loop.B, tee = Tee.BLUE, on = Instant.now()))
        rule.runOnIdle { model.receive(Packet(rounds = listOf(new))) }
        expect("Verder op hole 10")
        assertEquals(18.4, model.round?.player?.handicap)
    }

    @Test fun measuresShots() {
        val hole = model.courses[0].holes[0]
        val tee = hole.tees.getValue(Tee.YELLOW)
        val next = hole.line.first { distance(tee, it) > 150 }
        /** Zoveel meter van de tee, langs de speellijn. */
        fun along(meters: Int) = (meters / distance(tee, next)).let { Coordinate(tee.lat + (next.lat - tee.lat) * it, tee.lon + (next.lon - tee.lon) * it) }
        fun walkTo(meters: Int) {
            place = along(meters)
            waitFor("gps op $meters m") { model.location.fix?.position == place }
        }
        fun chooseDriver() {
            button("tik om te wijzigen").performClick()
            button("D  Driver").performClick()
            expect("Club D, ")
        }
        place = tee
        rule.runOnIdle {
            model.clubMeters = mapOf("D" to 200, "7i" to 140)
            model.bag = Bag.of(listOf("P", "D", "7i"))
            model.start(Loop.A, on = model.courses[0])
        }
        walkTo(0)
        // Standaard uit: geen balk, en niets onthouden.
        tap("Slag erbij")
        assertFalse(exists(hasText("Slag 1")))
        assertNull(model.round!!.mark(1, 0))
        tap("Slag eraf")
        choose("Instellingen")
        button("Slagen meten").performScrollTo().performClick()
        shot("meteninstelling")
        tap("Sluit")

        tap("Slag erbij")
        expect("Slag 1")
        // De club van het advies is al ingevuld.
        expect("Advies: ${model.round!!.mark(1, 0)!!.club!!}, ")
        button("tik om te wijzigen").performClick()
        shot("clubkeuze")
        button("7i  IJzer 7").performClick()
        expect("Club 7i")
        walkTo(153)
        tap("Slag erbij")
        expect("Vorige slag 153 m met 7i")
        shot("slaggemeten")
        if (context.resources.configuration.screenHeightDp >= 700) {
            val size = map.fetchSemanticsNode().size
            val dp = context.resources.displayMetrics.density.toDouble()
            @Suppress("DEPRECATION") val bar = rule.activity.window.decorView.rootWindowInsets.systemWindowInsetTop
            val camera = frame(hole, place!!, false, size.width.toDouble(), size.height.toDouble(), MapInsets(bar + 72 * dp, 156 * dp, 76 * dp))
            val top = expect("Vorige slag 153 m met 7i").fetchSemanticsNode().positionInRoot.y
            assertTrue("stip onder de balk", camera.toScreen(place!!.toMap()).y + 11 * dp < top)
        }
        // Een misser met de driver telt niet mee.
        chooseDriver()
        walkTo(215)
        tap("Slag erbij")
        expect("Vorige slag 62 m, telt niet mee")
        // Min haalt ook de plek weg. Na een strafslag begint de keten opnieuw.
        tap("Slag eraf")
        assertNull(model.round!!.mark(1, 2))
        tap("Strafslag erbij")
        tap("Slag erbij")
        expect("Slag 4")
        chooseDriver()

        // Telefoon net uit je zak: de app wacht op een goede plek, en geeft het na 10 seconden op.
        place = null
        Thread.sleep(6500)
        tap("Slag erbij")
        expect("Slag 5: zoekt gps")
        shot("zoektgps")
        walkTo(300)
        expect("Vorige slag 85 m")
        place = null
        Thread.sleep(6500)
        tap("Slag erbij")
        expect("Slag 6: zoekt gps")
        expect("Slag 6 niet gemeten: geen goede gps")
        tap("Volgende hole")
        gone("niet gemeten")

        // Vijf slagen met een club: de tas toont het midden, en verandert pas na Neem over.
        rule.runOnIdle {
            for ((index, meters) in listOf(148, 160, 151, 155).withIndex()) {
                model.show { it.select(3 + index) }
                model.score { it.setStrokes(2).setMark(3 + index, 0, Mark(tee, "7i")).setMark(3 + index, 1, Mark(along(meters))) }
            }
        }
        choose("Beginscherm")
        tap("Tas")
        button("153 m gemeten, 5 slagen").performScrollTo()
        shot("tasgemeten")
        assertEquals(140, model.clubMeters["7i"])
        button("Neem over: 153 meter voor IJzer 7").performScrollTo().performClick()
        waitFor("overgenomen") { model.clubMeters["7i"] == 153 }
        gone("Neem over: 153")
        button("153 m gemeten, 5 slagen").performScrollTo().performClick()
        expect("Gemeten slagen")
        shot("slagenlijst")
        tap("Verwijder slag van 160 meter")
        tap("Verwijder")
        gone("160 meter")
        tap("Terug")
        expect("4 slagen gemeten, afstand vanaf 5")
        assertEquals(2, model.round!!.strokes[4])
    }

    /** Laat een ronde open staan. De workflow sluit de app daarna hard af en kijkt of alles er nog is. */
    @Test fun leaveARoundOpen() {
        demo(6, at = hole6)
        rule.runOnIdle {
            model.score { it.setStrokes(7) }
            model.flag = model.hole!!.green[0]
        }
        expect("Slagen: 7")
    }
}
