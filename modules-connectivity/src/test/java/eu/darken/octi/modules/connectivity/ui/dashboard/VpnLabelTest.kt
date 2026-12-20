package eu.darken.octi.modules.connectivity.ui.dashboard

import eu.darken.octi.modules.connectivity.core.ConnectivityInfo.ConnectionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VpnLabelTest {
    @Test
    fun activeVpnDoesNotDisplayDisconnectedTransport() {
        assertEquals("VPN", connectionLabel("None", ConnectionType.NONE, true))
        assertEquals("VPN", connectionLabel("Unknown", null, true))
        assertEquals("Wi-Fi · VPN", connectionLabel("Wi-Fi", ConnectionType.WIFI, true))
    }

    @Test
    fun olderDevicesAndInactiveVpnKeepTransportLabel() {
        assertEquals("Wi-Fi", connectionLabel("Wi-Fi", ConnectionType.WIFI, null))
        assertEquals("Wi-Fi", connectionLabel("Wi-Fi", ConnectionType.WIFI, false))
    }
}
