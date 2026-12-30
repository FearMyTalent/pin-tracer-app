package nl.golfgps.wear

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import androidx.wear.ongoing.OngoingActivity
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import nl.golfgps.core.Course
import java.time.Instant

class MainActivity : ComponentActivity() {
    lateinit var model: Model
        private set
    private lateinit var gps: Gps
    /** Arm omlaag: sinds wanneer het scherm gedimd is. */
    private var dimmedAt by mutableStateOf<Instant?>(null)
    var isAmbient: Boolean
        get() = dimmedAt != null
        set(new) { dimmedAt = if (new) dimmedAt ?: Instant.now() else null }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    private val permissions = registerForActivityResult(RequestMultiplePermissions()) {
        gps.stop()
        gps.start()
        showOngoing(model.round != null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = Model(Model.COURSES.map { id -> Course.parse(assets.open("$id.geojson").bufferedReader().use { it.readText() }) }, filesDir)
        gps = Gps(this, model)
        // Niet rememberAmbientModeManager van Compose: die laat de app op Wear OS 3 crashen.
        lifecycle.addObserver(AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) { isAmbient = true }
            // Gedimd loopt er niets, alleen eens per minuut de klok.
            override fun onUpdateAmbient() = model.tick()
            override fun onExitAmbient() { isAmbient = false }
        }))
        setContent { App(this) }
        lifecycleScope.launch {
            snapshotFlow { model.round != null }.collectLatest { plays ->
                if (plays && !gps.has(ACCESS_FINE_LOCATION)) askPermissions()
                showOngoing(plays)
            }
        }
        val link = PhoneLink(this, model)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                link.start()
                try {
                    snapshotFlow { model.rounds }.collect { link.send() }
                } finally {
                    link.stop()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Meten kost de meeste stroom: alleen als het nodig is.
                snapshotFlow { model.needsGps(dimmedAt) }.collectLatest { if (it) play() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Oudere horloges gaan bij het dimmen naar de wijzerplaat. Kom je dan terug, dan is het scherm aan.
        isAmbient = false
    }

    private suspend fun play() = coroutineScope {
        launch { followWind() }
        gps.start()
        try {
            while (true) {
                model.tick()
                delay(1000)
            }
        } finally {
            gps.stop()
        }
    }

    private var windTime = 0L

    /** De weerdienst rekent per kwartier. Lukt het niet, dan na een minuut opnieuw. Een uur oude wind zegt niets meer. */
    private suspend fun followWind() {
        while (true) {
            val age = System.currentTimeMillis() - windTime
            if (age > 3_600_000) model.wind = null
            if (model.phone.showsClubs && model.phone.clubs.isNotEmpty() && (model.wind == null || age > 900_000)) {
                val course = model.course
                fetchWind(course)?.let {
                    if (course == model.course) model.wind = it
                    windTime = System.currentTimeMillis()
                }
            }
            delay(60_000)
        }
    }

    private fun askPermissions() {
        val location = arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        permissions.launch(if (Build.VERSION.SDK_INT >= 33) location + POST_NOTIFICATIONS else location)
    }

    /** Na een tik op de melding dat de locatie uit staat. */
    fun fixLocation() {
        when {
            gps.has(ACCESS_FINE_LOCATION) -> if (gps.isOff) startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION) -> askPermissions()
            // Na twee keer weigeren vraagt Android het niet meer: dan kan het alleen bij de instellingen.
            else -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    /** Houdt de app in beeld tijdens de ronde. Ga je naar de wijzerplaat, dan breng je hem met een tik terug. */
    private fun showOngoing(plays: Boolean) {
        if (!plays) return notifications.cancel(1)
        notifications.createNotificationChannel(NotificationChannel("round", "Lopende ronde", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, "round")
            .setSmallIcon(R.drawable.ic_flag)
            .setContentTitle(model.course.name)
            .setContentText("Ronde bezig")
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open)
            .setOngoing(true)
        OngoingActivity.Builder(applicationContext, 1, builder)
            .setStaticIcon(R.drawable.ic_flag).setTouchIntent(open).build().apply(applicationContext)
        notifications.notify(1, builder.build())
    }
}
