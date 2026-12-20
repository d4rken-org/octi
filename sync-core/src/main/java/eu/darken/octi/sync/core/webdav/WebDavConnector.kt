package eu.darken.octi.sync.core.webdav

import eu.darken.octi.common.sync.ConnectorType
import eu.darken.octi.module.core.ModuleId
import eu.darken.octi.sync.core.*
import eu.darken.octi.sync.core.encryption.PayloadEncryption
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant

@Serializable
internal class DavModule(val time: Long, val bytes: String)

@Serializable
internal class DavArchive(
    val version: Int = 1,
    val devices: Map<String, Map<String, DavModule>> = emptyMap(),
) {
    init { require(version == 1) }
}

/** One encrypted collection object. Every retry starts with the latest complete remote version. */
internal class DavStore(private val transport: WebDavTransport, private val cipher: PayloadEncryption) {
    private val name = "octi-v1.bin"
    private val aad = name.toByteArray()

    suspend fun open(create: Boolean) {
        transport.verifyCollection()
        if (create) {
            transport.write(name, encode(DavArchive()), null)
        }
        load()
    }

    private fun encode(archive: DavArchive) =
        cipher.encrypt(Json.encodeToString(archive).toByteArray().toByteString(), aad).toByteArray()

    private suspend fun load(): Pair<DavArchive, String> {
        val version = transport.read(name) ?: throw IOException("Missing Octi archive")
        val plain = cipher.decrypt(version.bytes.toByteString(), aad)
        return Json.decodeFromString<DavArchive>(plain.utf8()) to version.etag
    }

    suspend fun transact(change: ((DavArchive) -> DavArchive)?): DavArchive {
        repeat(3) { attempt ->
            val (old, tag) = load()
            if (change == null) return old
            val updated = change(old)
            try {
                transport.write(name, encode(updated), tag)
                return updated
            } catch (e: WebDavConflict) {
                if (attempt == 2) throw e
                delay(150L * (attempt + 1))
            }
        }
        throw WebDavConflict()
    }
}

internal class WebDavConnector(
    account: String,
    override val accountLabel: String,
    private val store: DavStore,
    private val syncSettings: SyncSettings,
    private val hashes: ConnectorSyncState,
) : SyncConnector {
    override val identifier = ConnectorId(ConnectorType.WEBDAV, "v1", account)
    override val capabilities = ConnectorCapabilities(DeviceRemovalPolicy.REMOVE_LOCAL_ONLY)
    private data class Status(
        override val lastActionAt: Instant? = null,
        override val lastFullReadAt: Instant? = null,
        override val deviceMetadata: List<DeviceMetadata> = emptyList(),
        override val lastError: Exception? = null,
        override val isAvailable: Boolean = true,
    ) : SyncConnectorState

    private val status = MutableStateFlow(Status())
    override val state: Flow<SyncConnectorState> = status
    private val reads = MutableStateFlow<SyncRead?>(null)
    override val data: Flow<SyncRead?> = reads

    private val processor = ConnectorProcessor(identifier, syncSettings) { command ->
        try {
            when (command) {
                is ConnectorCommand.Pause -> {
                    syncSettings.pauseConnector(identifier, command.reason)
                    status.update { it.copy(lastFullReadAt = null) }
                }
                ConnectorCommand.Resume -> {
                    syncSettings.resumeConnector(identifier)
                    status.update { it.copy(lastFullReadAt = null) }
                }
                ConnectorCommand.Reset -> {
                    hashes.clearConnector(identifier)
                    reads.value = null
                    status.value = Status()
                }
                is ConnectorCommand.DeleteDevice -> {
                    val archive = store.transact { DavArchive(devices = it.devices - command.deviceId.id) }
                    if (command.deviceId == syncSettings.deviceId) hashes.clearConnector(identifier)
                    publish(archive)
                }
                is ConnectorCommand.Sync -> sync(command.options)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status.update { it.copy(lastError = e) }
            throw e
        }
    }

    override val operations: StateFlow<List<ConnectorOperation>> get() = processor.operations
    override val completions: SharedFlow<ConnectorOperation.Terminal> get() = processor.completions
    override fun submit(command: ConnectorCommand): OperationId = processor.submit(command)
    override fun submitExclusive(command: ConnectorCommand): OperationId = processor.submitExclusive(command)
    override suspend fun await(id: OperationId): ConnectorOperation.Terminal = processor.await(id)
    override fun cancel(id: OperationId): Boolean = processor.cancel(id)
    override fun dismiss(id: OperationId) = processor.dismiss(id)

    /** Start the processor loop. Called by the hub after construction with a connector-lifetime scope. */
    fun start(processorScope: CoroutineScope): Job = processor.start(processorScope)

    private suspend fun sync(options: SyncOptions) {
        val changes = options.writePayload.filter { options.writeData && it.module.blobs.isNullOrEmpty() }
        val id = syncSettings.deviceId.id
        val archive = if (changes.isEmpty()) store.transact(null) else store.transact { old ->
            val modules = old.devices[id].orEmpty().toMutableMap()
            val now = Clock.System.now().toEpochMilliseconds()
            for ((module, _) in changes) {
                modules[module.moduleId.id] = DavModule(now, module.payload.base64())
            }
            DavArchive(devices = old.devices + (id to modules))
        }
        changes.forEach { hashes.setHash(identifier, it.module.moduleId, it.expectedHash) }
        if (options.readData) publish(archive) else status.update {
            it.copy(lastActionAt = Clock.System.now(), lastError = null)
        }
    }

    private fun publish(archive: DavArchive) {
        val snapshot = object : SyncRead {
            override val connectorId = identifier
            override val devices: List<SyncRead.Device> = archive.devices.map { (id, entries) ->
                object : SyncRead.Device {
                    override val deviceId = DeviceId(id)
                    override val modules: List<SyncRead.Device.Module> = entries.map { (key, entry) ->
                        object : SyncRead.Device.Module {
                            override val connectorId = identifier
                            override val deviceId = DeviceId(id)
                            override val moduleId = ModuleId(key)
                            override val modifiedAt = Instant.fromEpochMilliseconds(entry.time)
                            override val payload = entry.bytes.decodeBase64() ?: throw IOException("Invalid module")
                        }
                    }
                }
            }
        }
        reads.value = snapshot
        val now = Clock.System.now()
        status.value = Status(now, now, snapshot.devices.map { device ->
            DeviceMetadata(device.deviceId, lastSeen = device.modules.maxOfOrNull { it.modifiedAt })
        })
    }
}
