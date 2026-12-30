package nl.golfgps.wear

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import android.os.SystemClock
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Fix
import java.time.Instant

/** De gps van het horloge zelf, dus ook zonder telefoon in de buurt. */
class Gps(private val context: Context, private val model: Model) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val hasGps get() = GPS_PROVIDER in manager.allProviders
    val isOff: Boolean get() = hasGps && !manager.isProviderEnabled(GPS_PROVIDER)

    fun has(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // problem() kijkt dat na.
    fun start() {
        model.problem = problem()
        if (hasGps && has(ACCESS_FINE_LOCATION)) manager.requestLocationUpdates(GPS_PROVIDER, 1000, 0f, this)
    }

    fun stop() = manager.removeUpdates(this)

    private fun problem() = when {
        !hasGps -> "Horloge zonder gps"
        !has(ACCESS_FINE_LOCATION) -> if (has(ACCESS_COARSE_LOCATION)) "Exacte locatie uit" else "Locatie staat uit"
        isOff -> "Locatie staat uit"
        else -> null
    }

    override fun onLocationChanged(location: Location) {
        // De leeftijd van de meting, want de klok van de satelliet kan afwijken van die van het horloge.
        val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        model.fix = Fix(
            Coordinate(location.latitude, location.longitude),
            if (location.hasAccuracy()) location.accuracy.toDouble() else -1.0,
            Instant.now().minusNanos(age),
        )
        model.placeStroke()
    }

    override fun onProviderEnabled(provider: String) { model.problem = problem() }
    override fun onProviderDisabled(provider: String) { model.problem = problem() }
}
