package dev.cardiag.board

import java.io.Closeable

/** A byte pipe to a board, real or pretend. One thread reads, writes and closes it. */
interface BoardPort : Closeable {
    /** Returns how many bytes arrived, 0 if none within [timeoutMs], or -1 when the board is gone. */
    fun read(buffer: ByteArray, timeoutMs: Int): Int

    /** Throws IOException when the board is gone. */
    fun write(bytes: ByteArray)

    /** True once the phone's own system said the board was pulled out (D54), as opposed to a read or write that failed. */
    val unplugged: Boolean get() = false

    /** A command written has not been taken by the board yet. */
    val sendWaiting: Boolean get() = false

    /** A pretend board, for looking at the screens: what its car says of problems is shown while it is there, and never kept. */
    val pretend: Boolean get() = false
}
