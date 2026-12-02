package com.oddf0x.halynmotion

import org.junit.Assert.assertEquals
import org.junit.Test

class StudioScenePolicyTest {
    @Test fun curatedScenesDoNotFallBackToPhoto() {
        assertEquals(MinimalArchitectureRenderer.SCENE_INDEX, StudioScenePolicy.idAt(1))
        assertEquals(FluidMotionRenderer.FIRST, StudioScenePolicy.idAt(2))
        assertEquals(StarWindowRenderer.SCENE_INDEX, StudioScenePolicy.idAt(3))
        assertEquals(StarWindowRenderer.SCENE_INDEX,
            StudioScenePolicy.sanitize(StarWindowRenderer.SCENE_INDEX))
        assertEquals(PhotoWallpaperStore.SCENE_INDEX, StudioScenePolicy.sanitize(-5))
    }
}
