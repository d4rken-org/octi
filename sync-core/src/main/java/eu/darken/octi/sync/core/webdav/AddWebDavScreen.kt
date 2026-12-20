package eu.darken.octi.sync.core.webdav

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.error.ErrorEventHandler
import eu.darken.octi.common.navigation.Nav
import eu.darken.octi.common.navigation.NavigationEventHandler
import eu.darken.octi.common.uix.ViewModel4
import eu.darken.octi.sync.R
import eu.darken.octi.sync.core.SyncManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject

@HiltViewModel
class AddWebDavVM @Inject constructor(
    dispatcherProvider: DispatcherProvider,
    private val hub: WebDavHub,
    private val manager: SyncManager,
) : ViewModel4(dispatcherProvider) {
    val generatedKey by lazy { hub.newKey() }
    val busy = MutableStateFlow(false)
    val failure = MutableStateFlow<Int?>(null)

    fun connect(url: String, user: String, password: String, key: String, linking: Boolean) = launch {
        if (!busy.compareAndSet(false, true)) return@launch
        failure.value = null
        try {
            hub.connect(url, user, password, key, linking)
            manager.connectors.first { list -> list.any { it is WebDavConnector } }
            manager.requestSync()
            popTo(Nav.Sync.List)
        } catch (e: CancellationException) {
            throw e
        } catch (_: WebDavConflict) {
            failure.value = R.string.sync_webdav_exists
        } catch (_: Exception) {
            failure.value = R.string.sync_webdav_failure
        } finally {
            busy.value = false
        }
    }
}

@Composable
internal fun AddWebDavScreenHost(linking: Boolean, vm: AddWebDavVM = hiltViewModel()) {
    ErrorEventHandler(vm)
    NavigationEventHandler(vm)
    val busy by vm.busy.collectAsState()
    val failure by vm.failure.collectAsState()
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var key by remember(linking) { mutableStateOf(if (linking) "" else vm.generatedKey) }
    var reveal by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("WebDAV", style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.sync_webdav_type_collection_description))
            OutlinedTextField(url, { url = it }, singleLine = true, enabled = !busy,
                label = { Text("https://server.example/octi/") })
            OutlinedTextField(user, { user = it }, singleLine = true, enabled = !busy,
                label = { Text(stringResource(R.string.sync_webdav_user)) })
            OutlinedTextField(password, { password = it }, singleLine = true, enabled = !busy,
                visualTransformation = PasswordVisualTransformation(), label = { Text("Password") })
            Text(stringResource(if (linking) R.string.sync_webdav_link else R.string.sync_webdav_save))
            OutlinedTextField(key, { if (linking) key = it }, readOnly = !linking, enabled = !busy,
                visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                label = { Text(stringResource(R.string.sync_webdav_key)) })
            TextButton(onClick = { reveal = !reveal }) {
                Text(stringResource(if (reveal) R.string.sync_webdav_hide else R.string.sync_webdav_show))
            }
            if (!linking) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(saved, { saved = it })
                Text(stringResource(R.string.sync_webdav_saved))
            }
            failure?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !busy && (linking || saved) && url.isNotBlank() && user.isNotBlank() &&
                    password.isNotEmpty() && key.isNotBlank(),
                onClick = { vm.connect(url, user, password, key, linking) },
            ) { Text(stringResource(R.string.sync_webdav_connect)) }
            if (busy) LinearProgressIndicator()
            TextButton(onClick = { vm.navUp() }, enabled = !busy) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    }
}
