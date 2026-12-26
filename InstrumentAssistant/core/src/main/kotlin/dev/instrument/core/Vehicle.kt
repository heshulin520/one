package dev.instrument.core

data class VehicleSnapshot(
    val speedKmh: Double?,
    val rpm: Double?,
    val gear: String?,
    val observedAtMs: Long,
    val sourceVerified: Boolean,
) {
    fun isFresh(nowMs: Long): Boolean = nowMs - observedAtMs in 0L..1500L
    fun isValid(nowMs: Long): Boolean =
        sourceVerified && isFresh(nowMs) &&
            speedKmh != null && speedKmh.isFinite() && speedKmh in 0.0..400.0 &&
            rpm != null && rpm.isFinite() && rpm in 0.0..15_000.0 &&
            gear in setOf("P", "R", "N", "D", "S", "M")
}

data class VehicleCapabilities(
    val verifiedForFirmware: Boolean = false,
    val preservesCriticalSignals: Boolean = false,
)

enum class OutputBlock {
    DEMO_DATA, NO_PRESENTATION_DISPLAY, ADAPTER_UNVERIFIED,
    CRITICAL_SIGNALS_UNVERIFIED, NO_LIVE_VEHICLE_DATA, PARKING_REQUIRED,
}

object OutputGate {
    fun blockReason(
        demo: Boolean,
        hasDisplay: Boolean,
        capabilities: VehicleCapabilities,
        snapshot: VehicleSnapshot?,
        nowMs: Long,
    ): OutputBlock? = when {
        demo -> OutputBlock.DEMO_DATA
        !hasDisplay -> OutputBlock.NO_PRESENTATION_DISPLAY
        !capabilities.verifiedForFirmware -> OutputBlock.ADAPTER_UNVERIFIED
        !capabilities.preservesCriticalSignals -> OutputBlock.CRITICAL_SIGNALS_UNVERIFIED
        snapshot?.isValid(nowMs) != true -> OutputBlock.NO_LIVE_VEHICLE_DATA
        snapshot.speedKmh != 0.0 || snapshot.gear != "P" -> OutputBlock.PARKING_REQUIRED
        else -> null
    }
}
