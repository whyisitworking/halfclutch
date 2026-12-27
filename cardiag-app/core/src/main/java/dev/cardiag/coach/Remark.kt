package dev.cardiag.coach

/** A kind of moment the arithmetic finds, whether good or bad. In the order the [Trees] were taught. */
internal enum class Happening { UP, DOWN, PULL, PRESS, BRAKE, HELD, STEADY, ROLL, GAS, LIFT, AWAY }

/** How something the driver did went, from the worst to the best (D76). What the coach is not sure of is [FINE], never [BAD]. */
enum class Verdict { BAD, FINE, GOOD, BEST }

/** One thing the driver did, on the engine's line. One that comes with the same [tMs] takes this one's place. [news]: a mistake put right, or the best of all. */
data class Dot(val tMs: Long, val verdict: Verdict, val news: Boolean = false)

/** The sound before the words, for good news alone. */
enum class Chime { PUT_RIGHT, BEST }

/** One thing to say (D71): on the screen what to do, [act], over the reason, [why]; aloud the whole of it, as it is [said]. */
internal class Line(val act: String, val why: String, val said: String)

/**
 * What the coach may speak about (D65, D66), in short and plain words (D77). [title] and [tip] stand on a drive's page, and [next] ends its
 * headline; a [good] one has neither. [lesson] is the lesson that practises it. A mistake that comes again is explained another way, and one of
 * the [rights] is said once it is put right (D76). {g} in the [lines] is the gear and {h} the one to take instead, mostly the one below: "3rd" on the screen, "third" aloud,
 * {G} and {H} where a sentence begins.
 */
enum class Reason(val good: Boolean, val title: String, val tip: String?, val next: String?, val lesson: String, private val rights: List<Line>, private vararg val lines: Line) {
    EARLY(false, "Changing up too early", "Hold the lower gear a little longer.", "hold each gear a little longer", "gears",
        listOf(
            Line("Good.", "{g} at the right time", "Good. {G} at the right time."),
            Line("Better.", "{g} pulls easily now", "Better. {G} pulls easily now."),
            Line("Well timed.", "{g} is right here", "Well timed. {G} is right here."),
        ),
        Line("Stay in {h} longer.", "Too early for {g}", "Too early for {g}. Stay in {h} longer."),
        Line("Give {h} more time.", "{g} came too early again", "{G} came too early again. Give {h} more time."),
        Line("Hold {h} till it pulls.", "Then take {g}", "Hold {h} until it pulls strongly. Then take {g}."),
    ),
    GEAR(false, "Too high a gear at low speed", "Change down before you press.", "change down sooner at low speed", "gears",
        listOf(
            Line("Good.", "{g} is right", "Good. {G} is right."),
            Line("Good, {g}.", "It pulls well now", "Good. {G} pulls well now."),
            Line("That’s the gear.", "{g} pulls easily", "That's the gear. {G} pulls easily."),
        ),
        Line("Take {h}.", "{g} is too high here", "{G} is too high here. Take {h}."),
        Line("Take {h}.", "{g} again at this speed", "{G} again at this speed. Take {h}."),
        Line("Take {h}.", "Too slow for {g}", "Too slow for {g}. Take {h}."),
    ),
    STRUGGLE(false, "Pressing hard at low revs", "Let the revs build, then press.", "let the revs build before you press", "throttle",
        listOf(
            Line("Better.", "You let the revs build", "Better. You let the revs build."),
            Line("Good.", "The revs built up first", "Good. The revs built up first."),
            Line("Well waited.", "You let the revs build", "Well waited. You let the revs build."),
        ),
        Line("Press gently.", "The revs were low", "The revs were low. Press gently."),
        Line("Press gently first.", "Low revs again", "Low revs again. Press gently first."),
        Line("Let the revs build.", "Then press", "Let the revs build, then press."),
    ),
    PULLBRAKE(false, "Speeding up, then braking", "Lift off sooner.", "lift off sooner", "brakes",
        listOf(
            Line("Good.", "You lifted off early", "Good. You lifted off early."),
            Line("Better.", "You hardly needed the brake", "Better. You hardly needed the brake."),
            Line("Good.", "You let it slow down first", "Good. You let it slow down first."),
        ),
        Line("Lift off sooner.", "You sped up, then braked", "You sped up, then braked. Lift off sooner."),
        Line("Lift off sooner.", "Sped up and braked again", "Sped up and braked again. Lift off sooner."),
        Line("Lift off early.", "If you’ll brake soon", "If you'll brake soon, lift off early."),
    ),
    UPBRAKE(false, "Changing up, then braking", "Look ahead before you change up.", "look ahead before you change up", "gears", emptyList(),
        Line("Look further ahead.", "You changed up, then braked", "You changed up, then braked. Look further ahead."),
        Line("Stay in the lower gear.", "Changed up and braked again", "Changed up and braked again. Stay in the lower gear."),
        Line("Look ahead first.", "Then change up", "Look ahead first, then change up."),
    ),
    BEND(false, "Braking in a bend", "Slow down before it.", "slow down before the bend", "brakes",
        listOf(
            Line("Good.", "You braked before the bend", "Good. You braked before the bend."),
            Line("Better.", "You braked, then turned", "Better. You braked, then turned."),
            Line("Well done.", "You slowed before the bend", "Well done. You slowed before the bend."),
        ),
        Line("Brake before the bend.", "Not in it", "Brake before the bend, not in it."),
        Line("Slow down before it.", "Braking in the bend again", "Braking in the bend again. Slow down before it."),
        Line("Brake first.", "Then turn", "Brake first, then turn."),
    ),
    WAIT(false, "Waiting with the clutch down", "Take neutral and rest your foot.", "take neutral when you wait", "clutch",
        listOf(
            Line("Good.", "Neutral while you wait", "Good. Neutral while you wait."),
            Line("Good, neutral.", "The clutch can rest", "Good, neutral. The clutch can rest."),
            Line("Neutral again.", "Just right", "Neutral again. Just right."),
        ),
        Line("Take neutral.", "Long wait", "Long wait. Take neutral."),
        Line("Take neutral.", "The clutch is still down", "The clutch is still down. Take neutral."),
        Line("Neutral, clutch up.", "Still waiting", "Still waiting. Neutral, clutch up."),
    ),
    COLD(false, "High revs on a cold engine", "Keep them low until it warms up.", "keep the revs low while it’s cold", "warm-up", emptyList(),
        Line("Keep the revs low.", "The engine is cold", "The engine is cold. Keep the revs low."),
        Line("Change up early.", "The engine is still cold", "The engine is still cold. Change up early."),
        Line("Go gently for now.", "The engine is cold", "The engine is cold. Go gently for now."),
    ),
    /** Not a mistake: a real emergency stop, after which it only asks. */
    HARDSTOP(false, "Hard stops", null, null, "brakes", emptyList(),
        Line("You okay?", "That was a hard stop", "That was a hard stop. You okay?"),
    ),
    /** Not a mistake either, but told before one (D77): the revs are too low for {g}. */
    LOWER(false, "Told to change down", null, null, "gears", emptyList(),
        Line("Take {h}.", "The revs are low", "Take {h}."),
    ),
    /** The revs are high enough for {g}. */
    HIGHER(false, "Told to change up", null, null, "gears", emptyList(),
        Line("{g} now.", "The revs are high enough", "{G} now."),
    ),
    // the small corrections: for what was neither good nor bad (D79)
    /** It braked harder than it needed to. */
    SOFTBRAKE(false, "Braking a little hard", null, null, "brakes", emptyList(),
        Line("Brake a little softer.", "That was a bit hard", "That was a bit hard. Brake a little softer."),
        Line("Brake sooner, softer.", "That was a bit hard", "Next time, brake sooner and softer."),
    ),
    /** The accelerator went down suddenly. */
    SLOWPEDAL(false, "Sudden on the accelerator", null, null, "throttle", emptyList(),
        Line("Press more slowly.", "That was a sudden press", "Press the accelerator more slowly."),
        Line("Ease onto it.", "That was a sudden press", "Ease onto the accelerator."),
    ),
    /** Down with too few revs for the lower gear. */
    MOREREVS(false, "Too few revs going down", null, null, "gears", emptyList(),
        Line("Raise the revs first.", "Then bring the clutch up", "Raise the revs a little before the clutch comes up."),
    ),
    /** Up with the revs still high. */
    LETDROP(false, "Too many revs going up", null, null, "gears", emptyList(),
        Line("Let the revs drop.", "Then clutch up", "Let the revs drop, then clutch up."),
    ),
    /** Up, and the revs fell further than they had to. */
    QUICKER(false, "A slow change up", null, null, "gears", emptyList(),
        Line("Change quicker.", "The revs fell too far", "Change a little quicker."),
    ),
    /** Moving off, and the clutch pulled the revs well below idling. */
    LITTLEREVS(false, "Few revs moving off", null, null, "clutch", emptyList(),
        Line("A little accelerator.", "As the clutch comes up", "A little accelerator as the clutch comes up."),
    ),
    /** Standing with the clutch down, not yet for long. */
    NEUTRAL(false, "Clutch down at a stop", null, null, "clutch", emptyList(),
        Line("Take neutral.", "If you’re waiting", "Neutral, if you're waiting."),
        Line("Take neutral.", "If this takes a while", "If this takes a while, take neutral."),
    ),
    GOODUP(true, "Clean changes up", null, null, "gears", emptyList(),
        Line("Good change.", "The revs landed right", "Good change."),
        Line("Well timed.", "It took over smoothly", "Well timed."),
        Line("Good change up.", "Right when it was needed", "Good change up."),
    ),
    MATCH(true, "Matching the revs going down", null, null, "gears", emptyList(),
        Line("Good change down.", "The revs were ready", "Good change down."),
        Line("Revs matched.", "That’s how to change down", "Revs matched. Good."),
        Line("Clean change down.", "The revs were ready", "Clean change down."),
    ),
    PERFECT(true, "Perfect changes down", null, null, "gears", emptyList(),
        Line("Perfect change down.", "The revs matched exactly", "Perfect change down. The revs matched exactly."),
        Line("Another perfect one.", "The revs matched exactly", "Another perfect change down."),
    ),
    STEADY(true, "One steady speed", null, null, "fuel", emptyList(),
        Line("Good, steady speed.", "That saves diesel", "Good, steady speed."),
        Line("Nice and steady.", "Easy on the engine", "Nice and steady."),
        Line("Steady again.", "That saves diesel", "Steady again. Good."),
    ),
    ROLL(true, "Letting the car roll", null, null, "fuel", emptyList(),
        Line("Good, let it roll.", "It uses almost no diesel", "Good. Let it roll."),
        Line("Good, off early.", "The road turns the engine", "Good. Foot off early."),
        Line("Rolling in gear.", "It uses almost no diesel", "Rolling in gear. Good."),
    ),
    GOODBRAKE(true, "Braking gently", null, null, "brakes", emptyList(),
        Line("Smooth braking.", "Gentle on the pedal", "Smooth braking."),
        Line("Good, gentle braking.", "Easy on the brakes", "Good. Gentle braking."),
        Line("Smooth slowing.", "Gentle on the pedal", "Smooth slowing."),
    ),
    SQUEEZE(true, "Easing onto the accelerator", null, null, "throttle", emptyList(),
        Line("Good, easy on.", "Gentle on the accelerator", "Good. Easy on the accelerator."),
        Line("Light foot.", "Gentle on the accelerator", "Light foot. Good."),
        Line("Good, gentle press.", "Easy on the accelerator", "Good. Gentle press."),
    ),
    PULLAWAY(true, "Moving off smoothly", null, null, "clutch", emptyList(),
        Line("Smooth start.", "The clutch came up well", "Smooth start."),
        Line("Good start.", "No jerk", "Good start."),
        Line("Easy start.", "The clutch came up well", "Easy start. Good."),
    );

    /** Whether there is something to say once it is put right. */
    internal val canBeRight get() = rights.isNotEmpty()

    /** Its second line says that the same gear came again. */
    internal val namesGear get() = this == EARLY || this == GEAR

    /** What it does to the car, or why it matters, told to a driver who wants to know (D80): what happens, not that something is bad. The driver may have done as told by the time it is said, so it speaks of any time, not of now. */
    internal val because get() = when (this) {
        EARLY -> "The engine is weak at these revs, so the car picks up slowly."
        GEAR -> "In too high a gear, the car speeds up slowly, even if you press hard."
        STRUGGLE -> "At low revs the engine gets little air, so more of the diesel turns to soot."
        PULLBRAKE -> "The diesel you just burned went into heating the brakes."
        UPBRAKE -> "You used the clutch and the gears for nothing."
        BEND -> "A tyre that is braking has less grip for turning. In the wet, the car can slide straight on."
        WAIT -> "With the clutch down, your foot presses on a small bearing. To replace it, the gearbox has to come out."
        COLD -> "Cold oil is thick, so it doesn't protect the engine as well yet."
        SOFTBRAKE -> "The car behind may not stop as fast as you."
        SLOWPEDAL -> "In a low gear, a sudden press makes the car jump, and everyone's head goes back."
        LITTLEREVS -> "Without it, the clutch can pull the engine down until it stops."
        MOREREVS -> "A lower gear needs higher revs. Without them, the car jerks back."
        LETDROP -> "A higher gear needs lower revs. With too many, the car jumps forward."
        QUICKER -> "The revs fell too far, so the car drags as the clutch comes up."
        else -> null
    }

    /** Told beforehand, for the driver to act on at once: it judges nothing that was done. */
    val cue get() = this == LOWER || this == HIGHER

    /** A small correction of something that was fine (D79). */
    val hint get() = this in SOFTBRAKE..NEUTRAL

    /** Told in passing: it is not counted, listed or gone to in a past drive. */
    val aside get() = cue || hint

    val mistake get() = !good && !aside && this != HARDSTOP

    /** Reasons that ask for the same thing have the same one, and are not told one right after the other. */
    internal val asks get() = when (this) {
        EARLY, GEAR -> LOWER
        NEUTRAL -> WAIT
        UPBRAKE -> PULLBRAKE
        else -> this
    }

    internal fun say(turn: Int, gear: Int, to: Int = gear - 1) = lines[turn % lines.size].about(gear, to)

    internal fun putRight(turn: Int, gear: Int) = rights[turn % rights.size].about(gear, gear - 1)

    internal companion object {
        /** For [GEAR] and [LOWER], when the driver was told of the gear and is still in it. */
        fun stillIn(gear: Int, to: Int = gear - 1) = Line("Take {h}.", "Still in {g}", "Still in {g}. Take {h}.").about(gear, to)

        private fun Line.about(gear: Int, to: Int) = Line(act.shown(gear, to), why.shown(gear, to), said.spoken(gear, to))

        private val SHOWN = listOf("1st", "2nd", "3rd", "4th", "5th")
        private val SPOKEN = listOf("first", "second", "third", "fourth", "fifth")

        private fun String.shown(gear: Int, to: Int) = replace("{g}", SHOWN.of(gear)).replace("{h}", SHOWN.of(to))

        private fun String.spoken(gear: Int, to: Int) = replace("{g}", SPOKEN.of(gear)).replace("{h}", SPOKEN.of(to))
            .replace("{G}", SPOKEN.of(gear).replaceFirstChar(Char::uppercase)).replace("{H}", SPOKEN.of(to).replaceFirstChar(Char::uppercase))

        private fun List<String>.of(gear: Int) = getOrElse(gear - 1) { "" }
    }
}

/**
 * Something the coach says at [tMs] about the moment at [momentMs]: [text] aloud, and on the screen [act] over [why]. The mistake
 * has come [again] on this drive, or, once [fixed], had done before it was put right.
 */
data class Remark(
    val tMs: Long, val momentMs: Long, val reason: Reason, val text: String, val act: String = text, val why: String = "", val again: Boolean = false, val fixed: Boolean = false,
) {
    val good get() = fixed || reason.good

    val chime get() = if (fixed) Chime.PUT_RIGHT else if (reason == Reason.PERFECT) Chime.BEST else null

    /** The same, and then why it matters, if there is a reason to give. */
    fun explained() = reason.because?.takeIf { !fixed }?.let { copy(text = "$text $it") } ?: this

    /** About how long it takes to say. */
    val saysMs get() = BEGINS_MS + text.length * LETTER_MS + if (chime == null) 0 else CHIME_MS

    internal constructor(tMs: Long, momentMs: Long, reason: Reason, line: Line, again: Boolean, fixed: Boolean) : this(tMs, momentMs, reason, line.said, line.act, line.why, again, fixed)

    private companion object {
        // measured on twenty lines of Trevor's
        const val BEGINS_MS = 520L
        const val LETTER_MS = 70L
        const val CHIME_MS = 600L
    }
}

/**
 * A past drive's remarks as they are told to a driver who wants to know why (D80): the first of each kind that has time for
 * it before the next is [Remark.explained], and so is the one [asked] for. What was only told in passing meanwhile is left out.
 */
fun List<Remark>.explained(asked: Long? = null): List<Remark> {
    val done = HashSet<Reason>()
    val all = ArrayList<Remark>()
    var quietTo = Long.MIN_VALUE
    forEachIndexed { i, r ->
        if (r.tMs < quietTo) return@forEachIndexed
        val long = r.explained()
        val next = drop(i + 1).firstOrNull { !it.reason.aside }
        val told = r.reason in done && !(r.momentMs == asked && !r.reason.aside)
        if (long == r || told || next != null && next.tMs < r.tMs + long.saysMs) { all += r; return@forEachIndexed }
        done += r.reason
        all += long
        quietTo = r.tMs + long.saysMs
    }
    return all
}
