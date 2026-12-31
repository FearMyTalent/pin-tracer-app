package nl.golfgps.wear

import android.content.Context
import android.graphics.Bitmap
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import nl.golfgps.core.Bag
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Packet
import nl.golfgps.core.PhoneData
import nl.golfgps.core.Player
import nl.golfgps.core.SharedRound
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.centroid
import nl.golfgps.core.distance
import nl.golfgps.core.greenDistances
import nl.golfgps.core.points
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** Speelt op een nagebootst horloge, zonder telefoon. De hele ronde ook zonder internet. */
class RoundTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val manager = instrumentation.targetContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val model get() = rule.activity.model

    @After fun stop() {
        rule.runOnUiThread { model.finish() }
        runCatching { manager.removeTestProvider(GPS_PROVIDER) }
        for (radio in listOf("wifi", "data", "bluetooth")) shell("svc $radio enable")
    }

    @Test fun heleRonde() {
        for (radio in listOf("wifi", "data", "bluetooth")) shell("svc $radio disable")
        val connections = instrumentation.targetContext.getSystemService(ConnectivityManager::class.java)
        rule.waitUntil("Internet gaat niet uit", 20_000) { connections.activeNetwork == null }
        useFakeGps()
        shot("1-banen")
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithContentDescription("Tee geel").performClick()
        shot("2-nieuwe-ronde")
        rule.onNodeWithText("start op hole 10").performClick()

        val course = model.courses.first { it.id == "haverleij" }
        val order = (10..18) + (1..9)
        order.forEachIndexed { index, number ->
            val hole = course.holes[number - 1]
            val place = hole.before(150.0)
            measureAt(place, "Midden green ${greenDistances(place, hole.green).middle} meter")
            if (index == 0) {
                rule.onNodeWithContentDescription("Vorige hole").assertIsNotEnabled()
                shot("3-afstand")
            }

            swipe(up = true)
            // Par plus een: met een strafslag en twee putts, en een keer te veel getikt.
            repeat(hole.par - 2) { tap("Slag erbij") }
            tap("Strafslag erbij")
            tap("Putt erbij")
            tap("Putt erbij")
            tap("Slag erbij")
            tap("Slag eraf")
            rule.onNodeWithContentDescription("Slagen: ${hole.par + 1}").assertIsDisplayed()
            if (index == 0) shot("4-slagen")

            if (index == 8) {
                // Halverwege valt de app weg: alles komt terug van de opslag.
                rule.activityRule.scenario.recreate()
                rule.waitForIdle()
                assertEquals(number, model.round?.hole)
            }
            swipe(up = false)
            if (index < 17) tap("Volgende hole")
        }
        rule.onNodeWithContentDescription("Volgende hole").assertIsNotEnabled()

        val round = model.round!!
        assertEquals(course.holes.associate { it.number to it.par + 1 }, round.strokes)
        assertEquals(18, round.count(StrokeKind.PENALTY))
        assertEquals(36, round.count(StrokeKind.PUTT))
        swipe(up = true)
        swipe(up = true)
        rule.waitForIdle()
        shot("5-holes")
        val total = course.holes.sumOf { it.par } + 18
        scrollTo("Totaal $total (+18)", up = false)
        rule.onNodeWithText("${round.points(course)} punten").assertIsDisplayed()
        shot("6-totaal")
        scrollTo("Ronde afsluiten", up = true)
        rule.onNodeWithText("Ronde afsluiten").performClick()
        scrollTo("Afsluiten", up = true)
        shot("7-afsluiten")
        rule.onNodeWithText("Afsluiten").performClick()
        rule.onNodeWithText("Kies een baan").assertIsDisplayed()
        assertNull(model.round)
        assertEquals(round.strokes, model.rounds.first().round.strokes)
    }

    @Test fun bijzondereSituaties() {
        useFakeGps()
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithText("start op hole 1").performClick()
        val hole = model.hole!!
        val fromTee = "Midden green ${greenDistances(hole.tees.getValue(Tee.YELLOW), hole.green).middle} meter"
        rule.onNodeWithText("zoekt gps").assertIsDisplayed()
        rule.onNodeWithText("vanaf tee geel").assertIsDisplayed()
        rule.onNodeWithContentDescription(fromTee).assertIsDisplayed()
        shot("8-zoekt-gps")
        val place = hole.before(120.0)
        val middle = "Midden green ${greenDistances(place, hole.green).middle} meter"
        measureAt(place, middle, accuracy = 14f)
        shot("9-onzeker")
        measureAt(Coordinate(52.3, 4.9), fromTee)
        shot("10-niet-op-de-baan")
        measureAt(place, middle)
        val before = model.phone
        rule.runOnUiThread { model.receive(Packet(before.copy(showsClubs = false), model.rounds)) }
        assertNull(model.display().club)
        shot("11-clubs-uit")
        val flag = hole.green.first()
        rule.runOnUiThread { model.receive(Packet(before.copy(flags = mapOf(1 to flag)), model.rounds)) }
        shot("12-vlag")
        rule.onNodeWithContentDescription("Vlag ${Math.round(distance(place, flag))} meter").assertIsDisplayed()
        manager.setTestProviderEnabled(GPS_PROVIDER, false)
        rule.waitUntil("Meldt niet dat de locatie uit staat", 10_000) { model.problem != null }
        rule.runOnUiThread { model.receive(Packet(before, model.rounds)) }
        rule.onNodeWithText("Locatie staat uit").assertIsDisplayed()
        rule.onNodeWithContentDescription(fromTee).assertIsDisplayed()
        shot("14-locatie-uit")
        rule.runOnUiThread { model.receive(Packet(before.copy(flags = mapOf(1 to flag)), model.rounds)) }
        manager.setTestProviderEnabled(GPS_PROVIDER, true)
        rule.waitUntil("De locatie komt niet terug", 10_000) { model.problem == null }
        rule.runOnUiThread { rule.activity.isAmbient = true }
        rule.onNodeWithText("0 slagen").assertIsDisplayed()
        shot("13-arm-omlaag")
        rule.runOnUiThread { rule.activity.isAmbient = false }
        measureAt(place, "Vlag ${Math.round(distance(place, flag))} meter")
    }

    /** Een par 3, een par 5 met knik, een knik met water, en de hole uit het voorbeeld van de tee en halverwege. */
    @Test fun kaart() {
        useFakeGps()
        fun play(course: String, number: Int, name: String, meters: Double? = null) {
            rule.runOnUiThread {
                model.start(model.courses.first { it.id == course }, if (number > 9) Loop.B else Loop.A, isFull = true)
                model.change { it.select(number) }
            }
            val hole = model.hole!!
            val place = meters?.let { hole.before(it) } ?: hole.tees.getValue(Tee.YELLOW)
            val middle = greenDistances(place, hole.green).middle
            measureAt(place, "Midden green $middle meter")
            tap("Kaart van de hole")
            rule.onNodeWithContentDescription("Kaart van hole $number, $middle meter tot midden green").assertIsDisplayed()
            Thread.sleep(700)
            shot(name)
            tap("Sluit de kaart")
            rule.onNodeWithContentDescription("Midden green $middle meter").assertIsDisplayed()
        }
        // Out of bounds vlak naast de fairway: geen driver, wat de wind ook doet, met de club op meters erbij.
        rule.runOnUiThread { model.start(model.courses.first { it.id == "loonsche-duynen" }, Loop.B, isFull = true); model.change { it.select(14) } }
        val narrow = model.hole!!
        val tee = narrow.tees.getValue(Tee.YELLOW)
        measureAt(tee, "Midden green ${greenDistances(tee, narrow.green).middle} meter")
        rule.onNodeWithContentDescription("Op meters: D").assertIsDisplayed()
        shot("29-caddie")
        rule.runOnUiThread { model.receive(Packet(model.phone.copy(showsCaddie = false), model.rounds)) }
        assertEquals("D" to null, model.display().let { it.club to it.byMeters })
        rule.runOnUiThread { model.receive(Packet(model.phone.copy(showsCaddie = true), model.rounds)) }
        play("best-golf", 4, "20-voorbeeld-tee")
        play("best-golf", 4, "21-voorbeeld-halverwege", 168.0)
        play("best-golf", 4, "22-voorbeeld-bij-green", 40.0)
        play("bonte-bij", 10, "23-par3")
        play("haverleij", 11, "24-par5")
        play("loonsche-duynen", 3, "25-knikken")
        play("the-duke", 13, "26-knikken-duke")
        play("the-duke", 6, "27-par5-duke")

        zoomen()

        // Lopen met de kaart open, en sluiten door te vegen.
        tap("Kaart van de hole")
        val hole = model.hole!!
        val place = hole.before(130.0)
        measureAt(place, "Kaart van hole 6, ${greenDistances(place, hole.green).middle} meter tot midden green")
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.1f, durationMillis = 200) }
        rule.waitUntil("De kaart sluit niet", 5_000) { rule.onAllNodesWithContentDescription("Kaart van de hole").fetchSemanticsNodes().isNotEmpty() }
        // Zonder gps: vanaf de tee, en de vlag van de telefoon.
        rule.runOnUiThread {
            model.fix = null
            model.receive(Packet(model.phone.copy(flags = mapOf(6 to hole.green.first())), model.rounds))
        }
        tap("Kaart van de hole")
        val far = Math.round(distance(hole.tees.getValue(Tee.YELLOW), hole.green.first()))
        rule.onNodeWithContentDescription("Kaart van hole 6, $far meter tot de vlag").assertIsDisplayed()
        Thread.sleep(700)
        shot("28-kaart-zonder-gps")
    }

    /** Met echte vegen, want Wear OS kan die voor teruggaan houden. */
    @OptIn(ExperimentalTestApi::class)
    private fun zoomen() {
        rule.runOnUiThread {
            model.start(model.courses.first { it.id == "best-golf" }, Loop.A, isFull = true)
            model.change { it.select(4) }
        }
        val hole = model.hole!!
        val place = hole.tees.getValue(Tee.YELLOW)
        val middle = greenDistances(place, hole.green).middle
        val map = "Kaart van hole 4, $middle meter tot midden green"
        fun isWhole() = rule.onAllNodesWithContentDescription("Hele hole").fetchSemanticsNodes().isEmpty()
        measureAt(place, "Midden green $middle meter")
        tap("Kaart van de hole")
        rule.waitForIdle()
        assertEquals("Begint ingezoomd", true, isWhole())

        rule.onNodeWithContentDescription(map).performTouchInput { doubleClick(Offset(width * 0.5f, height * 0.4f)) }
        rule.onNodeWithContentDescription("Hele hole").assertIsDisplayed()
        Thread.sleep(700)
        shot("30-zoom-dubbeltik")
        val before = rule.onRoot().captureToImage().asAndroidBitmap()
        val size = rule.activity.window.decorView.width
        shell("input swipe ${size / 20} ${size * 4 / 10} ${size * 6 / 10} ${size * 6 / 10} 400")
        Thread.sleep(1_000)
        rule.onNodeWithContentDescription(map).assertIsDisplayed()
        rule.onNodeWithContentDescription("Hele hole").assertIsDisplayed()
        assertEquals("Kaart schuift niet", false, rule.onRoot().captureToImage().asAndroidBitmap().sameAs(before))
        shot("31-zoom-geschoven")
        tap("Hele hole")
        rule.waitForIdle()
        assertEquals("Hele hole werkt niet", true, isWhole())

        rule.onNodeWithContentDescription(map).performRotaryScrollInput { rotateToScrollVertically(size * 1.2f) }
        rule.onNodeWithContentDescription("Hele hole").assertIsDisplayed()
        shot("32-zoom-draairing")
        shell("input keyevent KEYCODE_BACK")
        rule.waitUntil("Terug gaat niet naar de hele hole", 5_000) { isWhole() }
        rule.onNodeWithContentDescription(map).assertIsDisplayed()

        rule.onNodeWithContentDescription(map).performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(120f, 0f), center + Offset(20f, 0f), center + Offset(120f, 0f))
        }
        rule.onNodeWithContentDescription("Hele hole").assertIsDisplayed()
        tap("Sluit de kaart")
        rule.onNodeWithContentDescription("Midden green $middle meter").assertIsDisplayed()

        rule.runOnUiThread {
            model.start(model.courses.first { it.id == "the-duke" }, Loop.A, isFull = true)
            model.change { it.select(6) }
        }
    }

    @Test fun slagenMeten() {
        useFakeGps()
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithText("start op hole 1").performClick()
        val hole = model.hole!!
        val before = model.phone
        rule.runOnUiThread { model.receive(Packet(before.copy(measuresShots = true), model.rounds)) }
        fun middle(place: Coordinate) = "Midden green ${greenDistances(place, hole.green).middle} meter"
        // De driver is alleen het advies vanaf de tee.
        val first = hole.tees.getValue(Tee.YELLOW)
        val second = hole.before(distance(first, centroid(hole.green)) - 180)
        measureAt(first, middle(first))
        swipe(up = true)
        tap("Slag erbij")
        rule.onNodeWithContentDescription("Club van deze slag: D").assertIsDisplayed()
        shot("15-eerste-slag")
        swipe(up = false)
        measureAt(second, middle(second))
        swipe(up = true)
        tap("Slag erbij")
        rule.onNodeWithText("180 m met D").assertIsDisplayed()
        shot("16-tweede-slag")
        val club = model.lastMark!!.club!!
        tap("Club van deze slag: $club")
        // De lijst opent bij de gekozen club.
        rule.onNodeWithText(club).assertIsDisplayed()
        rule.onNodeWithText("${before.clubMeters[club]} m").assertIsDisplayed()
        shot("17-club-kiezen")
        rule.onNodeWithText("5h").performClick()
        // Terug bij je slagen, niet bij de afstand.
        rule.onNodeWithContentDescription("Club van deze slag: 5h").assertIsDisplayed()
        rule.onNodeWithContentDescription("Slagen: 2").assertIsDisplayed()
        assertEquals("5h", model.round?.mark(1, 1)?.club)
        // Terugvegen uit de lijst laat de club zoals hij was.
        tap("Club van deze slag: 5h")
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.1f, durationMillis = 200) }
        rule.waitUntil("Komt niet terug bij de slagen", 5_000) { rule.onAllNodesWithContentDescription("Slagen: 2").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("5h", model.round?.mark(1, 1)?.club)
        // Zonder gps: de slag telt wel, de plek niet.
        Thread.sleep(6_000)
        tap("Slag erbij")
        rule.onNodeWithText("zoekt gps").assertIsDisplayed()
        shot("18-slag-zoekt-gps")
        rule.waitUntil("Blijft zoeken", 25_000) { rule.onAllNodes(hasText("niet gemeten")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Slagen: 3").assertIsDisplayed()
        shot("19-niet-gemeten")
        rule.runOnUiThread { model.receive(Packet(before, model.rounds)) }
    }

    @Test fun terugvegen() {
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithText("Nieuwe ronde").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.1f, durationMillis = 200) }
        rule.waitUntil("Gaat niet terug naar de banen", 5_000) { rule.onAllNodes(hasText("Nieuwe ronde")).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Kies een baan").assertIsDisplayed()
        assertNull(model.round)
    }

    /** Het horloge zelf dimt het scherm. De gps moet dan uit, en bij arm omhoog weer aan. */
    @Test fun echtDimmen() {
        shell("svc power stayon false")
        shell("settings put secure doze_always_on 1")
        shell("settings put global ambient_enabled 1")
        useFakeGps()
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithText("start op hole 1").performClick()
        val hole = model.hole!!
        val place = hole.before(120.0)
        rule.waitForIdle()
        shell("input keyevent KEYCODE_SLEEP")
        Thread.sleep(5_000)
        // Nog geen plek: de gps zoekt gedimd door. Een ouder horloge staat dan op de wijzerplaat, daar kan dat niet.
        if (rule.activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            rule.waitUntil("Zoekt gedimd niet door", 10_000) { send(place, 4f); model.fix != null }
            Thread.sleep(1_000)
        }
        note("dimmen", "gedimd in beeld: ${rule.activity.isAmbient}, scherm: ${rule.activity.lifecycle.currentState}")
        val last = model.fix
        repeat(20) { send(place, 4f) }
        assertEquals("De gps blijft aan", last, model.fix)
        shell("input keyevent KEYCODE_WAKEUP")
        Thread.sleep(2_000)
        // Een ouder horloge staat dan op de wijzerplaat: een tik op het vlaggetje opent de app weer.
        if (!rule.activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            shell("am start -n ${rule.activity.packageName}/${MainActivity::class.java.name} -f 0x20000000")
        }
        rule.waitUntil("De gps gaat niet weer aan", 20_000) { send(place, 4f); model.fix != last }
        shell("svc power stayon true")
    }

    /** Via Google Play-diensten zelf, met een bericht zoals de telefoon het stuurt. Een echte telefoon zit er niet aan vast. */
    @Test fun berichtVanDeTelefoon() {
        useFakeGps()
        rule.onNodeWithText("De Haverleij").performClick()
        rule.onNodeWithText("start op hole 1").performClick()
        swipe(up = true)
        tap("Slag erbij")
        val mine = model.rounds.first()
        val theirs = mine.updated(mine.round.select(2).setStrokes(4), System.currentTimeMillis())
        val client = Wearable.getDataClient(rule.activity)
        val bytes = Packet(model.phone, listOf(theirs)).encode()
        Tasks.await(client.putDataItem(PutDataRequest.create(PhoneLink.FROM_PHONE).setData(bytes).setUrgent()), 20, TimeUnit.SECONDS)
        rule.waitUntil("Slagen van de telefoon komen niet aan", 20_000) { model.round?.strokes == mapOf(1 to 1, 2 to 4) }
        // En terug: de telefoon kan lezen wat het horloge heeft.
        rule.waitUntil("Het horloge stuurt niets", 20_000) {
            val items = Tasks.await(client.getDataItems(Uri.parse("wear://*${PhoneLink.TO_PHONE}")), 20, TimeUnit.SECONDS)
            val sent = items.mapNotNull { it.data }.map(Packet::decode)
            items.release()
            sent.any { it.rounds.first().round.strokes == mapOf(1 to 1, 2 to 4) }
        }
        // Afgesloten op de telefoon.
        val ended = Packet(model.phone, listOf(theirs.copy(end = SharedRound.End.FINISHED)))
        Tasks.await(client.putDataItem(PutDataRequest.create(PhoneLink.FROM_PHONE).setData(ended.encode()).setUrgent()), 20, TimeUnit.SECONDS)
        rule.waitUntil("De ronde stopt niet", 20_000) { model.round == null }
        rule.onNodeWithText("Kies een baan").assertIsDisplayed()
    }

    /** Punt op de lijn van tee naar green, zoveel meter voor het midden, of de tee zelf als de hole korter is. */
    private fun Hole.before(meters: Double): Coordinate {
        val green = centroid(green)
        val tee = tees.getValue(Tee.YELLOW)
        val part = (meters / distance(tee, green)).coerceAtMost(1.0)
        return Coordinate(green.lat + (tee.lat - green.lat) * part, green.lon + (tee.lon - green.lon) * part)
    }

    private fun useFakeGps() {
        @Suppress("DEPRECATION") // De nieuwe manier bestaat pas vanaf Android 12.
        manager.addTestProvider(GPS_PROVIDER, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        manager.setTestProviderEnabled(GPS_PROVIDER, true)
    }

    /** Stuurt metingen tot het scherm dit toont. */
    private fun measureAt(place: Coordinate, shown: String, accuracy: Float = 4f) = rule.waitUntil("Toont niet: $shown", 20_000) {
        send(place, accuracy)
        rule.onAllNodesWithContentDescription(shown).fetchSemanticsNodes().isNotEmpty()
    }

    private fun send(place: Coordinate, accuracy: Float) {
        manager.setTestProviderLocation(GPS_PROVIDER, Location(GPS_PROVIDER).apply {
            latitude = place.lat
            longitude = place.lon
            this.accuracy = accuracy
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        Thread.sleep(100)
    }

    private fun note(name: String, text: String) {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(folder).mkdirs()
        File(folder, "$name.txt").writeText(text)
    }

    private fun tap(name: String) = rule.onNodeWithContentDescription(name).performClick()

    private fun swipe(up: Boolean) {
        rule.onRoot().performTouchInput { if (up) swipeUp(durationMillis = 150) else swipeDown(durationMillis = 150) }
        rule.waitForIdle()
    }

    private fun scrollTo(text: String, up: Boolean) {
        repeat(25) {
            val node = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().firstOrNull()
            // Ruim in beeld, want aan de rand van het ronde scherm raak je de regel niet.
            if (node != null && node.boundsInRoot.center.y / rule.activity.window.decorView.height in 0.2f..0.8f) return
            rule.onRoot().performTouchInput {
                if (up) swipeUp(height * 0.65f, height * 0.4f, 400) else swipeDown(height * 0.4f, height * 0.65f, 400)
            }
            rule.waitForIdle()
        }
        error("Niet gevonden: $text")
    }

    /** Komt na afloop bij de schermafbeeldingen van GitHub Actions. */
    private fun shot(name: String) {
        rule.waitForIdle()
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object {
        private val instrumentation = InstrumentationRegistry.getInstrumentation()

        private fun shell(command: String) =
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

        /** Draait voordat de app opent. */
        @BeforeClass @JvmStatic fun prepare() {
            val app = instrumentation.targetContext
            // Anders gaat het horloge na een tijdje zelf naar de wijzerplaat: tikken van een test telt niet als gebruik.
            shell("svc power stayon true")
            shell("settings put system screen_off_timeout 1800000")
            shell("appops set ${app.packageName} android:mock_location allow")
            val notifications = listOf("POST_NOTIFICATIONS").filter { Build.VERSION.SDK_INT >= 33 }
            for (name in listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION") + notifications) {
                instrumentation.uiAutomation.grantRuntimePermission(app.packageName, "android.permission.$name")
            }
            // Verzonnen tas en handicap, dezelfde als bij de schermafbeeldingen van de iPhone-app.
            val clubs = mapOf("D" to 200, "3w" to 180, "5h" to 160, "6i" to 140, "7i" to 130, "8i" to 120, "9i" to 110, "PW" to 95, "SW" to 70)
            val phone = PhoneData(Player(handicap = 18.4), clubs, Bag(clubs.keys + "P"))
            File(app.filesDir, "phone.json").writeText(Model.json.encodeToString(phone))
        }
    }
}
