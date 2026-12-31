package nl.golfgps.phone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.golfgps.core.Course
import nl.golfgps.core.Wind
import nl.golfgps.core.centroid
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

/** De wind op de baan, van Open-Meteo. De app stuurt alleen de plek van de baan mee, nooit die van de speler. */
class Weather {
    private class Latest(val wind: Wind, val course: String, val time: Instant)

    private var latest by mutableStateOf<Latest?>(null)
    private var lastTry: Pair<String, Instant>? = null
    /** Vaste wind voor de tests. */
    var demo: Wind? = null

    /** Een uur oude wind zegt niets meer. */
    fun wind(course: Course, now: Instant): Wind? =
        demo ?: latest?.takeIf { it.course == course.id && Duration.between(it.time, now) < Duration.ofHours(1) }?.wind

    /** Elke vijf minuten nieuwe wind; de weerdienst zelf rekent per kwartier. Lukt het niet, dan na een minuut opnieuw; tot die tijd rekent het advies zonder wind. */
    suspend fun refresh(course: Course) {
        val now = Instant.now()
        fun isRecent(id: String?, time: Instant?, seconds: Long) = id == course.id && time != null && now < time.plusSeconds(seconds)
        if (demo != null || isRecent(latest?.course, latest?.time, 300) || isRecent(lastTry?.first, lastTry?.second, 55)) return
        lastTry = course.id to now
        val place = centroid(course.holes[0].green)
        // Op een kilometer nauwkeurig: het weermodel is niet fijner.
        val lat = (place.lat * 100).roundToInt() / 100.0
        val lon = (place.lon * 100).roundToInt() / 100.0
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=wind_speed_10m,wind_direction_10m,temperature_2m&wind_speed_unit=ms"
        val wind = try {
            withContext(Dispatchers.IO) {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                try { Wind.fromOpenMeteo(connection.inputStream.bufferedReader().readText()) } finally { connection.disconnect() }
            }
        } catch (stop: CancellationException) {
            throw stop
        } catch (_: Exception) {
            return // Geen internet of een onleesbaar antwoord: straks opnieuw.
        }
        latest = Latest(wind, course.id, Instant.now())
    }
}
