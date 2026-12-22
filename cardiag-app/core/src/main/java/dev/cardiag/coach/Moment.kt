package dev.cardiag.coach

/**
 * What the car and the phone said at one engine-speed message. Null means not known: never heard,
 * too old, or the car is not yet known to be the one in the profile. [effort] is 0..1. [jolt] is
 * in m/s², without gravity, and [turnRate] in rad/s, either way round.
 */
data class Moment(
    val tMs: Long,
    val rpm: Float?,
    val kmh: Float?,
    val effort: Float?,
    val pedal: Float?,
    val coolant: Float?,
    val clutch: Boolean?,
    val brake: Boolean?,
    val turning: Boolean?,
    val jolt: Float?,
    val turnRate: Float? = null,
)
