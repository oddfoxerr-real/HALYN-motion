package com.oddf0x.halynmotion

import kotlin.math.roundToInt

/** Coordinates of the physical screen inside Android's possibly oversized wallpaper buffer. */
internal object WallpaperViewport {
    data class Bounds(val left: Int, val top: Int, val width: Int, val height: Int)

    fun resolve(
        surfaceWidth: Int, surfaceHeight: Int, displayWidth: Int, displayHeight: Int,
        pixelOffsetX: Int?, pixelOffsetY: Int?, normalizedX: Float, normalizedY: Float
    ): Bounds {
        val sw = surfaceWidth.coerceAtLeast(1)
        val sh = surfaceHeight.coerceAtLeast(1)
        val width = displayWidth.coerceIn(1, sw)
        val height = displayHeight.coerceIn(1, sh)
        return Bounds(origin(sw - width, pixelOffsetX, normalizedX),
            origin(sh - height, pixelOffsetY, normalizedY), width, height)
    }

    private fun origin(spare: Int, pixelOffset: Int?, normalized: Float): Int {
        // Android sends the wallpaper translation; the viewport starts at its inverse.
        if (pixelOffset != null && pixelOffset in -spare..0) return -pixelOffset
        val fraction = if (normalized.isFinite()) normalized.coerceIn(0f, 1f) else .5f
        return (spare * fraction).roundToInt()
    }
}
