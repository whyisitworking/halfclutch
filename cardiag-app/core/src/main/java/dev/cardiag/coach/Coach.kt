package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.CarState
import dev.cardiag.live.Flag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks a phrase. [done] is called once, on any thread, when the sound ends (true) or fails (false). */
interface CoachVoice {
    fun say(text: String, done: (ok: Boolean) -> Unit)
    fun stop()
}

/**
 * What the screens show of the coach. [speaking] holds the words while they are being said, and
 * [lastSaid] the last words with when they were said. [flags] are this drive's, one per phrase.
 * [summary] is the last drive's, until the next one starts. [lesson] is the title of the lesson
 * being practised, or else of the one chosen for the next drive, [lessonId] its id, [practising] true while this
 * drive practises it, and [review] the last lesson drive's, until the next drive starts.
 */
data class CoachState(
    val on: Boolean = false,
    val level: Level = Level.RARE,
    val known: Boolean? = null,
    val speaking: String? = null,
    val lastSaid: Pair<String, Long>? = null,
    val flags: List<Flag> = emptyList(),
    val summary: CoachSummary? = null,
    val driving: Boolean = false,
    val lesson: String? = null,
    val lessonId: String? = null,
    val practising: Boolean = false,
    val review: LessonReview? = null,
)

/**
 * The coach: hears every real message from the car (the recorder passes them on), makes moments,
 * runs the rules, decides when to speak, and sums up each drive.
 *
 * One drive starts at the first moment with the engine turning, and ends when no message has come
 * for over 2 s, or on [unplugged]. A stall does not end it. Off, or not [inFront], it does not watch.
 * Messages arrive on the board's thread and the rest from others, so everything here holds one lock,
 * except the voice, which is always called outside it. The summary's file is kept by [tick] and the
 * other calls from the owner, never on the board's thread, and so are the lessons' file.
 *
 * A lesson chosen with [lesson] runs for one drive, from the next drive's start (one chosen mid-drive
 * waits for the next), with the coach on or off. It adds its lesson-only rules, speaks only about its
 * rules, on its own schedule whatever the level, and at the end gives a review; then the coach is
 * back to its settings. [stopLesson] lets go of it: a drive stopped mid-lesson gives no review and keeps
 * no record.
 */
class Coach(
    private val profile: CarProfile,
    private val book: RuleBook,
    private val lessons: LessonBook,
    private val store: SummaryStore,
    private val lessonStore: LessonStore,
    private val voice: CoachVoice?,
    private val now: () -> Long,
    private val clock: (Long) -> String,
    private val wallNow: () -> Long,
) : BoardListener, CarListener {
    /** This drive's rules: the active ones, and a lesson's lesson-only ones. The detectors and speaker are rebuilt when they change. */
    private var rules: List<Rule>? = null
    private var detectors: List<Detector> = emptyList()
    private val phone = Motion()
    /** The car as heard through [onFrame], only while in front; the recorder will feed [heard] from its own instead. */
    private val car = CarState(profile)
    private val reading = Motion.Reading()
    private lateinit var speaker: Speaker
    private var recent = Recent()

    /** A lesson with its last practice, read when it is chosen. */
    private class Choice(val lesson: Lesson, val last: Practice?)
    private var chosen: Choice? = null
    /** The lesson of the drive under way. */
    private var practice: Choice? = null
    /** Its rule ids, for the speaker. */
    private var lessonIds: Set<String>? = null

    private var on = false
    private var level = Level.RARE
    private var front = true
    private var listen = false
    private var known: Boolean? = null

    private var driving = false
    private var lastFrameAt = 0L
    private var lastMomentAt: Long? = null
    private var runningMs = 0L
    private var speeds = FloatArray(1_024)
    private var speedCount = 0
    private var nextSpeedAt = 0L

    private var inFlight: Utterance? = null
    private var lastSaid: Pair<String, Long>? = null
    private var flags: List<Flag> = emptyList()
    private var summary: CoachSummary? = store.read()
    private var review: LessonReview? = lessonStore.review()
    /** The practice to keep, once [save] runs. */
    private var keep: Practice? = null
    /** [review] changed, so the lessons' file must show it. */
    private var reviewBehind = false

    /** Calls to the voice, made after the lock is let go. */
    private val later = ArrayList<() -> Unit>()
    /** The files must be made to match [summary], [review] and [keep]; done off the board's thread, in [save]. */
    private var storeBehind = false
    private val storeLock = Any()
    private var changed = false
    private val mutableState = MutableStateFlow(CoachState(summary = summary, review = review))
    val state: StateFlow<CoachState> = mutableState.asStateFlow()

    fun settings(on: Boolean, level: Level) {
        act {
            this.on = on
            this.level = level
            changed = true
            if (!watching()) end()
            if (voiceLevel() == Level.SILENT) stopVoice()
        }
        save()
    }

    /** Chooses the lesson for the next drive. */
    fun lesson(id: String) {
        val l = lessons.lesson(id)
        val last = l?.let { synchronized(storeLock) { lessonStore.last(it.id) } }
        act {
            chosen = l?.let { Choice(it, last) }
            changed = true
        }
    }

    /** Lets go of the chosen lesson, and of one being practised; a drive with the coach off then ends. */
    fun stopLesson() {
        act {
            chosen = null
            if (practice != null) {
                practice = null
                lessonIds = null
                speaker.leaveLesson()
                stopVoice()
            }
            if (!watching()) end()
            changed = true
        }
        save()
    }

    /** False when the app is not in front, as when the picture-in-picture window is closed: it stops watching. */
    fun inFront(yes: Boolean) {
        act {
            front = yes
            if (!yes) end()
        }
        save()
    }

    /** True while the microphone listens after a long press on Mark moment. A phrase being said is cut. */
    fun listening(yes: Boolean) = act {
        listen = yes
        if (yes) stopVoice()
    }

    /** One phone reading. [Motion] has its own lock, so this does not wait for messages. */
    fun motion(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) = phone.hear(tMs, ax, ay, az, gx, gy, gz)

    fun unplugged() {
        act { end() }
        save()
    }

    /** Called every 250 ms by the owner, to see the messages stop, and to keep the summary's file. */
    fun tick() {
        act { if (driving && now() - lastFrameAt > END_MS) end() }
        save()
    }

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = act {
        if (!front) return@act
        val t = now()
        val isCar = car.hear(id, data, length, t)
        heardLocked(t, car.known, if (isCar && id == car.engine.id) car.moment(t) else null)
    }

    /** One message from the car, on the board's thread. Not in front, the coach does not hear. */
    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) = act { if (front) heardLocked(tMs, known, moment) }

    private fun heardLocked(tMs: Long, known: Boolean?, moment: CarMoment?) {
        lastFrameAt = tMs
        moment?.let { c ->
            phone.read(c.tMs, reading)
            hear(Moment(c.tMs, c.rpm, c.kmh, c.effort, c.pedal, c.coolant, c.clutch, c.brake, reading.turning, reading.jolt))
        }
        if (known != this.known) { this.known = known; changed = true }
    }

    override fun onReply(text: String) = Unit
    override fun onRefused() = Unit
    override fun onDamaged() = Unit

    private fun watching() = on || chosen != null || practice != null

    private fun voiceLevel() = when {
        !front || voice == null -> Level.SILENT
        // a lesson's schedule replaces the level, on or off; the speaker only minds SILENT then
        practice != null -> Level.RARE
        on -> level
        else -> Level.SILENT
    }

    /** One moment, under the lock. */
    private fun hear(m: Moment) {
        if (!watching()) return
        val rpm = m.rpm ?: 0f
        if (!driving) {
            if (rpm < RUNNING_RPM) return
            start()
        }
        lastMomentAt?.let { if (rpm >= RUNNING_RPM) runningMs += minOf(m.tMs - it, MAX_GAP_MS) }
        lastMomentAt = m.tMs
        val kmh = m.kmh
        if (kmh != null && m.tMs >= nextSpeedAt) { keepSpeed(kmh); nextSpeedAt = m.tMs + 1_000 }

        recent.add(m)
        for (i in detectors.indices) {
            val d = detectors[i]
            val before = d.clean
            val f = d.step(m, recent)
            // told as each chance closes: clean, or on its finding
            repeat(d.clean - before) { speaker.clean(d.rule.id) }
            if (f != null) speaker.found(f)
        }
        // the speaker gives one phrase at a time
        val u = speaker.next(m, recent, listen) ?: return
        say(u, m.tMs)
    }

    private fun say(u: Utterance, atMs: Long) {
        val v = voice ?: return
        inFlight = u
        lastSaid = u.text to atMs
        // the flag shows the words without their full stop, as drawn
        flags = flags + Flag(atMs, u.text.removeSuffix("."))
        changed = true
        later += { v.say(u.text) { _ -> done(u) } }
    }

    /** The phrase has ended, well or not; it counts as said either way. */
    private fun done(u: Utterance) = act {
        if (inFlight !== u) return@act // the drive ended meanwhile
        inFlight = null
        speaker.spoken(u, now())
        changed = true
    }

    private fun stopVoice() {
        val u = inFlight ?: return
        inFlight = null
        speaker.dropped(u)
        changed = true
        voice?.let { v -> later += v::stop }
    }

    private fun start() {
        driving = true
        summary = null
        if (review != null) { review = null; reviewBehind = true }
        storeBehind = true
        practice = chosen
        val ids = practice?.lesson?.rules
        lessonIds = ids?.toSet()
        val rules = book.active(profile) + ids?.let { book.forLesson(profile, it).filter(Rule::lessonOnly) }.orEmpty()
        if (rules == this.rules) {
            detectors.forEach(Detector::reset)
            speaker.reset()
        } else {
            this.rules = rules
            detectors = rules.map(::detectorFor)
            speaker = Speaker(rules, ::voiceLevel, pick = { it.random() }, lesson = { lessonIds })
        }
        recent = Recent()
        lastMomentAt = null
        runningMs = 0L
        speedCount = 0
        nextSpeedAt = 0L
        inFlight = null
        lastSaid = null
        flags = emptyList()
        changed = true
    }

    private fun end() {
        if (!driving) return
        driving = false
        stopVoice()
        val kmh = speeds.copyOf(speedCount)
        summary = summarise(detectors.filterNot { it.rule.lessonOnly }, speaker.said, runningMs, kmh, lastFrameAt, clock)
        practice?.let { p ->
            val l = p.lesson
            val (r, kept) = review(l, detectors, runningMs, describe(runningMs, kmh), p.last, wallNow())
            review = r
            reviewBehind = true
            keep = kept
            val again = chosen
            // chosen again during the drive: compare its next practice with this one
            chosen = if (again === p) null else if (kept != null && again?.lesson?.id == l.id) Choice(again.lesson, kept) else again
            practice = null
        }
        storeBehind = true
        changed = true
    }

    /** Makes the files match the newest summary and review, outside the coach's lock. Never on the board's thread. */
    private fun save() {
        synchronized(storeLock) {
            var show = false
            val (s, r, p) = synchronized(this) {
                if (!storeBehind) return
                storeBehind = false
                show = reviewBehind
                reviewBehind = false
                Triple(summary, review, keep).also { keep = null }
            }
            if (s == null) store.clear() else store.write(s)
            p?.let(lessonStore::keep)
            if (show) lessonStore.show(r)
        }
    }

    private fun keepSpeed(kmh: Float) {
        if (speedCount == speeds.size) speeds = speeds.copyOf(speeds.size * 2)
        speeds[speedCount++] = kmh
    }

    /** Runs [block] under the lock, shows any change, then calls the voice. */
    private inline fun act(block: () -> Unit) {
        val calls = synchronized(this) {
            block()
            if (changed) {
                changed = false
                val l = (practice ?: chosen)?.lesson
                mutableState.value = CoachState(on, level, known, inFlight?.text, lastSaid, flags, summary, driving, l?.title, l?.id, practice != null, review)
            }
            if (later.isEmpty()) emptyList() else later.toList().also { later.clear() }
        }
        for (c in calls) c()
    }

    private companion object {
        const val END_MS = 2_000L
    }
}
