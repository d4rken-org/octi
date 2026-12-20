package eu.darken.octi.notifications

import dagger.Reusable
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.serialization.fromJson
import eu.darken.octi.common.serialization.toByteString
import eu.darken.octi.module.core.ModuleSerializer
import kotlinx.serialization.json.Json
import okio.ByteString
import javax.inject.Inject

@Reusable
class RemoteNotificationSerializer @Inject constructor(
    private val json: Json,
) : ModuleSerializer<RemoteNotificationSnapshot> {

    override fun serialize(item: RemoteNotificationSnapshot): ByteString = json.toByteString(item)

    override fun deserialize(raw: ByteString): RemoteNotificationSnapshot = json.fromJson(raw)

    companion object {
        val TAG = logTag("Module", "RemoteNotification", "Serializer")
    }
}
