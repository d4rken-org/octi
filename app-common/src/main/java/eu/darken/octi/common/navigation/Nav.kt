package eu.darken.octi.common.navigation

import eu.darken.octi.common.navigation.NavigationDestination
import kotlinx.serialization.Serializable

object Nav {
    sealed interface Main : NavigationDestination {
        @Serializable
        data object Dashboard : Main

        @Serializable
        data object Welcome : Main

        @Serializable
        data object Privacy : Main

        @Serializable
        data object Connect : Main

        @Serializable
        data class Upgrade(
            val forced: Boolean = false,
            val manage: Boolean = false,
        ) : Main

        @Serializable
        data class AppsList(val deviceId: String) : Main

        @Serializable
        data class PowerAlerts(val deviceId: String) : Main

        @Serializable
        data class FileShareList(
            val deviceId: String? = null,
            val autoAction: AutoAction? = null,
            val incomingShareToken: String? = null,
        ) : Main {
            @Serializable
            enum class AutoAction { UPLOAD, DOWNLOAD_LATEST, INCOMING_SHARE }
        }
    }

    sealed interface Sync : NavigationDestination {
        @Serializable
        data object List : Sync

        @Serializable
        data object Add : Sync

        @Serializable
        data class AddPicker(val mode: Mode) : Sync {
            @Serializable
            enum class Mode { CREATE, LINK }
        }

        @Serializable
        data class AddWebDav(val linking: Boolean = false) : Sync

        @Serializable
        data class AddGDrive(val linking: Boolean = false) : Sync

        @Serializable
        data object AddOctiServer : Sync

        @Serializable
        data class OctiServerLinkHost(val connectorId: String) : Sync

        @Serializable
        data object OctiServerLinkClient : Sync

        @Serializable
        data class Devices(val connectorId: String, val deviceId: String? = null) : Sync
    }

    sealed interface Settings : NavigationDestination {
        @Serializable
        data object Index : Settings

        @Serializable
        data object General : Settings

        @Serializable
        data object Support : Settings

        @Serializable
        data object Acknowledgements : Settings

        @Serializable
        data object Ecosystem : Settings

        @Serializable
        data object Modules : Settings

        @Serializable
        data object Sync : Settings

        @Serializable
        data object ContactSupport : Settings
    }
}
