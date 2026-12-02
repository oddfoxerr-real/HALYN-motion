package com.oddf0x.halynmotion

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperViewportTest {
    @Test fun preferredPixelTranslationsKeepDockInsidePhoneScreen() {
        assertEquals(WallpaperViewport.Bounds(320, 40, 1080, 2340),
            WallpaperViewport.resolve(2160, 2480, 1080, 2340, -320, -40, 1f, 1f))
    }

    @Test fun oversizedBufferAndUnknownOffsetsUseBoundedFraction() {
        assertEquals(WallpaperViewport.Bounds(540, 140, 1080, 2340),
            WallpaperViewport.resolve(2160, 2480, 1080, 2340, -5000, null, Float.NaN, 2f))
    }

    @Test fun smallSurfaceCannotHaveViewportOutsideItsBounds() {
        assertEquals(WallpaperViewport.Bounds(0, 0, 1080, 2340),
            WallpaperViewport.resolve(1080, 2340, 1440, 2600, 0, 0, 1f, 1f))
    }

    @Test fun aVeryWideBufferCanPlaceDockAtFirstOrLastLauncherPage() {
        val first = WallpaperViewport.resolve(4320, 2340, 1080, 2340, 0, 0, 0f, 0f)
        val last = WallpaperViewport.resolve(4320, 2340, 1080, 2340, -3240, 0, 1f, 0f)
        assertEquals(0, first.left)
        assertEquals(4320, last.left + last.width)
        assertEquals(first.width, last.width)
    }
}
