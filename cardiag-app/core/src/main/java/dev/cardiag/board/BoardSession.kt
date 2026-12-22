package dev.cardiag.board

import dev.cardiag.asking.Request
import java.io.IOException

/** How [BoardSession.run] ended: the four ways the link can drop that the phone can tell apart (D54), or [STOPPED] when it was let go. */
enum class LinkEnd {
    /** The phone's system said the board was pulled out. */
    UNPLUGGED,
    /** A read from the board failed. */
    READ_FAILED,
    /** A write to the board failed. */
    SEND_FAILED,
    /** The board stopped answering the phone's status checks. */
    NOT_ANSWERING,
    /** [BoardSession.stop] was called: the app let the board go. */
    STOPPED,
}

sealed interface OpenResult {
    data class Ready(val version: Int) : OpenResult
    data object NotOurBoard : OpenResult
    data class TooOld(val version: Int) : OpenResult
    data object Gone : OpenResult
}

/**
 * Talks to one board. It listens, and from firmware [ASKING_VERSION] it can also ask: [send] writes a [Request],
 * which cannot be made unless it is read-only (D2, D52), and the board's own guard checks it again. Only
 * [startAsking] lets the board transmit at all, once the board has taken it ([readyToAsk]); [stopAsking] returns it to
 * listening.
 *
 * The board answers every command once, in order: a CR, "z", "Fxx", or a BEL when it refuses. A board may refuse `O`
 * (V1015 does until it has heard the car steadily for 3 s, and then only listens, as after `L`). So that a refused `O`
 * is never taken for a refused request, nor a stray or lost answer for `O`'s, `O` goes out with `F` behind it: `O`'s
 * answer is the last CR or BEL before that `F`'s answer, and requests wait for it. No answer by then, or none within
 * [OPEN_ANSWER_MS], sends `O` again; so does a request refused while the board was thought open.
 */
class BoardSession(private val port: BoardPort, private val now: () -> Long) {
    private enum class Command(val text: String) { CLOSE("C"), NAME("N"), VERSION("V"), LISTEN("L"), FLAGS("F"), OPEN_TO_ASK("O") }

    /** Whether the board may transmit: [Transmit.OPENING] from `O` until the board answers it. */
    private enum class Transmit { OFF, OPENING, ON, REFUSED }

    private val buffer = ByteArray(16 * 1024)
    @Volatile private var stopped = false

    /** True when the opened board is new enough to be asked to send requests. */
    @Volatile var asks = false
        private set

    /** The thread inside [run], which owns the port while it runs. */
    @Volatile private var reader: Thread? = null

    // ---- the reader thread only
    private var transmit = Transmit.OFF
    /** When the latest `O` went out, or was refused. */
    private var openAt = 0L
    /** Since when asking has waited for the board to take `O`. */
    private var waitingSince = 0L
    /** `F` sent and answered: the `F` sent behind the latest `O` is answered once [flagsAnswered] reaches [barrier]. */
    private var flagsSent = 0L
    private var flagsAnswered = 0L
    private var barrier = 0L
    /** The last CR (true) or BEL (false) since the latest `O` went out; null when none came. */
    private var lastAnswer: Boolean? = null

    private fun onReaderThread() {
        val t = reader
        check(t == null || t === Thread.currentThread()) { "requests are sent from the reader thread only" }
    }

    /** Makes sure this is our board, then starts listening. The USB identity alone is shared with other projects. */
    fun open(): OpenResult = try {
        asks = false
        send(Command.CLOSE)
        val quietAt = now() + SETTLE_MS
        while (now() < quietAt) read()
        val version = if (ask(Command.NAME) == NAME) ask(Command.VERSION)?.drop(1)?.toIntOrNull() else null
        when {
            // a board that has not even taken the question may still be ours: the link is stuck, and is tried again
            version == null -> if (port.sendWaiting) OpenResult.Gone else OpenResult.NotOurBoard
            version < OLDEST_VERSION -> OpenResult.TooOld(version)
            else -> {
                asks = version >= ASKING_VERSION
                send(Command.LISTEN)
                OpenResult.Ready(version)
            }
        }
    } catch (_: IOException) {
        OpenResult.Gone
    }

    /**
     * Blocks until [stop], or until the board goes away or stops answering, and says which ([LinkEnd]). Calls [onStatus]
     * with the board's flags about once a second. [onTick] runs on this thread after every read; it is the only place
     * requests are sent from, and must not wait for a reply.
     */
    fun run(listener: BoardListener, onStatus: (Int) -> Unit, onTick: () -> Unit = {}): LinkEnd {
        var unanswered = 0
        val parser = SlcanParser(object : BoardListener by listener {
            override fun onReply(text: String) {
                val flags = if (text.length == 3 && text[0] == 'F') text.substring(1).toIntOrNull(16) else null
                if (flags != null) {
                    unanswered = 0
                    flagsAnswered = minOf(flagsAnswered + 1, flagsSent) // a stray answer does not run ahead
                    if (transmit == Transmit.OPENING && flagsAnswered >= barrier) opened()
                    onStatus(flags)
                    return
                }
                if (text.isEmpty() && transmit == Transmit.OPENING) lastAnswer = true
                listener.onReply(text)
            }

            /**
             * While `O` waits for its answer, a BEL is taken as `O`'s and is the session's own. Any other refusal is a
             * request's, the listener's; it also makes the session check that the board is still open.
             */
            override fun onRefused() {
                if (transmit == Transmit.OPENING) { lastAnswer = false; return }
                listener.onRefused()
                if (transmit == Transmit.ON) sendOpen()
            }
        })
        var askAt = now() + POLL_MS
        reader = Thread.currentThread()
        try {
            while (!stopped) {
                val n = try { port.read(buffer, READ_MS) } catch (_: IOException) { -1 }
                if (n < 0) return if (port.unplugged) LinkEnd.UNPLUGGED else if (stopped) LinkEnd.STOPPED else LinkEnd.READ_FAILED
                parser.feed(buffer, n)
                // stopped from another thread during the read: nothing more goes out, not even from the tick
                if (stopped) break
                onTick()
                if (now() >= askAt) {
                    if (unanswered++ == PATIENCE) return LinkEnd.NOT_ANSWERING
                    send(Command.FLAGS)
                    askAt = now() + POLL_MS
                }
            }
            return LinkEnd.STOPPED
        } catch (_: IOException) {
            // a write failed: pulled out meanwhile, or the write itself
            return if (port.unplugged) LinkEnd.UNPLUGGED else if (stopped) LinkEnd.STOPPED else LinkEnd.SEND_FAILED
        } finally {
            reader = null
        }
    }

    /** Asks the board to transmit guarded requests; requests wait until it has taken that ([readyToAsk]). Needs [asks]. */
    fun startAsking() {
        check(asks) { "this board cannot ask" }
        onReaderThread()
        sendOpen()
    }

    /** `O`, with `F` behind it to mark where its answer ends. */
    private fun sendOpen() {
        if (transmit == Transmit.OFF || transmit == Transmit.ON) waitingSince = now()
        transmit = Transmit.OPENING
        openAt = now()
        lastAnswer = null
        send(Command.OPEN_TO_ASK)
        send(Command.FLAGS)
        barrier = flagsSent
    }

    /** The `F` behind the latest `O` was answered: `O`'s answer was the last before it. */
    private fun opened() {
        when (lastAnswer) {
            true -> transmit = Transmit.ON
            false -> { transmit = Transmit.REFUSED; openAt = now() }
            // lost on the way: asked again at once
            null -> sendOpen()
        }
    }

    /**
     * Whether requests may be sent now: the board took the latest `O`. A board may refuse it (V1015 does until it has
     * heard the car steadily for 3 s, as just after it is plugged in); then `O` is sent again every [REOPEN_MS] while this
     * is asked, and after [OPEN_ANSWER_MS] with no answer. Call from [run]'s onTick, before [send].
     */
    fun readyToAsk(): Boolean {
        onReaderThread()
        val t = now()
        if (transmit == Transmit.REFUSED && t - openAt >= REOPEN_MS) sendOpen()
        else if (transmit == Transmit.OPENING && t - openAt >= OPEN_ANSWER_MS) sendOpen()
        return transmit == Transmit.ON
    }

    /** How long asking has waited for the board to take `O`; 0 when it is not waiting (not asking, or open). */
    fun waitingToAskMs(): Long =
        if (transmit == Transmit.OPENING || transmit == Transmit.REFUSED) now() - waitingSince else 0

    /** Back to listening only. */
    fun stopAsking() {
        onReaderThread()
        transmit = Transmit.OFF
        send(Command.LISTEN)
    }

    /** Writes one request. Call only from the reader thread (from [run]'s onTick), once [readyToAsk]. */
    fun send(request: Request) {
        check(asks) { "this board cannot ask" }
        onReaderThread()
        port.write((request.slcan() + "\r").toByteArray(Charsets.US_ASCII))
    }

    fun stop() {
        stopped = true
    }

    /** [stop] was called: [run] is ending, and nothing more should be sent. */
    val stopping: Boolean get() = stopped

    private fun read(): Int {
        val n = port.read(buffer, READ_MS)
        if (n < 0 || stopped) throw IOException("gone")
        return n
    }

    private fun send(command: Command) {
        if (command == Command.FLAGS) flagsSent++
        port.write((command.text + "\r").toByteArray(Charsets.US_ASCII))
    }

    private fun ask(command: Command): String? {
        var answer: String? = null
        val parser = SlcanParser(object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = Unit
            override fun onReply(text: String) { if (answer == null && text.startsWith(command.text)) answer = text }
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        })
        send(command)
        val giveUp = now() + ANSWER_MS
        while (answer == null && now() < giveUp) {
            parser.feed(buffer, read())
        }
        return answer
    }

    companion object {
        /** Flag in the board's status: it dropped messages since the last time it was asked. */
        const val DROPPED = 0x01

        /** Flag in the board's status: a request could not be put on the bus. */
        const val TX_FAULT = 0x80

        private const val NAME = "NCDG1"
        private const val OLDEST_VERSION = 1011
        /**
         * The first firmware the app asks through: V1014's guard lets D52's services (06, 0A, 18, 19) through, but it can
         * lose a flow control between two requests and transmits before it knows the car's ids. An older board only listens.
         */
        const val ASKING_VERSION = 1015
        /** How often a refused `O` is sent again. */
        private const val REOPEN_MS = 500L
        /**
         * `O` with no answer this long is sent again. Well past [POLL_MS]: if one flags answer was ever lost, `O`'s answer
         * is known only at the next poll's, and a wait as long as the poll could keep missing it.
         */
        private const val OPEN_ANSWER_MS = 2_500L
        private const val SETTLE_MS = 100
        private const val ANSWER_MS = 1_000
        private const val READ_MS = 100
        private const val POLL_MS = 1_000

        /** Questions left unanswered before the board counts as hung. */
        private const val PATIENCE = 3
    }
}
