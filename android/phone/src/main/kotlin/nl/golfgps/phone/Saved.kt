package nl.golfgps.phone

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.reflect.KProperty

private val json = Json { ignoreUnknownKeys = true }

/** Een waarde die bij elke wijziging bewaard wordt, en die het scherm laat meeveranderen. */
class Saved<T>(private val store: SharedPreferences, private val key: String, private val kind: KSerializer<T>, default: () -> T) {
    private val state = mutableStateOf(load() ?: default())

    operator fun getValue(owner: Any?, property: KProperty<*>): T = state.value
    operator fun setValue(owner: Any?, property: KProperty<*>, value: T) {
        state.value = value
        // Android schrijft dit weg voordat het de app afsluit.
        store.edit { putString(key, json.encodeToString(kind, value)) }
    }

    private fun load(): T? {
        val text = store.getString(key, null) ?: return null
        return try {
            json.decodeFromString(kind, text)
        } catch (_: IllegalArgumentException) { // ook SerializationException
            // Onleesbaar na een update: bewaar het origineel voordat het overschreven wordt.
            store.edit { putString("$key.unreadable", text) }
            null
        }
    }
}

inline fun <reified T> SharedPreferences.saved(key: String, noinline default: () -> T) = Saved(this, key, serializer<T>(), default)
