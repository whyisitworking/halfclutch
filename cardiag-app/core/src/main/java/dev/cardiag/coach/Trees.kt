package dev.cardiag.coach

import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.exp

/**
 * The taught part of the coach (D65): many small trees that vote on whether a moment is a mistake, done well or nothing
 * to speak of. Written by poc/coach/live.py. Each step asks whether one number of [Features] is at most a limit; yes is
 * the next step in line, no is at [no].
 */
internal class Trees private constructor(private val feature: ShortArray, private val value: FloatArray, private val no: IntArray, private val models: List<IntArray>) {

    /** The chances of a mistake, of something done well, and of neither; they add up to 1. */
    fun judge(x: FloatArray): DoubleArray {
        val all = DoubleArray(3)
        for (roots in models) {
            val sums = DoubleArray(3)
            for ((i, root) in roots.withIndex()) {
                var at = root
                while (feature[at] >= 0) at = if (x[feature[at].toInt()] <= value[at]) at + 1 else no[at]
                sums[i % 3] += value[at].toDouble()
            }
            val most = sums.max()
            val parts = DoubleArray(3) { exp(sums[it] - most) }
            val total = parts.sum()
            for (k in 0..2) all[k] += parts[k] / total / models.size
        }
        return all
    }

    companion object {
        private const val MAGIC = 0x43545231 // CTR1

        fun load(): Trees = read(checkNotNull(Trees::class.java.getResourceAsStream("/coach-trees.bin.gz")) { "the coach's trees are missing" })

        fun read(from: InputStream): Trees = DataInputStream(GZIPInputStream(from).buffered()).use { file ->
            require(file.readInt() == MAGIC) { "not the coach's trees" }
            val numbers = file.readUnsignedShort()
            require(numbers == Features.COUNT) { "the trees ask about $numbers numbers, the app works out ${Features.COUNT}" }
            var feature = ShortArray(1 shl 16)
            var value = FloatArray(feature.size)
            var no = IntArray(feature.size)
            var count = 0
            fun step(): Int {
                if (count == feature.size) { feature = feature.copyOf(count * 2); value = value.copyOf(count * 2); no = no.copyOf(count * 2) }
                val at = count++
                feature[at] = file.readShort()
                value[at] = file.readFloat()
                require(feature[at] in -1 until numbers)
                if (feature[at] >= 0) { step(); no[at] = step() }
                return at
            }
            val models = List(file.readUnsignedShort()) { IntArray(file.readUnsignedShort()) { step() } }
            Trees(feature.copyOf(count), value.copyOf(count), no.copyOf(count), models)
        }
    }
}
