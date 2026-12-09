package dev.omalauncher.linux

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.IntentCompat
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

private const val TAG = "usb"
private const val ACTION_USB_PERMISSION = "dev.omalauncher.linux.USB_PERMISSION"

class UsbBridge(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val manager by lazy { context.getSystemService(Context.USB_SERVICE) as UsbManager }

    private var pending: CompletableDeferred<Boolean>? = null
    private var pendingDeviceId: Int = -1
    private var requestCode = 0

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                if (intent.action != ACTION_USB_PERMISSION) return
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device?.deviceId == pendingDeviceId
                pending?.complete(granted)
                pending = null
            }
        }

    fun start() {
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }

    fun stop() = runCatching { context.unregisterReceiver(receiver) }

    fun list(): Value =
        Lst(
            manager.deviceList.values.map { d ->
                Obj(
                    mapOf(
                        "deviceId" to Num(d.deviceId.toDouble()),
                        "vendorId" to Str("%04x".format(d.vendorId)),
                        "productId" to Str("%04x".format(d.productId)),
                        "name" to Str(d.deviceName),
                        "product" to (d.productName?.let(::Str) ?: Null),
                        "manufacturer" to (d.manufacturerName?.let(::Str) ?: Null),
                    ),
                )
            },
        )

    internal suspend fun open(deviceId: Int): PhoneBridge.Answer {
        val device =
            manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
                ?: return PhoneBridge.Answer.Error("usb: no such device; `omalauncher usb list` again, it may have been unplugged")
        if (!manager.hasPermission(device)) {
            val granted = requestPermission(device) ?: return PhoneBridge.Answer.Error("usb: no answer; is the launcher in front to show the permission dialog?")
            if (!granted) return PhoneBridge.Answer.Denied("usb: permission refused for ${device.deviceName}")
        }
        val connection = manager.openDevice(device) ?: return PhoneBridge.Answer.Error("usb: couldn't open ${device.deviceName}")
        val pfd = ParcelFileDescriptor.adoptFd(connection.fileDescriptor)
        val socketName = "omalauncher-usb-${System.nanoTime()}"
        scope.launch(Dispatchers.IO) { handoff(socketName, pfd) }
        return PhoneBridge.Answer.Ok(Obj(mapOf("socket" to Str(socketName))))
    }

    private suspend fun requestPermission(device: UsbDevice): Boolean? {
        val deferred = CompletableDeferred<Boolean>()
        pending = deferred
        pendingDeviceId = device.deviceId
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(context, requestCode++, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), flags)
        manager.requestPermission(device, intent)
        return withTimeoutOrNull(PERMISSION_MS) { deferred.await() }
    }

    private fun handoff(
        name: String,
        pfd: ParcelFileDescriptor,
    ) {
        val server =
            try {
                LocalServerSocket(name)
            } catch (e: IOException) {
                Log.w(TAG, "usb: couldn't open a socket for the handoff", e)
                pfd.close()
                return
            }
        val timeout =
            scope.launch(Dispatchers.IO) {
                delay(HANDOFF_MS.toLong())
                runCatching { server.close() }
            }
        try {
            server.accept().use { client: LocalSocket ->
                client.setFileDescriptorsForSend(arrayOf(pfd.fileDescriptor))
                client.outputStream.write(0)
                client.outputStream.flush()
            }
        } catch (e: IOException) {
            Log.w(TAG, "usb: the guest never collected the fd for $name", e)
        } finally {
            timeout.cancel()
            runCatching { server.close() }
            pfd.close()
        }
    }

    private companion object {
        const val PERMISSION_MS = 60_000L
        const val HANDOFF_MS = 30_000
    }
}
