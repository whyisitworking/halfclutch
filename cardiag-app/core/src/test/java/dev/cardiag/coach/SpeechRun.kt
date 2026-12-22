package dev.cardiag.coach

/** Cruising at 50 km/h, steady, nothing pressed. */
internal fun cruise(t: Long) = Moment(
    tMs = t, rpm = 2_000f, kmh = 50f, effort = 0.3f, pedal = 20f, coolant = 85f,
    clutch = false, brake = false, turning = false, jolt = 0f,
)

internal fun stand(t: Long) = cruise(t).copy(kmh = 0f, rpm = 800f, pedal = 0f, effort = 0.1f)

/** A gate for one drive of [rules], spoken to by [policy]. */
internal fun gate(policy: SpeechPolicy, rules: List<Rule> = RuleBook.load().rules) = SpeechGate().also { it.begin(rules, policy) }

/** Feeds moments every 100 ms from `fromMs` to `toMs` through [s], and keeps what was said, marking each as spoken. [silent] mutes it throughout. */
internal class SpeechRun(val s: SpeechGate) {
    var silent = false
    val recent = Recent()
    val said = mutableListOf<Pair<Utterance, Long>>()
    fun play(fromMs: Long, toMs: Long, listening: Boolean = false, shape: (Long) -> Moment) {
        var t = fromMs
        while (t < toMs) {
            val m = shape(t)
            recent.add(m)
            s.muted = silent || listening
            s.next(m, recent)?.let { s.spoken(it, t); said += it to t }
            t += 100
        }
    }
}
