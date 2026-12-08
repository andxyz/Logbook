package com.andxyz.logbook.slices.txs.traits

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

@Serializable data class OdometerData(val km: Int)

@Serializable data class ReceiptData(val invoiceNo: String)

@Serializable data class WarrantyData(val months: Int)

@Serializable data class NextServiceData(val km: Int? = null, val date: String? = null)

@Serializable data class OilChangeData(val spec: String, val filterReplaced: Boolean)

@Serializable data class TirePurchaseData(val size: String, val quantity: Int)

@Serializable data class TireChangeData(val season: String)

@Serializable data class TransmissionFluidChangeData(val spec: String)

@Serializable data class TirePressureData(val fl: Int, val fr: Int, val rl: Int, val rr: Int)

val Odometer = TxTrait("odometer", OdometerData.serializer())
val Receipt = TxTrait("receipt", ReceiptData.serializer())
val Warranty = TxTrait("warranty", WarrantyData.serializer())
val NextService = TxTrait("next_service", NextServiceData.serializer())
val OilChange = TxTrait("oil_change", OilChangeData.serializer())
val EngineAirFilter = TxTrait("engine_air_filter", Unit.serializer())
val CabinAirFilter = TxTrait("cabin_air_filter", Unit.serializer())
val TirePurchase = TxTrait("tire_purchase", TirePurchaseData.serializer())
val TireChange = TxTrait("tire_change", TireChangeData.serializer())
val TransmissionFluidChange = TxTrait("transmission_fluid_change", TransmissionFluidChangeData.serializer())
val TirePressure = TxTrait("tire_pressure", TirePressureData.serializer())

val WorkTraits: Set<TxTrait<*>> =
  setOf(
    OilChange,
    EngineAirFilter,
    CabinAirFilter,
    TirePurchase,
    TireChange,
    TransmissionFluidChange,
    TirePressure,
  )
