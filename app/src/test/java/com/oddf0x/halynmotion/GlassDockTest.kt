package com.oddf0x.halynmotion

import android.app.WallpaperManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassDockTest {
    @Test fun onlyExplicitHomeCanRender() {
        val home = WallpaperManager.FLAG_SYSTEM
        val lock = WallpaperManager.FLAG_LOCK
        assertTrue(GlassDock.allowed(34, home, locked = false, awake = true))
        assertTrue(GlassDock.allowed(36, home, locked = false, awake = true))
        for (flags in listOf(0, lock, home or lock, -1))
            assertFalse(GlassDock.allowed(35, flags, locked = false, awake = true))
    }

    @Test fun oldLockedAndAsleepStayHidden() {
        val home = WallpaperManager.FLAG_SYSTEM
        assertFalse(GlassDock.allowed(33, home, locked = false, awake = true))
        assertFalse(GlassDock.allowed(35, home, locked = true, awake = true))
        assertFalse(GlassDock.allowed(35, home, locked = false, awake = false))
    }
}
