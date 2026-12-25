package dev.cardiag.words

import dev.cardiag.board.SimBoard
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.recording.Recorder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.IOException
import java.util.concurrent.CountDownLatch

class WordTakerTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }
    private val now = { System.nanoTime() / 1_000_000 }
    private val recorder by lazy { Recorder(store, CarProfile.verna(), now, { 1L }) }

    /** Every syllable is loud and every pause silent; gives sound as fast as it is asked for. */
    private class Voice(private val speaksMs: Int, private val endless: Boolean = false) : Sound {
        @Volatile var closed = false
        @Volatile var given = 0
        override fun read(into: ShortArray): Int {
            if (endless) Thread.sleep(1)
            for (i in into.indices) {
                val ms = given++ / 16
                into[i] = if (ms < speaksMs && ms / 120 % 2 == 0) (if (i / 8 % 2 == 0) 6_000 else -6_000).toShort() else 0
            }
            return into.size
        }
        override fun close() { closed = true }
    }

    private fun eventually(what: String, test: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!test()) { if (System.nanoTime() > end) throw AssertionError("never: $what"); Thread.sleep(1) }
    }

    @Before fun driving() {
        recorder.attach(demo = false) { SimBoard(listOf(TimedLine(0, "t2C080100000000000000"), TimedLine(10, "t2C080100000000000000")), now) }
        eventually("connected") { recorder.state.value.connected }
        recorder.record(); recorder.settle()
        assertTrue(recorder.state.value.recording)
    }

    @After fun end() = recorder.shutdown()

    private fun sounds() = folder.root.walk().filter { it.extension == "wav" }.toList()

    @Test fun keepsWhatWasSaidAndClosesTheMicrophone() {
        val voice = Voice(speaksMs = 3_000)
        val taker = WordTaker(recorder) { voice }
        val at = now()
        recorder.mark(at); taker.listen(at)
        eventually("saved") { recorder.state.value.words == 1 }
        eventually("idle") { !taker.state.value.listening }
        assertTrue(voice.closed)
        val drive = recorder.state.value.driveId!!
        val seconds = store.wordsFile(drive, store.marks(drive).single().tMs).length() / 32_000.0
        assertTrue("$seconds", seconds in 4.8..5.3)
    }

    @Test fun nothingSaidKeepsNothing() {
        val taker = WordTaker(recorder) { Voice(speaksMs = 0) }
        taker.listen(now())
        eventually("given up") { taker.state.value.problem == Hearing.Problem.NOTHING_HEARD }
        recorder.settle()
        assertTrue(sounds().isEmpty())
    }

    @Test fun neverLongerThanTwentySeconds() {
        val voice = Voice(speaksMs = 60_000)
        WordTaker(recorder) { voice }.listen(now())
        eventually("saved") { recorder.state.value.words == 1 }
        assertEquals(20 * 16_000, voice.given)
    }

    /** A microphone that hands over fewer samples than asked, an odd number each time: never more than twenty seconds kept. */
    @Test fun shortReadsNeverOverflowTheTwentySeconds() {
        val voice = Voice(speaksMs = 60_000)
        val odd = object : Sound by voice {
            override fun read(into: ShortArray): Int {
                val n = voice.read(into)
                return minOf(n, 317)
            }
        }
        val taker = WordTaker(recorder) { odd }
        taker.listen(now())
        eventually("saved") { recorder.state.value.words == 1 }
        eventually("idle") { !taker.state.value.listening }
        val wav = sounds().single()
        assertEquals(44L + 20 * 16_000 * 2, wav.length())
    }

    /** Pressing the button again says "done", which counts for more than what the app thinks it heard. */
    @Test fun endingItByHandKeepsTheSound() {
        val voice = Voice(speaksMs = 0, endless = true)
        val taker = WordTaker(recorder) { voice }
        taker.listen(now())
        eventually("listening") { voice.given > 1_600 }
        taker.finish()
        eventually("saved") { recorder.state.value.words == 1 }
    }

    @Test fun stoppingTheDriveWhileSpeakingKeepsWhatWasSaid() {
        val voice = Voice(speaksMs = 60_000, endless = true)
        WordTaker(recorder) { voice }.listen(now())
        eventually("a second of it") { voice.given > 16_000 }
        recorder.stop()
        eventually("closed") { voice.closed }
        eventually("kept") { recorder.settle(); sounds().size == 1 }
    }

    @Test fun saysSoWithoutAMicrophoneAndCanTryAgain() {
        var broken = true
        val taker = WordTaker(recorder) { if (broken) throw IOException("refused") else Voice(3_000) }
        taker.listen(now())
        eventually("said so") { taker.state.value.problem == Hearing.Problem.NO_MICROPHONE }
        broken = false
        taker.listen(now())
        eventually("saved") { recorder.state.value.words == 1 }
    }

    @Test fun onlyDuringADriveAndOnlyOnceAtATime() {
        var opened = 0
        val voice = Voice(60_000, endless = true)
        val taker = WordTaker(recorder) { opened++; voice }
        taker.listen(now()); taker.listen(now())
        eventually("listening") { voice.given > 1_600 }
        assertEquals(1, opened)
        recorder.stop(); recorder.settle()
        eventually("over") { !taker.state.value.listening }
        taker.listen(now())
        assertFalse(taker.state.value.listening)
        assertEquals(1, opened)
    }

    /** The screen may see only the last of several quick changes, so each ending must differ from the one before. */
    @Test fun everyRefusalIsANewOneAndComesAfterItsMark() {
        val taker = WordTaker(recorder) { throw IOException("refused") }
        for (time in 1..3) {
            recorder.mark(); taker.listen(now())
            eventually("ending $time") { taker.state.value.endings == time }
            assertEquals("the mark is on storage first", time, recorder.state.value.marks)
        }
    }

    @Test fun aMicrophoneThatGivesNothingIsNotSilence() {
        val taker = WordTaker(recorder) { object : Sound { override fun read(into: ShortArray) = -6; override fun close() = Unit } }
        taker.listen(now())
        eventually("said so") { taker.state.value.problem == Hearing.Problem.NO_MICROPHONE }
    }

    /** The app left the screen: nobody asked for what was not a voice. */
    @Test fun stoppingKeepsOnlyAVoice() {
        for ((speaks, kept) in listOf(0 to 0, 60_000 to 1)) {
            val voice = Voice(speaks, endless = true)
            val taker = WordTaker(recorder) { voice }
            taker.listen(now())
            eventually("a second of it") { voice.given > 16_000 }
            taker.stop()
            eventually("over") { !taker.state.value.listening }
            assertEquals(kept, recorder.state.value.words)
        }
    }

    /** A press while the last beep sounds comes too late to end anything, so it must be able to mark. */
    @Test fun finishSaysWhetherThereWasSomethingToFinish() {
        val closing = CountDownLatch(1)
        val voice = Voice(0, endless = true)
        val taker = WordTaker(recorder) { object : Sound by voice { override fun close() = closing.await() } }
        assertFalse(taker.finish())
        taker.listen(now())
        assertTrue("even before the microphone is open", taker.finish())
        assertFalse(taker.finish())
        closing.countDown()
        eventually("over") { !taker.state.value.listening }
    }


    /** Words about a past drive go to it, even while another is being recorded. */
    @Test fun wordsGoToWhoeverIsNamed() {
        val kept = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val past = object : WordKeeper {
            override val open = true
            override fun keep(atMs: Long, samples: ShortArray) { kept += atMs }
        }
        val taker = WordTaker(recorder) { Voice(speaksMs = 2_000) }
        taker.listen(1_234, past)
        eventually("done") { taker.state.value.endings == 1 }
        assertEquals(listOf(1_234L), kept.toList())
        assertEquals(0, recorder.state.value.words)
    }
}
