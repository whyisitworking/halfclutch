package dev.cardiag.live

/** Everything the engine and its speed line are drawn from, whether it happens now or is a past drive. */
interface Instruments {
    val redLineRpm: Float
    /** The cylinders, numbered from 1, in the order they fire; the engine is drawn and moved from it. */
    val firingOrder: List<Int>
    val history: LineHistory

    /** Everything for one drawn frame. */
    fun snapshot(): LiveSnapshot

    /** The flags on the paper: the user's marks, and what the app noticed by itself. */
    fun flags(): List<Flag>
}
