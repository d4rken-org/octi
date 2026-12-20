package eu.darken.octi.modules.connectivity.core

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

class BluetoothDevices @Inject constructor(@ApplicationContext private val context: Context) {
    companion object {
        const val FILE = "bluetooth_sharing"
        const val ENABLED = "enabled"

        fun permitted(context: Context) = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private val enabled = callbackFlow {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            trySend(prefs.getBoolean(ENABLED, false))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(prefs.getBoolean(ENABLED, false))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val devices: Flow<List<String>?> = enabled.distinctUntilChanged().flatMapLatest { share ->
        if (!share) flowOf(null) else observe()
    }.distinctUntilChanged()

    @android.annotation.SuppressLint("MissingPermission")
    private fun observe() = callbackFlow<List<String>?> {
        val manager = context.getSystemService(BluetoothManager::class.java)
        val adapter = manager?.adapter
        if (manager == null || adapter == null || !permitted(context)) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val profiles = java.util.concurrent.ConcurrentHashMap<Int, BluetoothProfile>()
        fun refresh() {
            try {
                if (!permitted(context)) {
                    trySend(null)
                    return
                }
                if (!adapter.isEnabled) {
                    trySend(emptyList())
                    return
                }
                val devices = listOf(BluetoothProfile.GATT, BluetoothProfile.GATT_SERVER)
                    .flatMap { manager.getConnectedDevices(it) } + profiles.values.flatMap { it.connectedDevices }
                trySend(devices.distinctBy { it.address }.map { it.name ?: "Bluetooth" }.sorted())
            } catch (_: SecurityException) {
                trySend(null)
            }
        }
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                profiles[profile] = proxy
                if (isClosedForSend) adapter.closeProfileProxy(profile, proxy) else refresh()
            }
            override fun onServiceDisconnected(profile: Int) {
                profiles.remove(profile)
                refresh()
            }
        }
        try {
            for (type in listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)) {
                adapter.getProfileProxy(context, listener, type)
            }
        } catch (_: SecurityException) {
            trySend(null)
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) = refresh()
        }
        val filter = android.content.IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
        refresh()
        // Some BLE stacks do not deliver ACL changes to third-party apps.
        val fallback = launch { while (true) { delay(300_000); refresh() } }
        awaitClose {
            fallback.cancel()
            context.unregisterReceiver(receiver)
            profiles.forEach { (type, proxy) -> adapter.closeProfileProxy(type, proxy) }
        }
    }
}
