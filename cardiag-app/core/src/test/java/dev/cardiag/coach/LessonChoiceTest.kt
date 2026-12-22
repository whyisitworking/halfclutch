package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LessonChoiceTest {
    private class Prefs(var id: String? = null) : KeptLesson {
        val log = mutableListOf<String>()
        override fun read() = id
        override fun keep(id: String) { log += "keep $id"; this.id = id }
        override fun forget() { log += "forget"; id = null }
    }

    @Test fun theLessonKeptIsGivenBack() {
        assertEquals("throttle", LessonChoice(Prefs("throttle")).restored())
        assertNull(LessonChoice(Prefs()).restored())
    }

    @Test fun aChosenLessonIsKept() {
        val prefs = Prefs()
        LessonChoice(prefs).chosen("throttle")
        assertEquals("throttle", prefs.id)
    }

    @Test fun anotherLessonTakesItsPlace() {
        val prefs = Prefs()
        val choice = LessonChoice(prefs)
        choice.chosen("throttle"); choice.chosen("gears")
        assertEquals(listOf("keep throttle", "keep gears"), prefs.log)
    }

    @Test fun aLessonLetGoOfIsForgotten() {
        val prefs = Prefs()
        val choice = LessonChoice(prefs)
        choice.chosen("throttle"); choice.chosen(null)
        assertNull(prefs.id)
        choice.chosen(null)
        assertEquals("once", listOf("keep throttle", "forget"), prefs.log)
    }

    /** The coach starts with none before the kept one is given back: that null must not forget it. */
    @Test fun nothingIsForgottenBeforeALessonIsFirstChosenOrRestored() {
        val prefs = Prefs("throttle")
        LessonChoice(prefs).chosen(null)
        assertEquals("throttle", prefs.id)
        assertEquals(emptyList<String>(), prefs.log)
    }
}
