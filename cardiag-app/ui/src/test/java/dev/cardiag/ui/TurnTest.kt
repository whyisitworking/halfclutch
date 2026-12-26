package dev.cardiag.ui

import androidx.activity.BackEventCompat
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnTest {
    /** A swipe shows what is behind early, and leaves something to happen when it is let go. */
    @Test fun aSwipeLeadsMostOfTheWayEarly() {
        assertEquals(0f, led(0f), 0f)
        val gone = LEAVES_MS / (LEAVES_MS + ENTERS_MS).toFloat()
        assertTrue("a sixth of the way, and the next screen comes", led(1 / 6f) > gone)
        assertTrue("a touch does not yet blank the page", led(.01f) < gone / 2)
        val all = (0..100).map { led(it / 100f) }
        assertEquals("always further", all.sorted(), all)
        assertTrue(all.last() < .8f)
        assertEquals("no further than all of it", all.last(), led(1.2f), 0f)
    }

    /** Frames come as fast as they are asked for, 8 ms apart. */
    private class Frames : MonotonicFrameClock {
        private var now = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R { yield(); now += 8_000_000; return onFrame(now) }
    }

    /** Two screens on paper: an animation that nothing takes over ends at its next chance. */
    private class Paper(override var current: String) : Pages<String> {
        override var target = current
        override var part = 0f
        private var last = 0
        val parts = ArrayList<Float>()
        override suspend fun seek(part: Float, to: String) { last++; target = to; this.part = part; parts += part }
        override suspend fun animate(to: String) { val mine = ++last; target = to; repeat(3) { yield() }; if (mine == last) snap(to) else throw CancellationException("taken over") }
        override suspend fun snap(to: String) { last++; current = to; target = to; part = 0f }
        val shows get() = if (current == target) current else "$current to $target"
    }

    private class Hand(private val scope: CoroutineScope) {
        val pages = Paper("lesson")
        val turn = Turn(pages, scope)
        var place = "lesson"
        val behind = mapOf("lesson" to "practice", "practice" to "home")
        private lateinit var swipe: Channel<BackEventCompat>

        suspend fun settle() = repeat(200) { yield() }
        fun go(to: String) { place = to; scope.launch(start = CoroutineStart.UNDISPATCHED) { turn.to(to) } }
        suspend fun touch() {
            val c = Channel<BackEventCompat>(Channel.UNLIMITED); swipe = c
            val to = behind[place]
            scope.launch { turn.follow(c.consumeAsFlow(), to) { behind[place]?.let(::go) } }
            settle()
        }
        suspend fun move(to: Float) { swipe.send(BackEventCompat(0f, 0f, to, BackEventCompat.EDGE_LEFT)); repeat(3) { yield() } }
        suspend fun release() { swipe.close(); settle() }
        suspend fun giveUp() { swipe.close(CancellationException("swiped back")); settle() }
    }

    private fun hand(does: suspend Hand.() -> Unit) = runBlocking(Frames()) { Hand(this).does() }

    @Test fun letGoItGoesOnAndSwipedBackItStays() = hand {
        touch(); move(.1f); move(.4f)
        assertEquals("seen before it is let go", "lesson to practice", pages.shows); assertEquals(led(.4f), pages.part, 0f)
        giveUp()
        assertEquals("lesson", pages.shows); assertEquals("lesson", place)
        assertEquals("not in one jump", true, pages.parts.takeLast(5).distinct().size > 2)
        touch(); move(.4f); release()
        assertEquals("practice", pages.shows); assertEquals("practice", place)
    }

    /** The arrow pressed while a swipe is being given up: what is shown is where the app is. */
    @Test fun aPressDuringASwipeWins() = hand {
        touch(); move(.4f); go("practice"); move(.2f); giveUp()
        assertEquals("practice", place); assertEquals("practice", pages.shows)
    }

    @Test fun aPressDuringASwipeIsNotGoneBackTwice() = hand {
        touch(); move(.4f); go("practice"); move(.5f); release()
        assertEquals("practice", place); assertEquals("practice", pages.shows)
    }

    @Test fun aPressWhileItReturnsWins() = hand {
        touch(); move(.9f)
        go("practice"); settle(); assertEquals("practice", pages.shows)
        giveUp(); assertEquals("practice", pages.shows)
    }

    @Test fun withAnimationsOffNothingIsSeenUntilItIsLetGo() = hand {
        turn.still = true
        touch(); move(.6f); assertEquals("lesson", pages.shows)
        giveUp(); assertEquals("lesson", pages.shows)
        touch(); move(.6f); release(); assertEquals("practice", pages.shows)
    }
}
