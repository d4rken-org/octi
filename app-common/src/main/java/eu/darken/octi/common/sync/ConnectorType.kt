package eu.darken.octi.common.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ConnectorType(val typeId: String) {
    @SerialName("webdav") WEBDAV("webdav"),
    @SerialName("gdrive") GDRIVE("gdrive"),
    @SerialName("kserver") OCTISERVER("kserver"),
}
