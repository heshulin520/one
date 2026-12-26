package dev.instrument.core

import org.junit.Assert.*
import org.junit.Test

class VehicleTest {
    private val verified = VehicleCapabilities(true, true)
    private val parked = VehicleSnapshot(0.0, 0.0, "P", 1000, true)
    private fun reason(
        snapshot: VehicleSnapshot? = parked,
        demo: Boolean = false,
        display: Boolean = true,
        capabilities: VehicleCapabilities = verified,
        now: Long = 1100,
    ) = OutputGate.blockReason(demo, display, capabilities, snapshot, now)

    @Test fun demoNeverLeavesMainScreen() { assertEquals(OutputBlock.DEMO_DATA, reason(demo = true)) }
    @Test fun requiresVerifiedAdapterAndCriticalSignals() {
        assertEquals(OutputBlock.ADAPTER_UNVERIFIED, reason(capabilities = VehicleCapabilities()))
        assertEquals(OutputBlock.CRITICAL_SIGNALS_UNVERIFIED, reason(capabilities = VehicleCapabilities(true, false)))
    }
    @Test fun blocksWithoutDisplay() { assertEquals(OutputBlock.NO_PRESENTATION_DISPLAY, reason(display = false)) }
    @Test fun blocksAbsentStaleFutureAndInvalidData() {
        for (snapshot in listOf(null, parked.copy(observedAtMs = 0), parked.copy(observedAtMs = 5000),
            parked.copy(speedKmh = Double.NaN), parked.copy(rpm = null),
            parked.copy(gear = "unknown"), parked.copy(sourceVerified = false))) {
            assertEquals(OutputBlock.NO_LIVE_VEHICLE_DATA, reason(snapshot, now = 2000))
        }
    }
    @Test fun requiresParkedWithLiveZeroSpeed() {
        assertEquals(OutputBlock.PARKING_REQUIRED, reason(parked.copy(speedKmh = 1.0)))
        assertEquals(OutputBlock.PARKING_REQUIRED, reason(parked.copy(gear = "D")))
        assertNull(reason())
    }
    @Test fun freshnessBoundary() {
        assertTrue(parked.isFresh(2500))
        assertFalse(parked.isFresh(2501))
        assertFalse(parked.isFresh(999))
    }
}
