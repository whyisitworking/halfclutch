package dev.cardiag.coach

/** A kind of moment the arithmetic finds, whether good or bad. In the order the [Trees] were taught. */
internal enum class Happening { UP, DOWN, PULL, PRESS, BRAKE, HELD, STEADY, ROLL }

/** One thing to say (D71): on the screen what to do, [act], over the reason, [why]; aloud the whole of it, as it is [said]. */
internal class Line(val act: String, val why: String, val said: String)

/**
 * What the coach may speak about (D65, D66). [title] and [tip] stand on a drive's page, and [next] ends its headline; a [good] one has neither.
 * [lesson] is the lesson that practises it. {g} in the [lines] is the gear, {h} the one below it.
 */
enum class Reason(val good: Boolean, val title: String, val tip: String?, val next: String?, val lesson: String, private vararg val lines: Line) {
    EARLY(false, "Changing up too early", "Hold the lower gear a little longer.", "hold each gear a little longer", "gears",
        Line("Hold {h} a bit longer.", "Bit early for {g}", "Bit early for {g}. Hold {h} a little longer."),
        Line("Stay in {h} longer.", "{g} came too soon", "{g} came too soon. Stay in {h} a bit longer."),
        Line("Let {h} pull more.", "You changed up early", "You changed up early. Let {h} pull a little more."),
    ),
    GEAR(false, "Too high a gear at low speed", "Change down before you press.", "change down sooner at low speed", "gears",
        Line("Take {h}.", "You’re in {g}", "You're in {g}. Take {h}."),
        Line("Take {h}.", "{g} is too high here", "{g} is too high here. Take {h}."),
        Line("Change down to {h}.", "The engine’s struggling in {g}", "The engine's struggling in {g}. Change down to {h}."),
    ),
    STRUGGLE(false, "Pressing hard at low revs", "Let the revs build, then press.", "let the revs build before you press", "throttle",
        Line("Press more gently.", "The engine struggled there", "The engine struggled there. Press more gently."),
        Line("Ease in.", "Too much accelerator, low revs", "That was too much accelerator for such low revs. Ease in."),
        Line("Let the revs build.", "The engine was too slow for that", "The engine was too slow for that. Let the revs build, then press."),
    ),
    PULLBRAKE(false, "Speeding up, then braking", "Ease off sooner.", "ease off sooner", "brakes",
        Line("Ease off sooner.", "You sped up, then braked", "You sped up, then braked. Ease off sooner."),
        Line("Ease off earlier.", "That speed went into the brakes", "That speed went straight into the brakes. Ease off earlier."),
        Line("Look further ahead.", "Accelerator, then the brake", "Hard on the accelerator, then the brake. Look further ahead."),
    ),
    UPBRAKE(false, "Changing up, then braking", "Look ahead before you change up.", "look ahead before you change up", "gears",
        Line("Look further ahead.", "You changed up, then braked", "You changed up, then braked. Look further ahead."),
        Line("Stay in the lower gear.", "You changed up, then had to brake", "You changed up just before braking. Stay in the lower gear."),
        Line("Look ahead first.", "Up a gear, then the brake", "Up a gear, then the brake. Look ahead before you change up."),
    ),
    BEND(false, "Braking in a bend", "Slow down before it.", "slow down before the bend", "brakes",
        Line("Slow down sooner.", "You braked in the bend", "You braked in the bend. Slow down before it."),
        Line("Brake on the straight.", "That was braking in the bend", "That was braking in the bend. Brake earlier, while you're straight."),
        Line("Brake before bends.", "Then roll through it", "Brake before the bend, then roll through it."),
    ),
    WAIT(false, "Waiting with the clutch down", "Take neutral and rest your foot.", "take neutral when you wait", "clutch",
        Line("Take neutral.", "Long wait. Rest your foot", "Long wait. Take neutral and rest your foot."),
        Line("Take neutral.", "Still waiting? Let the clutch up", "Still waiting? Take neutral and let the clutch up."),
        Line("Take neutral.", "The clutch is still down", "The clutch is still down. Neutral is easier on it."),
    ),
    GOODUP(true, "Clean changes up", null, null, "gears",
        Line("Good change.", "The engine likes that", "Good change. The engine likes that."),
        Line("Nice timing on {g}.", "A clean change up", "Nice timing on {g}."),
        Line("Clean change up.", "Good timing", "Clean change up."),
    ),
    MATCH(true, "Matching the revs going down", null, null, "gears",
        Line("Lovely.", "You matched the revs", "Lovely, you matched the revs."),
        Line("Smooth change.", "The revs were just right", "Smooth change down. The revs were just right."),
        Line("Nice.", "The revs met {g} perfectly", "Nice, the revs met {g} perfectly."),
    ),
    STEADY(true, "One steady speed", null, null, "fuel",
        Line("Keep that.", "Nice and steady", "Nice and steady. Keep that."),
        Line("Good calm foot.", "One steady speed", "Good calm foot."),
        Line("Lovely.", "One steady speed", "Lovely, one steady speed."),
    ),
    ROLL(true, "Letting the car roll", null, null, "fuel",
        Line("Let it roll.", "That’s nearly free", "Nice, let it roll. That's nearly free."),
        Line("Good.", "Rolling in gear costs you nothing", "Good, rolling in gear costs you nothing."),
        Line("That’s it.", "Let the engine slow you", "That's it, let the engine slow you."),
    ),
    GOODBRAKE(true, "Braking gently", null, null, "brakes",
        Line("Smooth braking.", "Gentle on the pedal", "Smooth braking."),
        Line("Nice and early.", "Good braking", "Nice and early on the brake."),
        Line("Gentle slow-down.", "Good braking", "That was a gentle slow-down."),
    );

    internal fun say(turn: Int, gear: Int) = lines[turn % lines.size].run { Line(act.about(gear), why.about(gear), said.about(gear)) }

    private fun String.about(gear: Int) = replace("{g}", ordinal(gear)).replace("{h}", ordinal(gear - 1))

    private fun ordinal(gear: Int) = listOf("1st", "2nd", "3rd", "4th").getOrElse(gear - 1) { "" }
}

/** Something the coach says at [tMs] about the moment at [momentMs]: [text] aloud, and on the screen [act] over [why]. */
data class Remark(val tMs: Long, val momentMs: Long, val reason: Reason, val text: String, val act: String = text, val why: String = "") {
    /** About how long it takes to say. */
    val saysMs get() = (text.count { it == ' ' } + 1) * WORD_MS

    internal constructor(tMs: Long, momentMs: Long, reason: Reason, line: Line) : this(tMs, momentMs, reason, line.said, line.act, line.why)

    private companion object { const val WORD_MS = 300L }
}
