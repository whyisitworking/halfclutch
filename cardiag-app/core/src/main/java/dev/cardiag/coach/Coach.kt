package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import dev.cardiag.drive.EngineRun
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.CarState
import dev.cardiag.live.Flag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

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
    val level: Level = Level.OFTEN,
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
 * The coach: hears the car message by message ([heard], from the recorder's [CarState]), adds the
 * phone's motion to make moments, runs the rules, speaks through one [SpeechGate], and sums up each
 * drive as a [DriveOutcome].
 *
 * One drive starts at the first moment with the engine turning, and ends when no message has come
 * for over 2 s ([EngineRun]). A stall does not end it. Off, or not [inFront], it does not watch. Each drive has its own
 * summary, but one that begins under ten minutes after the last is the same trip going on (the cable pulled, another app
 * in front): what was said, that the car has moved, and the tallies kept for the next trip carry over.
 * Messages arrive on the board's thread and the rest from others, so everything here holds one lock,
 * except the voice, which is always called outside it. The summary's file is kept by [tick] and the
 * other calls from the owner, never on the board's thread, and so are the lessons' file and the last drive's tallies.
 *
 * A lesson chosen with [lesson] runs for one drive, from the next drive's start (one chosen mid-drive
 * waits for the next), with the coach on or off. It adds its lesson-only rules, speaks only about its
 * rules, on its own schedule at Rare and Often alike, says nothing on Silent, and at the end gives a review; then the coach is
 * back to its settings. [stopLesson] lets go of it: a drive stopped mid-lesson gives no review and keeps
 * no record.
 */
class Coach(
    private val profile: CarProfile,
    private val book: RuleBook,
    private val lessons: LessonBook,
    private val store: SummaryStore,
    private val lessonStore: LessonStore,
    private val lastDriveStore: LastDriveStore,
    private val voice: CoachVoice?,
    private val now: () -> Long,
    private val clock: (Long) -> String,
    private val wallNow: () -> Long,
    private val random: Random = Random.Default,
) : CarListener {
    /** This drive's rules: the active ones, and a lesson's lesson-only ones. The detectors are rebuilt when they change. */
    private var rules: List<Rule>? = null
    private var detectors: List<Detector> = emptyList()
    private val phone = Motion()
    private val reading = Motion.Reading()
    /** The one voice's door; what to say comes from this drive's policy, the coach's or the lesson's. */
    private val gate = SpeechGate()
    /** The coach's policy, while the coach speaks in its own way this drive; told of a change of level. */
    private var talk: CoachPolicy? = null
    private var recent = Recent()

    /** A lesson with its last practice, read when it is chosen. */
    private class Choice(val lesson: Lesson, val last: Practice?)
    private var chosen: Choice? = null
    /** The lesson of the drive under way. */
    private var practice: Choice? = null

    private var on = false
    private var level = Level.OFTEN
    private var front = true
    private var listen = false
    private var known: Boolean? = null

    private val run = EngineRun(RUNNING_RPM)
    private var lastMomentAt: Long? = null
    private var runningMs = 0L
    private var speeds = FloatArray(1_024)
    private var speedCount = 0
    private var nextSpeedAt = 0L

    private var lastSaid: Pair<String, Long>? = null
    private var flags: List<Flag> = emptyList()
    private var summary: CoachSummary? = store.read()
    private var review: LessonReview? = lessonStore.review()
    /** The practice to keep, once [save] runs. */
    private var keep: Practice? = null
    /** The last trip's tallies, for this one to be better than, and those to keep once [save] runs. */
    private var last: Map<String, Tally> = lastDriveStore.read()
    /** This trip's drives that have ended, and when the newest did; null before the first. */
    private var trip: Trip? = null
    private var endedAt: Long? = null
    private var keepLast: Map<String, Tally>? = null
    /** [review] changed, so the lessons' file must show it. */
    private var reviewBehind = false

    /** Calls to the voice, made after the lock is let go. */
    private val later = ArrayList<() -> Unit>()
    /** The files must be made to match [summary], [review], [keep] and [keepLast]; done off the board's thread, in [save]. */
    private var storeBehind = false
    private val storeLock = Any()
    private var changed = false
    private val mutableState = MutableStateFlow(CoachState(summary = summary, review = review))
    val state: StateFlow<CoachState> = mutableState.asStateFlow()

    fun settings(on: Boolean, level: Level) {
        act {
            this.on = on
            this.level = level
            if (level != Level.SILENT) talk?.level = level
            changed = true
            if (!watching()) if (run.endsUnwatched()) end()
            if (muted()) stopVoice()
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
                // what the lesson queued is not said; the coach speaks on, in its own way, if it is on
                rules?.let(::letGoOfLimits)
                rules?.let { gate.policy = coachPolicy(it) }
                stopVoice()
            }
            if (!watching()) if (run.endsUnwatched()) end()
            changed = true
        }
        save()
    }

    /** The rules go back to the coach's own limits; one judged by the lesson's until now starts counting again. */
    private fun letGoOfLimits(old: List<Rule>) {
        val own = old.map { r -> book.rules.first { it.id == r.id } }
        detectors = detectors.mapIndexed { i, d -> if (own[i] == old[i]) d else detectorFor(own[i]) }
        rules = own
    }

    /** False when the app is not in front, as when the picture-in-picture window is closed: it stops watching. */
    fun inFront(yes: Boolean) {
        act {
            front = yes
            if (!yes) if (run.endsLeavingFront()) end()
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

    /** Called every 250 ms by the owner, to see the messages stop, and to keep the summary's file. */
    fun tick() {
        act { if (run.endsInSilence(now())) end() }
        save()
    }

    /** One message from the car, on the board's thread. Not in front, the coach does not hear. */
    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) = act { if (front) heardLocked(tMs, known, moment) }

    private fun heardLocked(tMs: Long, known: Boolean?, moment: CarMoment?) {
        run.heard(tMs)
        moment?.let { c ->
            phone.read(c.tMs, reading)
            hear(Moment(c.tMs, c.rpm, c.kmh, c.effort, c.pedal, c.coolant, c.clutch, c.brake, reading.turning, reading.jolt, reading.turnRate))
        }
        if (known != this.known) { this.known = known; changed = true }
    }


    private fun watching() = on || chosen != null || practice != null

    /** Nothing may be said: not in front, no voice, the driver being listened to, the level Silent, or the coach off outside a lesson. */
    private fun muted() = !front || voice == null || listen || level == Level.SILENT || practice == null && !on

    /** The coach's own way of speaking, at the level set; one set silent speaks at Rare once a level is chosen. */
    private fun coachPolicy(rules: List<Rule>) = CoachPolicy(rules, if (level == Level.SILENT) Level.RARE else level, pick = { it.random(random) }).also { talk = it }

    /** One moment, under the lock. */
    private fun hear(m: Moment) {
        if (!watching()) return
        if (run.starts(m.rpm)) start(m.tMs)
        if (!run.running) return
        val rpm = m.rpm ?: 0f
        lastMomentAt?.let { if (rpm >= RUNNING_RPM) runningMs += minOf(m.tMs - it, MAX_GAP_MS) }
        lastMomentAt = m.tMs
        val kmh = m.kmh
        if (kmh != null && m.tMs >= nextSpeedAt) { keepSpeed(kmh); nextSpeedAt = m.tMs + 1_000 }

        recent.add(m)
        detectors.hear(m, recent, clean = { id, shows -> gate.clean(id, recent.marks, shows) }, found = gate::found)
        // the gate gives one phrase at a time, and lets go of one that never ended
        gate.muted = muted()
        val before = gate.speaking
        val u = gate.next(m, recent)
        if (u == null) { if (before !== gate.speaking) changed = true; return }
        say(u, m.tMs)
    }

    private fun say(u: Utterance, atMs: Long) {
        val v = voice ?: return
        lastSaid = u.text to atMs
        // the flag shows the words without their full stop, as drawn
        flags = flags + Flag(atMs, u.text.removeSuffix("."))
        changed = true
        later += { v.say(u.text) { _ -> done(u) } }
    }

    /** The phrase has ended, well or not; it counts as said either way. */
    private fun done(u: Utterance) = act {
        if (!gate.done(u, now())) return@act // the drive ended meanwhile
        changed = true
    }

    private fun stopVoice() {
        gate.cut() ?: return
        changed = true
        voice?.let { v -> later += v::stop }
    }

    private fun start(tMs: Long) {
        val resumed = endedAt?.let { tMs - it < SAME_TRIP_MS } == true
        if (!resumed) {
            trip?.kept()?.let { last = it }
            trip = null
        }
        summary = null
        if (review != null) { review = null; reviewBehind = true }
        storeBehind = true
        practice = chosen
        val ids = practice?.lesson?.rules
        val rules = (book.active(profile) + ids?.let { book.forLesson(profile, it).filter(Rule::lessonOnly) }.orEmpty())
            .map { if (ids != null && it.id in ids) it.forLesson() else it }
        val moved = resumed && detectors.any { it is ColdIdle && it.moved }
        if (rules == this.rules) {
            detectors.forEach(Detector::reset)
        } else {
            this.rules = rules
            detectors = rules.map(::detectorFor)
        }
        for (d in detectors) {
            if (d is ColdIdle) d.moved = moved
            if (d is BetterThanLast) d.compare(last, trip?.tallies.orEmpty())
        }
        // a lesson's schedule replaces the coach's, on or off
        talk = null
        gate.begin(rules, ids?.let { LessonPolicy(rules, it.toSet(), pick = { p -> p.random(random) }) } ?: coachPolicy(rules), resumed)
        recent = Recent(from = recent.marks.next())
        lastMomentAt = null
        runningMs = 0L
        speedCount = 0
        nextSpeedAt = 0L
        lastSaid = null
        flags = emptyList()
        changed = true
    }

    /** The drive has ended ([EngineRun] said so). */
    private fun end() {
        stopVoice()
        val outcome = DriveOutcome.of(detectors, gate.said, runningMs, speeds.copyOf(speedCount), run.lastHeardMs)
        summary = summarise(outcome, lesson = practice != null, clock = clock)
        trip = Trip(outcome, trip).also { t -> t.kept()?.let { keepLast = it } }
        endedAt = run.lastHeardMs
        practice?.let { p ->
            val l = p.lesson
            val (r, kept) = review(outcome, l, p.last, wallNow())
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
            var tallies: Map<String, Tally>? = null
            val (s, r, p) = synchronized(this) {
                if (!storeBehind) return
                storeBehind = false
                show = reviewBehind
                reviewBehind = false
                tallies = keepLast
                keepLast = null
                Triple(summary, review, keep).also { keep = null }
            }
            if (s == null) store.clear() else store.write(s)
            p?.let(lessonStore::keep)
            tallies?.let(lastDriveStore::write)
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
                mutableState.value = CoachState(on, level, known, gate.speaking?.text, lastSaid, flags, summary, run.running, l?.title, l?.id, practice != null, review)
            }
            if (later.isEmpty()) emptyList() else later.toList().also { later.clear() }
        }
        for (c in calls) c()
    }

    private companion object {
        /** A drive that begins this soon after the last goes on with the same trip. */
        const val SAME_TRIP_MS = 10 * 60_000L
    }
}
