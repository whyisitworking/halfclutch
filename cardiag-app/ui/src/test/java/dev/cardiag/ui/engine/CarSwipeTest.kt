package dev.cardiag.ui.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/** The swipe, as in the web demo. */
class CarSwipeTest {
    private fun ends(from: Float, vararg fingers: Float, lifted: Boolean = true): Int {
        val swipe = CarSwipe(from)
        fingers.forEach(swipe::to)
        return swipe.end(lifted)
    }

    @Test fun theViewFollowsTheFinger() {
        assertEquals("a view to the left is 230 units", 2f, CarSwipe(1f).to(-230f), .001f)
        assertEquals(1.5f, CarSwipe(1f).to(-115f), .001f)
        assertEquals("past the first it gives a quarter of the way", -.25f, CarSwipe(0f).to(230f), .001f)
        assertEquals("and past the last", 3.25f, CarSwipe(3f).to(-230f), .001f)
    }

    @Test fun moreThanFortySettlesOnTheNext() {
        assertEquals(2, ends(1f, -20f, -41f))
        assertEquals(0, ends(1f, 41f))
        assertEquals("less goes back", 1, ends(1f, -39f))
        assertEquals("one view at a time, however far", 2, ends(1f, -400f))
        assertEquals("nothing before the first", 0, ends(0f, 100f))
        assertEquals("nor after the last", 3, ends(3f, -100f))
    }

    @Test fun aTapShowsTheNextOne() {
        assertEquals(1, ends(0f))
        assertEquals("a finger is never quite still", 2, ends(1f, 7f))
        assertEquals("after the engine it starts over", 0, ends(3f))
        assertEquals("there and back is not a tap", 1, ends(1f, -30f, 0f))
    }

    /** Android's own back gesture takes a swipe from the edge away: the view stays what it was. */
    @Test fun aTouchTakenAwayChangesNothing() {
        assertEquals(1, ends(1f, -80f, lifted = false))
        assertEquals(1, ends(1f, lifted = false))
    }

    /** Up or down, as when one reaches for something else: not a tap, however little it goes sideways. */
    @Test fun aStrokeUpIsNotATap() {
        val swipe = CarSwipe(1f)
        swipe.to(2f, across = 60f)
        assertEquals(1, swipe.end(lifted = true))
    }

    /** Touched again while the view is still on its way, it goes on from the view chosen, not from the one passed. */
    @Test fun aSecondTouchCountsFromTheViewChosen() {
        fun after(from: String, vararg fingers: Float, lifted: Boolean = true): CarView {
            val choice = CarViewChoice(from)
            choice.next(atOnce = false)
            repeat(4) { choice.step(1 / 120f) }
            choice.hold(); fingers.forEach { choice.drag(it) }; choice.letGo(lifted, still = false)
            return choice.shown
        }
        assertEquals("two quick taps are two views", CarView.EYES, after("LOW"))
        assertEquals("also from the engine, round to the first", CarView.DOOR, after("ENGINE"))
        assertEquals("two quick swipes too", CarView.EYES, after("LOW", -60f))
        assertEquals("a touch taken away leaves the choice", CarView.DOOR, after("LOW", lifted = false))
    }

    /** In a window with no room for the car a touch has no measure. */
    @Test fun aTouchWithoutMeasureDoesNoHarm() {
        val choice = CarViewChoice("DOOR")
        for (broken in listOf(Float.NaN, Float.POSITIVE_INFINITY)) {
            choice.hold(); choice.drag(broken); choice.letGo(lifted = true, still = false)
            repeat(400) { choice.step(.008f) }
            assertEquals(false, choice.moves)
        }
    }

    @Test fun theChoiceIsKept() {
        val kept = mutableListOf<String>()
        assertEquals("the first time", CarView.DOOR, CarViewChoice().shown)
        assertEquals("a name from an older app", CarView.DOOR, CarViewChoice("ROOF").shown)
        val choice = CarViewChoice("EYES", kept::add)
        assertEquals(2f, choice.at, 0f)
        choice.go(CarView.ENGINE); choice.go(CarView.ENGINE)
        assertEquals(listOf("ENGINE"), kept)
        assertEquals("on its way there", true to 2f, choice.moves to choice.at)
        repeat(400) { choice.step(.008f) }
        assertEquals(false to 3f, choice.moves to choice.at)
    }

    @Test fun withAnimationsOffItIsThereAtOnce() {
        val choice = CarViewChoice("LOW")
        choice.go(CarView.EYES, atOnce = true)
        assertEquals(false to 2f, choice.moves to choice.at)
    }

    /** Leaving the engine is as slow as going to it, and one never passes the view. */
    @Test fun theWayTakesItsTime() {
        fun frames(from: String, to: CarView): Int { val c = CarViewChoice(from); c.go(to); var n = 0; while (c.moves && n < 1_000) { c.step(1 / 120f); n++ }; return n }
        assertEquals(1.0, frames("ENGINE", CarView.EYES).toDouble() / frames("EYES", CarView.ENGINE), .05)
        assert(frames("LOW", CarView.DOOR) < frames("EYES", CarView.ENGINE))
    }
}
