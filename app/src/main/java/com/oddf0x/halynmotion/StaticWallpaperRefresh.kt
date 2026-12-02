package com.oddf0x.halynmotion

/** Cadence for the overlays actually drawn on a still photo (gyro disabled). */
internal object StaticWallpaperRefresh {
    // null means the widget composer is disabled; an empty list means it is
    // enabled with no widgets, so the legacy clock is not drawn.
    fun intervalMillis(legacyClockStyle: Int, widgetKinds: List<String>?): Long? = when {
        widgetKinds == null -> if (legacyClockStyle == 0) null else 1_000L
        legacyClockStyle != 0 && "clock" in widgetKinds -> 1_000L
        widgetKinds.any { it == "date" || it == "weekday" || it == "battery" } -> 60_000L
        else -> null
    }

    fun delayMillis(nowMillis: Long, intervalMillis: Long): Long =
        (intervalMillis - Math.floorMod(nowMillis, intervalMillis)).coerceAtLeast(16L) + 5L
}
