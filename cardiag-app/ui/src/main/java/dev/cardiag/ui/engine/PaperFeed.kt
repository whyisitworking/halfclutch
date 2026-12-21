package dev.cardiag.ui.engine

import kotlin.math.roundToLong

/** Where a moment stands on the moving paper. */
internal object PaperFeed {
    const val UNITS_PER_SECOND = 62f

    /**
     * Every moment has a fixed place on the paper, a whole number of pixels, and the paper moves by
     * whole pixels. So everything on it moves as one, and the lines do not shimmer. [penX] is where
     * "now" is, in drawing units.
     */
    fun x(tMs: Long, nowMs: Long, pixelsPerUnit: Float, penX: Float): Float {
        val pixelsPerMs = UNITS_PER_SECOND / 1000.0 * pixelsPerUnit
        return penX - ((nowMs * pixelsPerMs).roundToLong() - (tMs * pixelsPerMs).roundToLong()) / pixelsPerUnit
    }
}
