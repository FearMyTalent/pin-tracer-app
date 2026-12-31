package nl.golfgps.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/** `speed` in meters per seconde. `from` is de kompasrichting waar de wind vandaan komt. */
data class Wind(val speed: Double, val from: Double, /** In graden Celsius. */ val temperature: Double? = null) {
    enum class Side { BEHIND, AGAINST, LEFT, RIGHT }

    /** Waar de wind heen waait, gezien vanuit de speelrichting: 0 is recht mee, 90 naar rechts. */
    fun turn(direction: Double): Double = (from + 180 - direction + 720) % 360

    /** Van welke kant de wind komt voor een speler die deze kant op slaat. */
    fun side(direction: Double): Side {
        val turn = turn(direction)
        return when {
            turn >= 45 && turn < 135 -> Side.LEFT
            turn in 135.0..225.0 -> Side.AGAINST
            turn > 225 && turn < 315 -> Side.RIGHT
            else -> Side.BEHIND
        }
    }

    /**
     * Hoeveel langer (boven 1) of korter een slag speelt. Vuistregel: 1% per mijl per uur tegen, een half procent mee.
     * Kou telt ook: 0,2% per graad onder de 20.
     */
    // shortcut: gelijk voor elke club, terwijl hoge ballen meer wind vangen. Verfijnen kan zodra de app slagen meet.
    fun factor(direction: Double): Double {
        val along = speed / 0.44704 * cos(turn(direction) * PI / 180)
        return max(0.7, 1 - along * (if (along < 0) 0.01 else 0.005)) * (1 + 0.002 * max(0.0, 20 - (temperature ?: 20.0)))
    }

    /** Meters waarmee de speler rekening houdt. */
    fun plays(meters: Int, direction: Double): Int = (meters * factor(direction)).roundToInt()

    companion object {
        /** Leest het antwoord van Open-Meteo, met `wind_speed_unit=ms`. */
        fun fromOpenMeteo(json: String): Wind = lenientJson.decodeFromString<Answer>(json).current.let { Wind(it.speed, it.direction, it.temperature) }
    }

    @Serializable
    private class Answer(val current: Current)

    @Serializable
    private class Current(
        @SerialName("wind_speed_10m") val speed: Double,
        @SerialName("wind_direction_10m") val direction: Double,
        @SerialName("temperature_2m") val temperature: Double? = null,
    )
}
