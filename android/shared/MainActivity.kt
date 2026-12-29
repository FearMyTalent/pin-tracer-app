package nl.golfgps.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*

class MainActivity : Activity() {
    private val ids = listOf("best-golf", "the-duke", "haverleij", "bonte-bij", "loonsche-duynen")
    private val courses by lazy { ids.map { parseCourse(assets.open("$it.geojson").bufferedReader().readText()) } }
    private val prefs by lazy { getPreferences(MODE_PRIVATE) }
    private val gps by lazy { getSystemService(LocationManager::class.java) }
    private var course = 0
    private var hole = 0
    private var here: Location? = null
    private val listener = LocationListener { here = it; show() }
    private lateinit var title: Button
    private lateinit var holeText: TextView
    private lateinit var back: TextView
    private lateinit var middle: TextView
    private lateinit var front: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        course = prefs.getInt("course", 0)
        hole = prefs.getInt("hole", 0)
        val watch = packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        val scale = if (watch) 1f else 2f

        fun text(size: Float) = TextView(this).apply {
            textSize = size * scale; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        }
        title = Button(this).apply {
            isAllCaps = false
            setOnClickListener { course = (course + 1) % ids.size; hole = 0; show() }
        }
        back = text(16f); middle = text(44f); front = text(16f); holeText = text(14f)
        fun step(label: String, by: Int) = Button(this).apply {
            text = label
            setOnClickListener { hole = (hole + by + 18) % 18; show() }
        }
        val nav = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            val w = (if (watch) 44 else 80) * resources.displayMetrics.density
            addView(step("‹", -1), w.toInt(), -2)
            addView(holeText, (w * 1.6f).toInt(), -2)
            addView(step("›", 1), w.toInt(), -2)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            addView(title, -2, -2)
            listOf(back, middle, front, nav).forEach { addView(it, -1, -2) }
        })
        show()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
    }

    private fun show() {
        val c = courses[course]
        val h = c.holes[hole]
        title.text = c.name
        holeText.text = "Hole ${hole + 1}\nPar ${h.par}"
        val d = here?.let { greenDistances(Point(it.latitude, it.longitude), h.green) }
        back.text = "Achter ${d?.back ?: "–"}"
        middle.text = d?.middle?.toString() ?: "GPS…"
        front.text = "Voor ${d?.front ?: "–"}"
        prefs.edit().putInt("course", course).putInt("hole", hole).apply()
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            gps.allProviders.contains(LocationManager.GPS_PROVIDER))
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
    }

    override fun onResume() { super.onResume(); listen() }
    override fun onPause() { super.onPause(); gps.removeUpdates(listener) }
    override fun onRequestPermissionsResult(code: Int, p: Array<String>, r: IntArray) = listen()
}
