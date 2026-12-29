package nl.golfgps.phone

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Fix
import java.time.Instant

/** De gps-chip zelf, zonder diensten van Google: buiten op de baan is die het nauwkeurigst. */
class LocationSource(private val context: Context) : LocationListener {
    enum class Problem { OFF, NOT_ALLOWED, IMPRECISE }

    private val manager = context.getSystemService(LocationManager::class.java)
    var fix by mutableStateOf<Fix?>(null)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set
    /** De speler heeft de vraag om toestemming beantwoord. Daarvoor is "niet toegestaan" nog geen probleem. */
    var wasAsked = false
    /** Metingen van voor een herstart tellen niet. */
    private var since = Instant.MIN
    private var isListening = false

    /** Na een herstart staat de oude plek er nog, tot de eerste nieuwe meting. */
    val isRestarting: Boolean get() = fix?.let { it.time < since } ?: false

    private fun has(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED
    val isAllowed: Boolean get() = has(ACCESS_FINE_LOCATION)

    /** Kijkt elke seconde opnieuw, want de speler kan de locatie of de toestemming intussen wijzigen. */
    fun check(needed: Boolean) {
        problem = when {
            isAllowed -> if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) null else Problem.OFF
            !wasAsked -> null
            has(ACCESS_COARSE_LOCATION) -> Problem.IMPRECISE
            else -> Problem.NOT_ALLOWED
        }
        if (needed && isAllowed) listen() else stop()
    }

    @SuppressLint("MissingPermission") // `check` kijkt naar de toestemming.
    private fun listen() {
        if (isListening || LocationManager.GPS_PROVIDER !in manager.allProviders) return
        isListening = true
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this, Looper.getMainLooper())
    }

    fun stop() {
        if (isListening) manager.removeUpdates(this)
        isListening = false
    }

    /** Vraagt Android opnieuw om een plek. De oude blijft staan tot er een nieuwe is. */
    fun restart() {
        stop()
        since = Instant.now()
        if (isAllowed) listen()
    }

    override fun onLocationChanged(location: Location) {
        // De klok van de gps kan afwijken van die van de telefoon: reken met hoe oud de meting is.
        val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos).coerceAtLeast(0)
        val time = Instant.now().minusNanos(age)
        if (time < since) return
        val accuracy = if (location.hasAccuracy()) location.accuracy.toDouble() else -1.0
        fix = Fix(Coordinate(location.latitude, location.longitude), accuracy, time)
    }

    // Verplicht op Android 10 en ouder: daar hebben deze functies nog geen inhoud, en zonder deze regels stopt de app.
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Alleen nog voor oude Android-versies")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}
