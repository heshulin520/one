package dev.instrument.assistant.vehicle

import dev.instrument.core.VehicleCapabilities
import dev.instrument.core.VehicleSnapshot

interface VehicleAdapter {
    val name: String
    val capabilities: VehicleCapabilities
    fun snapshot(): VehicleSnapshot?
    fun close()
}

class UnavailableVehicleAdapter : VehicleAdapter {
    override val name = "23款03 / OS N：尚未进行实车适配"
    override val capabilities = VehicleCapabilities()
    override fun snapshot(): VehicleSnapshot? = null
    override fun close() = Unit
}
