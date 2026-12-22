package dev.cardiag.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.SystemClock
import dev.cardiag.board.QueuedPort
import dev.cardiag.board.Wire
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

/**
 * The real board: a USB serial device (CDC ACM). Each message arrives as its own short packet and completes one
 * request, so many small requests are always queued: the next packets have somewhere to go while this one is being
 * read. A timed-out wait leaves them queued, and nothing is lost. Sends are requests of the same queue, never
 * bulkTransfer, which would keep the reading thread waiting ([QueuedPort]).
 */
class UsbCdcWire private constructor(
    private val connection: UsbDeviceConnection,
    private val interfaces: List<UsbInterface>,
    incoming: UsbEndpoint,
    outgoing: UsbEndpoint,
) : Wire {
    private val requests = ArrayList<UsbRequest>(QUEUED)
    private val arrived = ArrayList<Wire.Arrived>(QUEUED)
    private val sender = UsbRequest()
    private var sending: ByteBuffer? = null
    override val slots = QUEUED

    init {
        try {
            repeat(QUEUED) { slot ->
                val request = UsbRequest()
                requests += request
                if (!request.initialize(connection, incoming)) throw IOException("cannot read from the board")
                arrived += Wire.Arrived(slot, ByteBuffer.allocateDirect(CHUNK)).also { request.clientData = it }
            }
            if (!sender.initialize(connection, outgoing)) throw IOException("cannot write to the board")
        } catch (e: IOException) {
            requests.forEach { it.close() }
            sender.close()
            throw e
        }
    }

    override fun listen(slot: Int): Boolean = requests[slot].queue(arrived[slot].data.apply { clear() })

    override fun send(bytes: ByteArray): Boolean {
        val out = ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); flip() }
        sending = out
        return sender.queue(out)
    }

    override fun next(timeoutMs: Int): Wire.Finished? {
        val done = try {
            connection.requestWait(timeoutMs.toLong())
        } catch (_: TimeoutException) {
            return null
        } ?: return Wire.Broken
        if (done === sender) return Wire.Sent(whole = sending?.hasRemaining() == false)
        return (done.clientData as Wire.Arrived).also { it.data.flip() }
    }

    override fun close() {
        (requests + sender).forEach { it.cancel(); it.close() }
        // DTR off: the board goes silent when nobody listens
        connection.controlTransfer(TO_INTERFACE, SET_CONTROL_LINE_STATE, 0, interfaces.first().id, null, 0, CONTROL_MS)
        interfaces.forEach { connection.releaseInterface(it) }
        connection.close()
    }

    companion object {
        private const val QUEUED = 16
        private const val CHUNK = 512
        private const val CONTROL_MS = 500
        private const val TO_INTERFACE = 0x21 // host to device, class request, to an interface
        private const val SET_LINE_CODING = 0x20
        private const val SET_CONTROL_LINE_STATE = 0x22
        private const val DTR = 0x01
        private const val RTS = 0x02
        private const val VENDOR = 0x2E8A
        private const val PRODUCT = 0x0009

        fun looksLikeABoard(device: UsbDevice) = device.vendorId == VENDOR && device.productId == PRODUCT

        /** Needs Android's permission for [device] already. */
        fun open(usb: UsbManager, device: UsbDevice): QueuedPort {
            val all = (0 until device.interfaceCount).map { device.getInterface(it) }
            val control = all.firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_COMM } ?: throw IOException("not a serial device")
            val data = all.firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA } ?: throw IOException("not a serial device")
            val ends = (0 until data.endpointCount).map { data.getEndpoint(it) }.filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
            val incoming = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: throw IOException("nothing to read from")
            val outgoing = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: throw IOException("nothing to write to")
            val connection = usb.openDevice(device) ?: throw IOException("Android refused the device")
            try {
                for (i in listOf(control, data)) if (!connection.claimInterface(i, true)) throw IOException("the board is in use")
                val coding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0, 0, 8) // 115200 8N1; USB ignores the speed
                connection.controlTransfer(TO_INTERFACE, SET_LINE_CODING, 0, control.id, coding, coding.size, CONTROL_MS)
                // the board sends nothing until DTR is on
                if (connection.controlTransfer(TO_INTERFACE, SET_CONTROL_LINE_STATE, DTR or RTS, control.id, null, 0, CONTROL_MS) < 0) throw IOException("the board did not answer")
                return QueuedPort(UsbCdcWire(connection, listOf(control, data), incoming, outgoing), SystemClock::elapsedRealtime)
            } catch (e: IOException) {
                connection.close()
                throw e
            }
        }
    }
}
