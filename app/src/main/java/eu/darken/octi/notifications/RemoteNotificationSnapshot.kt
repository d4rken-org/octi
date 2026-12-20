package eu.darken.octi.notifications

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Metadata only: notification text, title and Android notification keys are not exported. */
@Serializable
data class RemoteNotificationSnapshot(
    @SerialName("version") val version: Int = 1,
    @SerialName("notifications") val notifications: List<Entry> = emptyList(),
) {
    init {
        require(version == 1)
        require(notifications.size <= MAX_ENTRIES)
    }

    @Serializable
    data class Entry(
        @SerialName("id") val id: String,
        @SerialName("packageName") val packageName: String,
        @SerialName("postedAtMillis") val postedAtMillis: Long,
    )

    override fun toString() = "RemoteNotificationSnapshot(count=${notifications.size})"

    companion object {
        const val MAX_ENTRIES = 100

        fun fromLocal(items: Map<String, RemoteNotificationListener.NotificationMetadata>): RemoteNotificationSnapshot =
            RemoteNotificationSnapshot(notifications = items.entries
                .sortedByDescending { it.value.postedAtMillis }
                .take(MAX_ENTRIES)
                .map { (key, value) ->
                    Entry(
                        id = java.util.UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString(),
                        packageName = value.packageName,
                        postedAtMillis = value.postedAtMillis,
                    )
                })
    }
}
