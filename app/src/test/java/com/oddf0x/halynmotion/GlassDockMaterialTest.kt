package com.oddf0x.halynmotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassDockMaterialTest {
    @Test fun newDefaultRaisesDockAndRemainsAdjustable() {
        assertEquals(6, GlassDock.DEFAULT_GAP)
        assertEquals(20.48f, GlassDock.gapPixels(2048f, GlassDock.DEFAULT_GAP) -
            GlassDock.gapPixels(2048f, 5), 0.01f)
        assertEquals(40.96f, GlassDock.gapPixels(2048f, 0), 0.01f)
        assertEquals(245.76f, GlassDock.gapPixels(2048f, 90), 0.01f)
    }

    @Test fun surfaceAppearanceHasUsableDefaults() {
        val material = GlassDock.Material()
        assertEquals(0xff, material.tint ushr 24)
        assertTrue(material.tintAmount in 0..100)
        assertTrue(material.gloss in 0..100)
        assertTrue(material.frost in 0..100)
    }
}
