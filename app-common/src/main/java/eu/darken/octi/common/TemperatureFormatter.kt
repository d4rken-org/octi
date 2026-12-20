package eu.darken.octi.common

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.core.text.util.LocalePreferences

class TemperatureFormatter(
    private val context: Context,
    temperatureUnitOverride: TemperatureUnit? = null,
) {

    private val temperatureUnit: TemperatureUnit = temperatureUnitOverride ?: getTemperatureUnit()

    fun formatTemperature(tempCelsius: Float): String = temperatureUnit.format(tempCelsius)

    private fun getTemperatureUnit(): TemperatureUnit = if (hasApiLevel(Build.VERSION_CODES.N)) {
        try {
            when (LocalePreferences.getTemperatureUnit()) {
                LocalePreferences.TemperatureUnit.FAHRENHEIT -> TemperatureUnit.FAHRENHEIT
                else -> TemperatureUnit.CELSIUS
            }
        } catch (_: Exception) {
            getTemperatureUnitFromLocale()
        }
    } else {
        getTemperatureUnitFromLocale()
    }

    private fun getTemperatureUnitFromLocale(): TemperatureUnit {
        val locale = if (hasApiLevel(Build.VERSION_CODES.N)) {
            @SuppressLint("NewApi")
            context.resources.configuration.locales[0]
        } else {
            @Suppress("DEPRECATION")
            context.resources.configuration.locale
        }
        val country = locale.country

        return if (FAHRENHEIT_COUNTRIES.contains(country)) TemperatureUnit.FAHRENHEIT else TemperatureUnit.CELSIUS
    }

    enum class TemperatureUnit {
        CELSIUS,
        FAHRENHEIT;

        fun format(celsius: Float): String = when (this) {
            CELSIUS -> "${celsius.toInt()}°C"
            FAHRENHEIT -> "${(celsius * 9f / 5f + 32f).toInt()}°F"
        }

        companion object {
            fun fromPreference(value: String): TemperatureUnit? = entries.firstOrNull { it.name == value }
        }
    }

    companion object {
        private val FAHRENHEIT_COUNTRIES = setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")
    }
}
