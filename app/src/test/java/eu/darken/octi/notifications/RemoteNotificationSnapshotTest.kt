package eu.darken.octi.notifications

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class RemoteNotificationSnapshotTest {
    @Test
    fun roundTrip() {
        val snapshot = RemoteNotificationSnapshot.fromLocal(mapOf(
            "private-key" to RemoteNotificationListener.NotificationMetadata("example.app", 123L),
        ))
        val encoded = Json.encodeToString(RemoteNotificationSnapshot.serializer(), snapshot)
        assertFalse(encoded.contains("private-key"))
        assertEquals(snapshot, Json.decodeFromString(RemoteNotificationSnapshot.serializer(), encoded))
    }

    @Test
    fun limitsEntries() {
        val items = (0..150).associate { it.toString() to
            RemoteNotificationListener.NotificationMetadata("example.app", it.toLong()) }
        val snapshot = RemoteNotificationSnapshot.fromLocal(items)
        assertEquals(100, snapshot.notifications.size)
        assertEquals(150L, snapshot.notifications.first().postedAtMillis)
    }

    @Test
    fun onlyExplicitlyAllowedAppsArePublished() {
        val items = mapOf(
            "one" to RemoteNotificationListener.NotificationMetadata("org.allowed", 1L),
            "two" to RemoteNotificationListener.NotificationMetadata("org.private", 2L),
        )
        val options = NotificationOptions(true, setOf("org.allowed"), false)
        val snapshot = options.snapshot(items)
        assertEquals(listOf("org.allowed"), snapshot.notifications.map { it.packageName })
        assertFalse(snapshot.toString().contains("org.allowed"))
        assertEquals(emptyList<RemoteNotificationSnapshot.Entry>(), options.copy(enabled = false).snapshot(items).notifications)
        assertEquals(RemoteNotificationSnapshot(), options.copy(packages = emptySet()).snapshot(items))
    }
}
