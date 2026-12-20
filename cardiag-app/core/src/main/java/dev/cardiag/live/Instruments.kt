package dev.cardiag.live

/** Everything the engine and the recorder are drawn from, whether it happens now or is a past drive. */
interface Instruments {
    val redLineRpm: Float
    val strip: RecorderStrip
    val history: LineHistory

    /** Everything for one drawn frame. */
    fun snapshot(): LiveSnapshot

    /** The flags on the paper: the user's marks, and what the app noticed by itself. */
    fun flags(): List<Flag>
}
