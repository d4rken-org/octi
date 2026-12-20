package eu.darken.octi.common

import eu.darken.octi.common.TemperatureFormatter.TemperatureUnit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TemperatureFormatterTest {
    @Test
    fun automaticAndUnknownPreferencesUseSystemDefaults() {
        assertNull(TemperatureUnit.fromPreference("AUTO"))
        assertNull(TemperatureUnit.fromPreference("unknown"))
    }

    @Test
    fun explicitPreferencesSelectScale() {
        assertEquals("0°C", TemperatureUnit.fromPreference("CELSIUS")?.format(0f))
        assertEquals("32°F", TemperatureUnit.fromPreference("FAHRENHEIT")?.format(0f))
        assertEquals("212°F", TemperatureUnit.FAHRENHEIT.format(100f))
        assertEquals("-40°F", TemperatureUnit.FAHRENHEIT.format(-40f))
    }
}
