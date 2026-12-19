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
import dev.cardiag.board.UsbCdcPort
import java.io.IOException

/** Finds the board on USB, asks Android for it once, and hands it to the [recorder]. Main thread only. */
class UsbBoards(private val context: Context, private val recorder: Recorder) {
    private val usb = context.getSystemService(UsbManager::class.java)
    private var current: UsbDevice? = null
    private var port: UsbCdcPort? = null
    private var askedFor: String? = null

    fun start() {
        val filter = IntentFilter(PERMISSION).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                    if (device != null && device.deviceName == current?.deviceName) {
                        port?.unplugged()
                        if (!recorder.state.value.recording) recorder.detach()
                        forget()
                    }
                    if (device?.deviceName == askedFor) askedFor = null
                } else connect()
            }
            // Attach and detach come from the system, which a receiver that is not exported still hears.
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    val connected get() = current != null

    /** Opens the board if one is plugged in and not open yet. Asks for permission at most once per plugging-in. */
    fun connect() {
        val manager = usb ?: return
        if (recorder.state.value.demo) return
        val device = manager.deviceList.values.firstOrNull { UsbCdcPort.looksLikeABoard(it) } ?: return
        if (device.deviceName == current?.deviceName && recorder.state.value.link != Link.NONE) return
        if (!manager.hasPermission(device)) {
            if (askedFor == device.deviceName) return
            askedFor = device.deviceName
            val answer = Intent(PERMISSION).setPackage(context.packageName)
            manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, answer, PendingIntent.FLAG_MUTABLE))
            return
        }
        try {
            val opened = UsbCdcPort.open(manager, device)
            port = opened
            current = device
            recorder.attach(opened)
        } catch (_: IOException) {
            forget()
        }
    }

    /** Closes the board when nobody is looking and nothing is being recorded. */
    fun letGo() {
        if (recorder.state.value.recording || recorder.state.value.demo) return
        recorder.detach()
        forget()
    }

    private fun forget() {
        current = null
        port = null
    }

    private companion object { const val PERMISSION = "dev.cardiag.USB_PERMISSION" }
}
