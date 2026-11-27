package dev.aurora.player.playback

import android.content.Context
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat

data class UsbAudioCandidate(val deviceName: String, val product: String, val interfaces: List<UsbAudioInterface>)
data class UsbAudioInterface(val number: Int, val alternateSetting: Int, val hasIsochronousEndpoint: Boolean)

/** Descriptor discovery only. No stream is opened, so this cannot be mistaken for direct USB playback. */
class UsbAudioInspector(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
    fun candidates(): List<UsbAudioCandidate> = manager.deviceList.values.mapNotNull(::inspect)
    fun hasPermission(device: UsbDevice): Boolean = manager.hasPermission(device)

    /** Requests Android's per-device USB permission; no interface is claimed or opened here. */
    fun requestPermission(device: UsbDevice, onResult: (Boolean) -> Unit) {
        val action = "${context.packageName}.USB_AUDIO_PERMISSION"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                if (intent.action == action) {
                    runCatching { context.unregisterReceiver(this) }
                    onResult(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        val pendingIntent = PendingIntent.getBroadcast(context, device.deviceId, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        manager.requestPermission(device, pendingIntent)
    }
    private fun inspect(device: UsbDevice): UsbAudioCandidate? {
        val audioInterfaces = (0 until device.interfaceCount).map { device.getInterface(it) }
            .filter { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO }
            .map { intf -> UsbAudioInterface(intf.id, intf.alternateSetting, (0 until intf.endpointCount).any { intf.getEndpoint(it).type == UsbConstants.USB_ENDPOINT_XFER_ISOC }) }
        return audioInterfaces.takeIf { it.isNotEmpty() }?.let { UsbAudioCandidate(device.deviceName, device.productName ?: "USB audio device", it) }
    }
}
