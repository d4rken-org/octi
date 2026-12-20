package eu.darken.octi.sync.core.webdav

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.sync.ConnectorType
import eu.darken.octi.sync.core.*
import eu.darken.octi.sync.core.encryption.EncryptionMode
import eu.darken.octi.sync.core.encryption.PayloadEncryption
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okio.ByteString.Companion.decodeBase64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private class Account(
    val url: String,
    val user: String,
    val password: String,
    val key: String,
    val id: String = UUID.randomUUID().toString(),
) {
    fun store(client: OkHttpClient): DavStore {
        val keyset = PayloadEncryption.KeySet(EncryptionMode.AES256_GCM_SIV.typeString, requireNotNull(key.decodeBase64()))
        return DavStore(WebDavTransport(client, url.toHttpUrl(), user, password), PayloadEncryption(keyset))
    }
}

@Suppress("DEPRECATION")
@Singleton
class WebDavHub @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
    private val settings: SyncSettings,
    private val hashes: ConnectorSyncState,
) : ConnectorHub {
    private val client by lazy { OkHttpClient() }
    private val prefs by lazy {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "octi_webdav", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
    private val lock = Mutex()
    private val live = MutableStateFlow<List<SyncConnector>>(emptyList())
    private var processor: Job? = null
    private var loaded = false

    override val connectors: Flow<Collection<SyncConnector>> = live.onStart {
        withContext(Dispatchers.IO) {
            lock.withLock {
                // A failed keystore restore must not prevent other backends from loading.
                try {
                    restore()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    android.util.Log.w("WebDAV", "Stored account could not be opened")
                }
            }
        }
    }

    private fun restore() {
        if (loaded) return
        prefs.getString("account", null)?.let { activate(Json.decodeFromString<Account>(it)) }
        loaded = true
    }

    private fun activate(account: Account) {
        val connector = WebDavConnector(account.id, account.url.toHttpUrl().host, account.store(client), settings, hashes)
        processor = connector.start(scope + Dispatchers.IO)
        live.value = listOf(connector)
    }

    fun newKey(): String = PayloadEncryption().exportKeyset().key.base64()

    suspend fun connect(url: String, user: String, password: String, key: String, linking: Boolean) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                restore()
                check(live.value.isEmpty()) { "Disconnect existing WebDAV account first" }
                val account = Account(url.trim().trimEnd('/') + "/", user, password, key.trim())
                account.store(client).open(create = !linking)
                check(prefs.edit().putString("account", Json.encodeToString(account)).commit())
                activate(account)
            }
        }

    override suspend fun owns(connectorId: ConnectorId) = connectorId.type == ConnectorType.WEBDAV

    override suspend fun remove(connectorId: ConnectorId) = withContext(Dispatchers.IO) {
        lock.withLock {
            val connector = live.value.singleOrNull { it.identifier == connectorId } ?: return@withLock
            connector.execute(ConnectorCommand.DeleteDevice(settings.deviceId))
            check(prefs.edit().remove("account").commit())
            live.value = emptyList()
            processor?.cancel()
            processor = null
            hashes.clearConnector(connectorId)
        }
    }
}
