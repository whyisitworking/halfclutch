package dev.cardiag.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import dev.cardiag.board.BoardPort
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

/**
 * The real board: a USB serial device (CDC ACM). Each message arrives as its own short packet and
 * completes one request, so many small requests are always queued: the next packets have somewhere to
 * go while this one is being read. A timed-out read leaves them queued, and nothing is lost.
 */
class UsbCdcPort private constructor(
    private val connection: UsbDeviceConnection,
    private val interfaces: List<UsbInterface>,
    incoming: UsbEndpoint,
    private val outgoing: UsbEndpoint,
) : BoardPort {
    private val requests = ArrayList<UsbRequest>(QUEUED)
    private var ready: UsbRequest? = null
    @Volatile private var gone = false
    private var cleaned = false

    init {
        repeat(QUEUED) {
            val request = UsbRequest()
            if (!request.initialize(connection, incoming)) {
                requests.forEach { it.close() }
                throw IOException("cannot read from the board")
            }
            request.clientData = ByteBuffer.allocateDirect(CHUNK)
            requests += request
        }
        requests.forEach { queue(it) }
    }

    private fun queue(request: UsbRequest) {
        val buffer = request.clientData as ByteBuffer
        buffer.clear()
        if (!request.queue(buffer)) gone = true
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        val request = ready ?: run {
            if (gone) return -1
            val done = try {
                connection.requestWait(timeoutMs.toLong())
            } catch (_: TimeoutException) {
                return if (gone) -1 else 0
            }
            if (done == null || gone) return -1
            (done.clientData as ByteBuffer).flip()
            ready = done
            done
        }
        val data = request.clientData as ByteBuffer
        val n = minOf(data.remaining(), buffer.size)
        data.get(buffer, 0, n)
        if (!data.hasRemaining()) {
            ready = null
            queue(request)
        }
        return n
    }

    override fun write(bytes: ByteArray) {
        if (cleaned || gone || connection.bulkTransfer(outgoing, bytes, bytes.size, WRITE_MS) != bytes.size) throw IOException("board gone")
    }

    /** Android said the device was unplugged: the next read says so, and [unplugged] tells it from a failed read (D54). */
    fun pulledOut() { pulled = true; gone = true }

    @Volatile private var pulled = false
    override val unplugged: Boolean get() = pulled

    override fun close() {
        if (cleaned) return
        cleaned = true
        gone = true
        requests.forEach { it.cancel(); it.close() }
        // DTR off: the board goes silent when nobody listens
        connection.controlTransfer(TO_INTERFACE, SET_CONTROL_LINE_STATE, 0, interfaces.first().id, null, 0, WRITE_MS)
        interfaces.forEach { connection.releaseInterface(it) }
        connection.close()
    }

    companion object {
        private const val QUEUED = 16
        private const val CHUNK = 512
        private const val WRITE_MS = 500
        private const val TO_INTERFACE = 0x21 // host to device, class request, to an interface
        private const val SET_LINE_CODING = 0x20
        private const val SET_CONTROL_LINE_STATE = 0x22
        private const val DTR = 0x01
        private const val RTS = 0x02
        private const val VENDOR = 0x2E8A
        private const val PRODUCT = 0x0009

        fun looksLikeABoard(device: UsbDevice) = device.vendorId == VENDOR && device.productId == PRODUCT

        /** Needs Android's permission for [device] already. */
        fun open(usb: UsbManager, device: UsbDevice): UsbCdcPort {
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
                connection.controlTransfer(TO_INTERFACE, SET_LINE_CODING, 0, control.id, coding, coding.size, WRITE_MS)
                // the board sends nothing until DTR is on
                if (connection.controlTransfer(TO_INTERFACE, SET_CONTROL_LINE_STATE, DTR or RTS, control.id, null, 0, WRITE_MS) < 0) throw IOException("the board did not answer")
                return UsbCdcPort(connection, listOf(control, data), incoming, outgoing)
            } catch (e: IOException) {
                connection.close()
                throw e
            }
        }
    }
}
