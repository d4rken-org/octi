package eu.darken.octi.modules.connectivity.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BluetoothCompatibilityTest {
    @Test
    fun olderRecordsHaveNoBluetoothData() {
        val old = ConnectivityInfo(null, null, null, null, null, null)
        val wire = Json.encodeToString(old)
        assertFalse(wire.contains("bluetoothDevices"))
        val decoded = Json.decodeFromString<ConnectivityInfo>(wire)
        assertNull(decoded.bluetoothDevices)
    }

    @Test
    fun emptyDeviceListIsDistinctFromMissingPermission() {
        val enabled = ConnectivityInfo(null, null, null, null, null, null, bluetoothDevices = emptyList())
        assertEquals(enabled, Json.decodeFromString<ConnectivityInfo>(Json.encodeToString(enabled)))
    }
}
