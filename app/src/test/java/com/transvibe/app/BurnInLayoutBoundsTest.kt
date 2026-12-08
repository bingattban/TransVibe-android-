package com.transvibe.app

import com.transvibe.app.subtitles.BurnInLayoutBounds
import org.junit.Assert.*
import org.junit.Test

class BurnInLayoutBoundsTest {
    @Test fun portraitAndLandscapeReserveMargins() {
        for ((w, h) in listOf(1920 to 1080, 1080 to 1920, 320 to 240)) {
            val b = BurnInLayoutBounds.forFrame(w, h)
            assertTrue(b.widthPx <= w * 0.9)
            assertTrue(b.maxHeightPx <= h * 0.42)
            assertTrue(b.widthPx > 2 * b.paddingPx)
            assertTrue(b.maxHeightPx > 2 * b.paddingPx)
            assertTrue(b.preferredTextPx >= b.minimumTextPx)
        }
    }
    @Test fun ultraHdTextureAllocationIsBounded() {
        val b = BurnInLayoutBounds.forFrame(7680, 4320)
        assertEquals(1920, b.widthPx)
        assertEquals(720, b.maxHeightPx)
        assertTrue(b.preferredTextPx <= 80)
    }
    @Test fun tinySupportedFrameDoesNotAllocateNegativeBounds() {
        val b = BurnInLayoutBounds.forFrame(32, 32)
        assertTrue(b.widthPx > 2 * b.paddingPx)
        assertTrue(b.maxHeightPx > 2 * b.paddingPx)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnusableFrame() {
        BurnInLayoutBounds.forFrame(0, 1080)
    }
}
