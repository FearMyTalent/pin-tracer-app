package nl.golfgps.phone

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalModel = compositionLocalOf<AppModel> { error("Geen model") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val model = (application as PinTracerApp).model
        val watch = WatchLink(this, model)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                watch.start()
                try {
                    while (true) {
                        model.tick()
                        watch.send()
                        delay(1000)
                    }
                } finally {
                    // Gps alleen als de app op het scherm staat.
                    model.location.stop()
                    watch.send()
                    watch.stop()
                }
            }
        }
        setContent {
            CompositionLocalProvider(LocalModel provides model) { PinTracerTheme { Root(model) } }
        }
    }
}

@Composable
private fun Root(model: AppModel) {
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { model.location.wasAsked = true }
    LaunchedEffect(model.isPlaying) {
        if (model.isPlaying && !model.location.isAllowed) ask.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
    }
    val round = model.round
    if (model.isPlaying && round != null) HoleScreen(round) else HomeScreen()
}
