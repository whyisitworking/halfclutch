package dev.cardiag.coach

/**
 * The numbers the [Trees] ask about: the 11.5 s around a moment, summed up in the way they were taught. The order and
 * the arithmetic are those of poc/coach (live.py's `cuts`, tune.py's `rich`).
 */
internal object Features {
    const val COUNT = 364
    /** Rows of the window before the moment, and from it on. */
    private const val BEFORE = 100
    const val AFTER = 15
    private const val N = BEFORE + AFTER
    private val SLICES = listOf(0 to 50, 50 to 80, 80 to 95, 95 to 100, 100 to N)
    private const val FINE_FROM = 70
    private const val FINE = 5

    fun of(d: Ticks, at: Int, kind: Happening): FloatArray {
        fun row(i: Int) = (at - BEFORE + i).coerceAtLeast(0)
        fun line(value: (Int) -> Double) = DoubleArray(N) { value(row(it)) }
        val speed = line { d.speed[it] / 40 }
        val rpm = line { d.rpm[it] / 1500 }
        val pedal = line { d.pedal[it] / 40 }
        val clutch = line { if (d.clutch[it]) 1.0 else 0.0 }
        val brake = line { if (d.brake[it]) 1.0 else 0.0 }
        val lines = listOf(
            speed, rpm, pedal, clutch, brake, line { d.accel[it] / 2 }, line { d.bump[it] / 3 }, line { d.turn[it] / 3 },
            line { (d.rpm[it] / d.speed[it].coerceAtLeast(4.0) / 60).coerceIn(0.0, 3.0) },
        )
        val out = FloatArray(COUNT)
        var n = 0
        fun put(x: Double) { out[n++] = x.toFloat() }

        for ((from, to) in SLICES) {
            for (l in lines) put(l.mean(from, to))
            for (l in lines) put((from until to).minOf { l[it] })
            for (l in lines) put((from until to).maxOf { l[it] })
            for (l in lines) put(l[to - 1])
        }
        for (k in Happening.entries) put(if (k == kind) 1.0 else 0.0)
        val fine = lines.map { l -> (FINE_FROM until N step FINE).map { l.mean(it, it + FINE) } }
        for (f in fine) f.forEach(::put)
        for (f in fine) f.zipWithNext { a, b -> put(b - a) }
        // how long ago each pedal was last so
        fun since(l: DoubleArray, so: (Double) -> Boolean) = put(l.indexOfLast(so).let { if (it < 0) N else N - 1 - it }.toDouble())
        since(pedal) { it > .12 }
        since(pedal) { it > .6 }
        since(clutch) { it > .5 }
        since(clutch) { it < .5 }
        since(brake) { it > .5 }
        since(brake) { it < .5 }
        for (last in listOf(15, 40, 80)) for (over in listOf(.12, .6, 1.0)) put((N - last until N).count { pedal[it] > over }.toDouble() / last)
        put((N - 30 until N).minOf { if (clutch[it] > .5) 9.0 else rpm[it] })
        val top = (N - 80 until N).maxOf { speed[it] }
        put(top - speed[N - 80])
        put(top - speed[N - 1])
        put(clutch.mean(N - 80, N))
        put(brake.mean(N - 80, N))
        check(n == COUNT)
        return out
    }

    private fun DoubleArray.mean(from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += this[i]
        return sum / (to - from)
    }
}
