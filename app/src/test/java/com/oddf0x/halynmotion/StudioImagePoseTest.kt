package com.oddf0x.halynmotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class StudioImagePoseTest {
    @Test fun portraitAndLandscapeImagesKeepTheirOwnAspectRatio() {
        for (ratio in listOf(.35f, 1f, 3f)) {
            val box = ImagePose().layout(1080f, 2340f, ratio)
            assertEquals(ratio, box.width / box.height, .001f)
        }
    }

    @Test fun phoneAndScaledPreviewUseTheSameNormalizedPositionsAndSizes() {
        val pose = ImagePose(x = .34f, y = .78f, zoom = 1.3f, angle = 30f)
        val phone = pose.layout(1080f, 2340f, 1.8f)
        val preview = pose.layout(360f, 780f, 1.8f)
        assertEquals(phone.x, preview.x * 3f, .01f)
        assertEquals(phone.y, preview.y * 3f, .01f)
        assertEquals(phone.width, preview.width * 3f, .01f)
        assertEquals(phone.angle, preview.angle, .01f)
    }

    @Test fun rotationChangesTheHitBoxAndControlsStayBounded() {
        val box = ImagePose(angle = 90f).layout(100f, 300f, 3f)
        assertTrue(box.hit(50f, 155f, 0f))
        assertFalse(box.hit(67f, 140f, 0f))
        val safe = ImagePose(x = -5f, zoom = 99f, angle = 530f, opacity = -1f).safe()
        assertEquals(.02f, safe.x, .0001f)
        assertEquals(3f, safe.zoom, .0001f)
        assertEquals(170f, safe.angle, .0001f)
        assertEquals(0f, safe.opacity, .0001f)
    }
}
