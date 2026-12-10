package com.andxyz.logbook.slices.txs.traits

import java.time.DateTimeException
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object LocalDateSerializer : KSerializer<LocalDate> {
  override val descriptor = PrimitiveSerialDescriptor("java.time.LocalDate", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())

  override fun deserialize(decoder: Decoder): LocalDate {
    val text = decoder.decodeString()
    return try {
      LocalDate.parse(text)
    } catch (e: DateTimeException) {
      throw SerializationException("$text is not a date such as 2027-06-01", e)
    }
  }
}

@Serializable data class OdometerData(val km: Int)

@Serializable data class ReceiptData(@SerialName("invoice_number") val invoiceNumber: String)

@Serializable data class WarrantyData(val months: Int)

@Serializable data class NextServiceData(val km: Int? = null, @Serializable(with = LocalDateSerializer::class) val date: LocalDate? = null)

@Serializable data class OilChangeData(val viscosity: String, @SerialName("filter_replaced") val filterReplaced: Boolean)

@Serializable data class TirePurchaseData(val size: String, val quantity: Int)

@Serializable
enum class TireSeason {
  @SerialName("winter") WINTER,
  @SerialName("summer") SUMMER,
  @SerialName("all_season") ALL_SEASON,
}

@Serializable data class TireChangeData(val season: TireSeason)

@Serializable data class TransmissionFluidChangeData(val spec: String)

@Serializable
data class TirePressureData(
  @SerialName("front_left_psi") val frontLeftPsi: Int,
  @SerialName("front_right_psi") val frontRightPsi: Int,
  @SerialName("rear_left_psi") val rearLeftPsi: Int,
  @SerialName("rear_right_psi") val rearRightPsi: Int,
)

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

val AllTraits: Set<TxTrait<*>> = WorkTraits + setOf(Odometer, Receipt, Warranty, NextService)
