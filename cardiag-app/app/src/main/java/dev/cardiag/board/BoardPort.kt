package dev.cardiag.board

import java.io.Closeable

/** A byte pipe to a board, real or pretend. Only one thread reads. */
interface BoardPort : Closeable {
    /** Returns how many bytes arrived, 0 if none within [timeoutMs], or -1 when the board is gone. */
    fun read(buffer: ByteArray, timeoutMs: Int): Int

    /** Throws IOException when the board is gone. */
    fun write(bytes: ByteArray)
}
