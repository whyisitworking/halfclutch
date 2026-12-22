package dev.elmcheck.obd

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Sends one command line to an ELM327 and returns everything it printed before the '>' prompt. */
interface ElmTransport : Closeable {
    suspend fun send(command: String, timeoutMs: Long): String
}

class ElmTimeoutException(val partial: String) : IOException("No '>' prompt within timeout")

/**
 * ELM327 over any byte stream (Bluetooth SPP socket or Wi-Fi TCP socket).
 * Polls available() so a timeout never leaves a thread stuck in a blocking read.
 */
class StreamTransport(
    private val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit,
) : ElmTransport {
    private val mutex = Mutex()

    override suspend fun send(command: String, timeoutMs: Long): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            // Throw away anything left over from an earlier timed-out command.
            while (input.available() > 0) input.read(ByteArray(input.available()))

            output.write((command + "\r").toByteArray(Charsets.US_ASCII))
            output.flush()

            val text = StringBuilder()
            val buf = ByteArray(512)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val available = input.available()
                if (available > 0) {
                    val n = input.read(buf, 0, minOf(available, buf.size))
                    if (n < 0) throw IOException("Adapter closed the connection")
                    for (i in 0 until n) {
                        val ch = (buf[i].toInt() and 0xFF).toChar()
                        if (ch == '>') return@withContext text.toString()
                        if (ch != '\u0000') text.append(ch)
                    }
                } else {
                    if (System.currentTimeMillis() > deadline) throw ElmTimeoutException(text.toString())
                    delay(4)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            text.toString()
        }
    }

    override fun close() = onClose()
}
