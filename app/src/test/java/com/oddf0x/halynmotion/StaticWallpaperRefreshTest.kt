package com.oddf0x.halynmotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StaticWallpaperRefreshTest {
    @Test fun composedClockDoesNotTickWhenClockIsOff() {
        assertNull(StaticWallpaperRefresh.intervalMillis(0, listOf("clock")))
        assertEquals(60_000L, StaticWallpaperRefresh.intervalMillis(0, listOf("clock", "date")))
    }

    @Test fun clockTakesPriorityOverMinuteWidgetsRegardlessOfOrder() {
        for (items in listOf(listOf("date", "clock", "battery"), listOf("clock", "weekday"))) {
            assertEquals(1_000L, StaticWallpaperRefresh.intervalMillis(6, items))
        }
    }

    @Test fun dateWeekdayAndBatteryRefreshWithoutALegacyClock() {
        for (kind in listOf("date", "weekday", "battery")) {
            assertEquals(60_000L, StaticWallpaperRefresh.intervalMillis(0, listOf(kind)))
        }
    }

    @Test fun staticCompositionDoesNotWakeForAnInvisibleLegacyClock() {
        assertNull(StaticWallpaperRefresh.intervalMillis(6, listOf("text", "divider")))
        assertNull(StaticWallpaperRefresh.intervalMillis(6, emptyList()))
    }

    @Test fun disabledComposerRetainsLegacyClockBehavior() {
        assertNull(StaticWallpaperRefresh.intervalMillis(0, null))
        assertEquals(1_000L, StaticWallpaperRefresh.intervalMillis(6, null))
    }

    @Test fun switchingCompositionRecomputesCadence() {
        assertEquals(60_000L, StaticWallpaperRefresh.intervalMillis(0, listOf("date")))
        assertEquals(1_000L, StaticWallpaperRefresh.intervalMillis(6, listOf("date", "clock")))
        assertNull(StaticWallpaperRefresh.intervalMillis(0, listOf("text")))
    }

    @Test fun ticksAlignToTheNextWallClockBoundary() {
        assertEquals(755L, StaticWallpaperRefresh.delayMillis(12_345_250L, 1_000L))
        assertEquals(14_755L, StaticWallpaperRefresh.delayMillis(12_345_250L, 60_000L))
        assertEquals(1_005L, StaticWallpaperRefresh.delayMillis(12_345_000L, 1_000L))
    }

    @Test fun nearBoundaryTicksHaveAMinimumDelay() {
        assertEquals(21L, StaticWallpaperRefresh.delayMillis(999L, 1_000L))
        assertEquals(21L, StaticWallpaperRefresh.delayMillis(59_999L, 60_000L))
    }
}
