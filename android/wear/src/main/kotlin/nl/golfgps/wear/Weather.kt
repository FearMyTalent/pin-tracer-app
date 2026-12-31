package nl.golfgps.wear

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import nl.golfgps.core.Course
import nl.golfgps.core.Wind
import nl.golfgps.core.centroid
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** De wind op de baan, van Open-Meteo. De app stuurt alleen de plek van de baan mee, nooit die van de speler. `null` zonder verbinding. */
suspend fun fetchWind(course: Course): Wind? = withContext(Dispatchers.IO) {
    // Op een kilometer nauwkeurig: het weermodel is niet fijner.
    val place = centroid(course.holes[0].green).let { "latitude=%.2f&longitude=%.2f".format(Locale.ROOT, it.lat, it.lon) }
    val url = URL("https://api.open-meteo.com/v1/forecast?$place&current=wind_speed_10m,wind_direction_10m,temperature_2m&wind_speed_unit=ms")
    try {
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            Wind.fromOpenMeteo(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }
}
