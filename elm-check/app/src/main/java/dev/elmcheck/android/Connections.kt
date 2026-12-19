package dev.elmcheck.android

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import dev.elmcheck.obd.StreamTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

data class PairedDevice(val name: String, val address: String)

/** Classic Bluetooth (SPP/RFCOMM), which almost all cheap ELM327 clones use. Device must be paired in Android settings first. */
object BluetoothConnector {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission") // caller checks BLUETOOTH_CONNECT
    fun pairedDevices(context: Context): List<PairedDevice> {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return adapter.bondedDevices.orEmpty()
            .map { PairedDevice(it.name ?: it.address, it.address) }
            .sortedByDescending { looksLikeObd(it.name) }
    }

    private fun looksLikeObd(name: String) =
        listOf("OBD", "ELM", "V-LINK", "VLINK", "VGATE", "ICAR", "VEEPEAK", "KONNWEI").any { name.uppercase().contains(it) }

    @SuppressLint("MissingPermission")
    suspend fun connect(context: Context, address: String): StreamTransport = withContext(Dispatchers.IO) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IOException("This phone has no Bluetooth")
        if (!adapter.isEnabled) throw IOException("Bluetooth is off")
        val device: BluetoothDevice = adapter.getRemoteDevice(address)

        // Clones differ in which socket type they accept; try the usual three.
        val attempts: List<Pair<String, () -> BluetoothSocket>> = listOf(
            "secure SPP" to { device.createRfcommSocketToServiceRecord(SPP) },
            "insecure SPP" to { device.createInsecureRfcommSocketToServiceRecord(SPP) },
            "channel 1" to {
                device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            },
        )
        val errors = mutableListOf<String>()
        for ((label, make) in attempts) {
            var socket: BluetoothSocket? = null
            try {
                socket = make()
                socket.connect()
                val s = socket
                return@withContext StreamTransport(s.inputStream, s.outputStream) { runCatching { s.close() } }
            } catch (e: Exception) {
                runCatching { socket?.close() }
                errors += "$label: ${e.message}"
            }
        }
        throw IOException("Couldn't open the adapter (${errors.joinToString("; ")})")
    }
}

/** Wi-Fi ELM327 adapters: join the adapter's Wi-Fi network first; usually 192.168.0.10:35000. */
object WifiConnector {
    suspend fun connect(host: String, port: Int): StreamTransport = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 5000)
            socket.tcpNoDelay = true
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw IOException("Couldn't reach $host:$port (${e.message})", e)
        }
        StreamTransport(socket.getInputStream(), socket.getOutputStream()) { runCatching { socket.close() } }
    }
}
