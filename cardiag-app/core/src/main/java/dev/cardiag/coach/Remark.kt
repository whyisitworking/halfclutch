package dev.cardiag.coach

/** A kind of moment the arithmetic finds, whether good or bad. In the order the [Trees] were taught. */
internal enum class Happening { UP, DOWN, PULL, PRESS, BRAKE, HELD, STEADY, ROLL }

/**
 * What the coach may speak about (D65, D66). [title] and [tip] stand on a drive's page, and [next] ends its headline; a [good] one has neither.
 * [lesson] is the lesson that practises it. {g} in the [words] is the gear, {h} the one below it.
 */
enum class Reason(val good: Boolean, val title: String, val tip: String?, val next: String?, val lesson: String, internal val words: List<String>) {
    EARLY(false, "Changing up too early", "Hold the lower gear a little longer.", "hold each gear a little longer", "gears", listOf("Bit early for {g}. Hold {h} a little longer.", "{g} came too soon. Stay in {h} a bit longer.", "You changed up early. Let {h} pull a little more.")),
    GEAR(false, "Too high a gear at low speed", "Change down before you press.", "change down sooner at low speed", "gears", listOf("You're in {g}. Take {h}.", "{g} is too high here. Take {h}.", "The engine's struggling in {g}. Change down to {h}.")),
    STRUGGLE(false, "Pressing hard at low revs", "Let the revs build, then press.", "let the revs build before you press", "throttle", listOf("The engine struggled there. Press more gently.", "That was too much accelerator for such low revs. Ease in.", "The engine was too slow for that. Let the revs build, then press.")),
    PULLBRAKE(false, "Speeding up, then braking", "Ease off sooner.", "ease off sooner", "brakes", listOf("You sped up, then braked. Ease off sooner.", "That speed went straight into the brakes. Ease off earlier.", "Hard on the accelerator, then the brake. Look further ahead.")),
    UPBRAKE(false, "Changing up, then braking", "Look ahead before you change up.", "look ahead before you change up", "gears", listOf("You changed up, then braked. Look further ahead.", "You changed up just before braking. Stay in the lower gear.", "Up a gear, then the brake. Look ahead before you change up.")),
    BEND(false, "Braking in a bend", "Slow down before it.", "slow down before the bend", "brakes", listOf("You braked in the bend. Slow down before it.", "That was braking in the bend. Brake earlier, while you're straight.", "Brake before the bend, then roll through it.")),
    WAIT(false, "Waiting with the clutch down", "Take neutral and rest your foot.", "take neutral when you wait", "clutch", listOf("Long wait. Take neutral and rest your foot.", "Still waiting? Take neutral and let the clutch up.", "The clutch is still down. Neutral is easier on it.")),
    GOODUP(true, "Clean changes up", null, null, "gears", listOf("Good change. The engine likes that.", "Nice timing on {g}.", "Clean change up.")),
    MATCH(true, "Matching the revs going down", null, null, "gears", listOf("Lovely, you matched the revs.", "Smooth change down. The revs were just right.", "Nice, the revs met {g} perfectly.")),
    STEADY(true, "One steady speed", null, null, "fuel", listOf("Nice and steady. Keep that.", "Good calm foot.", "Lovely, one steady speed.")),
    ROLL(true, "Letting the car roll", null, null, "fuel", listOf("Nice, let it roll. That's nearly free.", "Good, rolling in gear costs you nothing.", "That's it, let the engine slow you.")),
    GOODBRAKE(true, "Braking gently", null, null, "brakes", listOf("Smooth braking.", "Nice and early on the brake.", "That was a gentle slow-down."));

    internal fun say(turn: Int, gear: Int) = words[turn % words.size].replace("{g}", ordinal(gear)).replace("{h}", ordinal(gear - 1))

    private fun ordinal(gear: Int) = listOf("1st", "2nd", "3rd", "4th").getOrElse(gear - 1) { "" }
}

/** Something the coach says at [tMs] about the moment at [momentMs]. */
data class Remark(val tMs: Long, val momentMs: Long, val reason: Reason, val text: String)
