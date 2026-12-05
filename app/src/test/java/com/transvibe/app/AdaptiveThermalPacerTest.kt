package com.transvibe.app

import com.transvibe.app.processing.AdaptiveThermalPacer
import com.transvibe.app.processing.ProcessingResourceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveThermalPacerTest {
    private fun snapshot(thermal: Int = 0, ram: Long? = 2048L, low: Boolean = false) =
        ProcessingResourceSnapshot(8, ram, low, thermal)

    @Test fun normalDeviceHasNoDelay() {
        val p = AdaptiveThermalPacer()
        repeat(5) { assertEquals(0L, p.nextDelayMillis(snapshot(2))) }
    }

    @Test fun escalationImmediateAndCoolingRequiresThreeObservations() {
        val p = AdaptiveThermalPacer()
        assertEquals(300L, p.nextDelayMillis(snapshot(3)))
        assertEquals(1000L, p.nextDelayMillis(snapshot(4)))
        repeat(2) { assertEquals(1000L, p.nextDelayMillis(snapshot())) }
        assertEquals(0L, p.nextDelayMillis(snapshot()))
    }

    @Test fun memoryPressureAndThermalPriority() {
        val p = AdaptiveThermalPacer()
        assertEquals(150L, p.nextDelayMillis(snapshot(ram = 400)))
        assertEquals(300L, p.nextDelayMillis(snapshot(3, low = true)))
        assertEquals(1000L, p.nextDelayMillis(snapshot(6)))
    }

    @Test fun renewedHeatResetsCoolingAndJobsAreIndependent() {
        val p = AdaptiveThermalPacer()
        p.nextDelayMillis(snapshot(4))
        p.nextDelayMillis(snapshot())
        p.nextDelayMillis(snapshot(4))
        repeat(2) { assertEquals(1000L, p.nextDelayMillis(snapshot())) }
        assertEquals(0L, AdaptiveThermalPacer().nextDelayMillis(snapshot(ram = null)))
        assertEquals(0L, p.nextDelayMillis(snapshot()))
    }
}
