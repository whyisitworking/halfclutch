package dev.cardiag.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dev.cardiag.board.BoardPort
import dev.cardiag.board.UsbCdcPort
import dev.cardiag.recording.UsbDoor
import java.io.IOException

/** Android's side of USB. It only carries out; the BoardKeeper decides. */
class UsbBoards(private val context: Context) : UsbDoor {
    private val usb: UsbManager? = context.getSystemService(UsbManager::class.java)
    /** Pulled out, though Android's list may still show it for a moment. */
    private var pulled: String? = null
    @Volatile private var open: Pair<String, UsbCdcPort>? = null

    /** Calls [changed] on the main thread whenever a board comes, goes, or is allowed. */
    fun watch(changed: () -> Unit) {
        val filter = IntentFilter(PERMISSION).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                    pulled = device?.deviceName
                    open?.let { (name, port) -> if (name == pulled) port.unplugged() }
                } else if (device?.deviceName == pulled) pulled = null
                changed()
            }
            // Attach and detach come from the system, which a receiver that is not exported still hears.
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun find(device: String) = usb?.deviceList?.get(device)

    override fun device(): String? = usb?.deviceList?.values?.firstOrNull { UsbCdcPort.looksLikeABoard(it) && it.deviceName != pulled }?.deviceName

    override fun allowed(device: String) = find(device)?.let { usb?.hasPermission(it) } ?: false

    override fun ask(device: String) {
        val answer = Intent(PERMISSION).setPackage(context.packageName)
        find(device)?.let { usb?.requestPermission(it, PendingIntent.getBroadcast(context, 0, answer, PendingIntent.FLAG_MUTABLE)) }
    }

    override fun open(device: String): BoardPort {
        val found = find(device) ?: throw IOException("the board is gone")
        return try {
            UsbCdcPort.open(checkNotNull(usb), found).also { open = device to it }
        } catch (e: SecurityException) {
            throw IOException("Android no longer allows the board", e)
        }
    }

    private companion object { const val PERMISSION = "dev.cardiag.USB_PERMISSION" }
}
