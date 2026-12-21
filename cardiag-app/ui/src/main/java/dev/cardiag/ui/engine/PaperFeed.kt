package dev.cardiag.ui.engine

import kotlin.math.roundToLong

/** Where a moment stands on the moving paper. */
internal object PaperFeed {
    const val UNITS_PER_SECOND = 62f
    /** Slower in the small window, so that it shows about 30 seconds, as drawn. */
    const val COMPACT_UNITS_PER_SECOND = 10f

    /**
     * Every moment has a fixed place on the paper, a whole number of pixels, and the paper moves by
     * whole pixels. So everything on it moves as one, and the lines do not shimmer. [penX] is where
     * "now" is, in drawing units.
     */
    fun x(tMs: Long, nowMs: Long, pixelsPerUnit: Float, penX: Float, unitsPerSecond: Float = UNITS_PER_SECOND): Float {
        val pixelsPerMs = unitsPerSecond / 1000.0 * pixelsPerUnit
        return penX - ((nowMs * pixelsPerMs).roundToLong() - (tMs * pixelsPerMs).roundToLong()) / pixelsPerUnit
    }
}
