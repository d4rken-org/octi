package eu.darken.octi.modules.connectivity.ui.dashboard

import eu.darken.octi.modules.connectivity.core.ConnectivityInfo.ConnectionType

internal fun connectionLabel(base: String, type: ConnectionType?, vpn: Boolean?): String = when {
    vpn != true -> base
    type == null || type == ConnectionType.NONE -> "VPN"
    else -> "$base · VPN"
}
