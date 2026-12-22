package dev.cardiag.board

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer

/** USB as the phone offers it: transfers are handed over at once, and [next] says which one has finished. */
interface Wire : Closeable {
    /** How many packets can be waited for at a time. */
    val slots: Int

    /** Waits for one more packet in [slot]. Its last packet must have been read. False when the board is gone. */
    fun listen(slot: Int): Boolean

    /** Hands over [bytes] without waiting for the board to take them; one at a time, until [Sent]. False when the board is gone. */
    fun send(bytes: ByteArray): Boolean

    /** The next transfer to finish, or null if none does within [timeoutMs]. */
    fun next(timeoutMs: Int): Finished?

    sealed interface Finished
    /** [data] is ready to be read, and is [slot]'s until it listens again. */
    class Arrived(val slot: Int, val data: ByteBuffer) : Finished
    /** The board took what was sent; not [whole] when it took only a part. */
    class Sent(val whole: Boolean) : Finished
    data object Broken : Finished
}

/**
 * A port that never stops reading while something is being sent. The board takes a command only once it has read the one
 * before, and reads commands only when the phone has taken its messages: a phone that waited for its send to finish
 * would wait for a board that is waiting for the phone (the link breaks of 2026-12-22). So [write] only hands over, in
 * order, and [read] sees both arrivals and sends through.
 */
class QueuedPort(private val wire: Wire, private val now: () -> Long) : BoardPort {
    private var ready: Wire.Arrived? = null
    /** What waits behind the send in hand. */
    private val waiting = ArrayDeque<ByteArray>()
    private var sending = false
    private var sentAt = 0L
    private var sendFailed = false
    private var closed = false
    @Volatile private var gone = false
    @Volatile private var pulled = false
    override val unplugged: Boolean get() = pulled
    override val sendWaiting: Boolean get() = sending

    init {
        for (slot in 0 until wire.slots) if (!wire.listen(slot)) gone = true
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        val packet = ready ?: run {
            if (gone) return -1
            when (val done = wire.next(timeoutMs)) {
                null -> return if (gone) -1 else 0
                Wire.Broken -> return -1
                is Wire.Sent -> { sent(done); return if (gone) -1 else 0 }
                is Wire.Arrived -> if (gone) return -1 else done
            }
        }
        val n = minOf(packet.data.remaining(), buffer.size)
        packet.data.get(buffer, 0, n)
        if (packet.data.hasRemaining()) ready = packet
        else {
            ready = null
            if (!wire.listen(packet.slot)) gone = true
        }
        return n
    }

    private fun sent(done: Wire.Sent) {
        sending = false
        if (!done.whole) sendFailed = true else waiting.removeFirstOrNull()?.let(::handOver)
    }

    private fun handOver(bytes: ByteArray) {
        sending = true
        sentAt = now()
        if (!wire.send(bytes)) sendFailed = true
    }

    /** Throws too when an earlier send failed, or has not been taken for [STUCK_MS]. */
    override fun write(bytes: ByteArray) {
        if (closed || gone || sendFailed || sending && now() - sentAt > STUCK_MS) throw IOException("board gone")
        if (sending) waiting += bytes else handOver(bytes)
        if (sendFailed) throw IOException("board gone")
    }

    /** The phone's system said the board was unplugged: the next read says so, and [unplugged] tells it from a failed read (D54). */
    fun pulledOut() { pulled = true; gone = true }

    override fun close() {
        if (closed) return
        closed = true
        gone = true
        wire.close()
    }

    private companion object {
        /** The board itself stops waiting for the phone after 500 ms, so a working one has taken a command well before this. */
        const val STUCK_MS = 2_000L
    }
}
