package dev.cardiag.app

import android.app.Activity
import androidx.core.content.ContextCompat

/** A screen mode: its size in pixels and how often it draws. */
internal data class ScreenMode(val id: Int, val width: Int, val height: Int, val perSecond: Float)

/** The fastest mode as large as [now]; [now] itself when none is faster. */
internal fun fastest(now: ScreenMode, all: List<ScreenMode>): ScreenMode =
    all.filter { it.width == now.width && it.height == now.height && it.perSecond > now.perSecond }.maxByOrNull { it.perSecond } ?: now

/**
 * Asks for the fastest screen the phone has, for as long as this window is in front (D37); the drawing's own wish for its
 * speed is only a hint. Not [wanted] in the small window, where the screen is another app's.
 */
internal fun Activity.keepScreenFast(wanted: Boolean) {
    val display = ContextCompat.getDisplayOrDefault(this)
    fun of(m: android.view.Display.Mode) = ScreenMode(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
    val id = if (wanted) fastest(of(display.mode), display.supportedModes.map(::of)).id else 0 // 0: no wish
    window.attributes = window.attributes.apply { preferredDisplayModeId = id }
}
