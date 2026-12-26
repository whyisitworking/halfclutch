package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTest {
    private class FakeVoice : CoachVoice {
        val said = mutableListOf<String>()
        val pending = mutableListOf<(Boolean) -> Unit>()
        var stops = 0
        override fun say(text: String, chime: Chime?, done: (Boolean) -> Unit) {
            said += text
            pending += done
        }
        override fun stop() {
            stops++
        }
        fun finish(ok: Boolean = true) = pending.removeAt(0)(ok)
    }

    private val text = "First one. Is it second? Third!"

    @Test fun sentencesGoOneAfterAnother() {
        val voice = FakeVoice()
        val reader = Reader(voice)
        reader.read(text)
        assertEquals(listOf("First one."), voice.said)
        assertTrue(reader.reading.value)
        voice.finish()
        assertEquals(listOf("First one.", "Is it second?"), voice.said)
        voice.finish()
        voice.finish()
        assertEquals(listOf("First one.", "Is it second?", "Third!"), voice.said)
        assertFalse(reader.reading.value)
    }

    @Test fun stopStopsTheVoiceAndSaysNoMore() {
        val voice = FakeVoice()
        val reader = Reader(voice)
        reader.read(text)
        reader.stop()
        assertEquals(1, voice.stops)
        assertFalse(reader.reading.value)
        voice.finish(false)
        assertEquals(listOf("First one."), voice.said)
    }

    @Test fun aFailedSentenceEndsTheReading() {
        val voice = FakeVoice()
        val reader = Reader(voice)
        reader.read(text)
        voice.finish(false)
        assertEquals(listOf("First one."), voice.said)
        assertFalse(reader.reading.value)
    }

    @Test fun readWhileReadingStartsOver() {
        val voice = FakeVoice()
        val reader = Reader(voice)
        reader.read(text)
        reader.read("Again. Once more.")
        assertEquals(1, voice.stops)
        assertEquals(listOf("First one.", "Again."), voice.said)
        voice.finish(true) // late end of the old sentence must not move the new reading on
        assertEquals(listOf("First one.", "Again."), voice.said)
        voice.finish()
        assertEquals(listOf("First one.", "Again.", "Once more."), voice.said)
        assertTrue(reader.reading.value)
    }

    @Test fun noVoiceReadsNothing() {
        val reader = Reader(null)
        reader.read(text)
        assertFalse(reader.reading.value)
    }

    @Test fun spokenLengthRoundsToTenSeconds() {
        assertEquals("About 1 min 30 s", spokenLength(List(225) { "w" }.joinToString(" ")))
        assertEquals("About 40 s", spokenLength(List(100) { "w" }.joinToString(" ")))
        assertEquals("About 2 min", spokenLength(List(300) { "w" }.joinToString(" ")))
    }
}
