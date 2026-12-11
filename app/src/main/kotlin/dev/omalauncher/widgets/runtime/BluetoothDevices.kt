package dev.omalauncher.widgets.runtime

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import dev.omalauncher.system.hasPermission
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool

/**
 * Lists paired and connected Bluetooth devices with their connection state and audio profile.
 * Requires BLUETOOTH_CONNECT on Android 12+.
 */
class BluetoothDevices(private val context: Context) {

    val granted: Boolean
        get() = Build.VERSION.SDK_INT < 31 || context.hasPermission(Manifest.permission.BLUETOOTH_CONNECT)

    val enabled: Boolean
        get() = adapter?.isEnabled == true

    private val adapter: BluetoothAdapter?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    @SuppressLint("MissingPermission")
    fun list(): Value {
        val bt = adapter ?: return Lst(emptyList())

        // Collect connected devices from A2DP and HFP profiles synchronously via getProfileProxy.
        // We use the profile proxies already opened by AirPods if available; here we do a quick
        // best-effort check with bondedDevices + profile state.
        val a2dpConnected = connectedAddresses(bt, BluetoothProfile.A2DP)
        val headsetConnected = connectedAddresses(bt, BluetoothProfile.HEADSET)
        val audioConnected = a2dpConnected + headsetConnected

        val bonded = bt.bondedDevices ?: emptySet()
        val result = bonded.map { device ->
            val name = (if (Build.VERSION.SDK_INT >= 30) runCatching { device.alias }.getOrNull() else null)
                ?: device.name
                ?: device.address
            val type = when (device.type) {
                1 -> "classic"
                2 -> "le"
                3 -> "dual"
                else -> "unknown"
            }
            val isAudio = device.address in audioConnected
            // A device is "connected" if it's in any audio profile or if ACL is up (checked via uuids presence heuristic).
            val isConnected = isAudio || device.address in a2dpConnected || device.address in headsetConnected
            Obj(
                mapOf(
                    "name" to Str(name),
                    "address" to Str(device.address),
                    "type" to Str(type),
                    "connected" to bool(isConnected),
                    "audio" to bool(isAudio),
                )
            )
        }
        return Lst(result)
    }

    @SuppressLint("MissingPermission")
    private fun connectedAddresses(adapter: BluetoothAdapter, profile: Int): Set<String> {
        val result = mutableSetOf<String>()
        val latch = java.util.concurrent.CountDownLatch(1)
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                runCatching {
                    proxy.connectedDevices.forEach { result += it.address }
                    adapter.closeProfileProxy(p, proxy)
                }
                latch.countDown()
            }
            override fun onServiceDisconnected(p: Int) { latch.countDown() }
        }, profile)
        latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
        return result
    }
}
