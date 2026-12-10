package com.andxyz.logbook.slices.txs.traits

import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.providers.TxProviders
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class TraitsTest {
  private val snakeCase = Regex("^[a-z0-9]+(_[a-z0-9]+)*$")

  private fun read(json: String, provider: TxProviders.() -> TxProvider = { Manual }) =
    TraitBag.parseRequest(Json.parseToJsonElement(json).jsonObject, TxProviders.provider())

  private fun errors(json: String) = assertIs<TraitParseResult.Invalid>(read(json)).errors.map { it.key to it.code }

  private fun SerialDescriptor.names(): List<String> =
    when (kind) {
      SerialKind.ENUM -> (0 until elementsCount).map(::getElementName)
      else -> (0 until elementsCount).map(::getElementName) + elementDescriptors.flatMap { it.names() }
    }

  @Test
  fun `every trait key, field name and enum value is snake_case`() {
    AllTraits.forEach { trait ->
      assertTrue(snakeCase.matches(trait.key), trait.key)
      trait.serializer.descriptor.names().forEach { assertTrue(snakeCase.matches(it), "${trait.key}: $it") }
    }
  }

  @Test
  fun `manual may write every trait`() {
    assertEquals(AllTraits.map { it.key }.toSet(), TxProviders.Manual.traitKeys)
  }

  @Test
  fun `a valid request reads into typed traits`() {
    val read =
      read(
        """
        {
          "oil_change": { "viscosity": "0W-20", "filter_replaced": true },
          "engine_air_filter": {},
          "next_service": { "km": 93000, "date": "2027-06-01" },
          "tire_change": { "season": "all_season" },
          "tire_pressure": { "front_left_psi": 35, "front_right_psi": 35, "rear_left_psi": 33, "rear_right_psi": 33 },
          "receipt": { "invoice_number": "ML-44812" }
        }
        """,
      )
    val traits = assertIs<TraitParseResult.Valid>(read).traits
    assertEquals(OilChangeData("0W-20", filterReplaced = true), traits[OilChange])
    assertEquals(NextServiceData(93_000, LocalDate.of(2027, 6, 1)), traits[NextService])
    assertEquals(TireSeason.ALL_SEASON, traits[TireChange]?.season)
    assertEquals(33, traits[TirePressure]?.rearLeftPsi)
    assertTrue(EngineAirFilter in traits)
  }

  @Test
  fun `an optional field can be left out or sent as null, and null is not stored`() {
    val traits = assertIs<TraitParseResult.Valid>(read("""{ "next_service": { "km": 93000, "date": null } }""")).traits
    assertEquals("""{"next_service":{"km":93000}}""", traits.toString())
  }

  @Test
  fun `an unknown trait key is trait_unknown`() {
    assertEquals(listOf("fuel" to "trait_unknown"), errors("""{ "fuel": { "litres": 40 } }"""))
  }

  @Test
  fun `a trait outside the provider's set is trait_not_allowed`() {
    val read = read("""{ "tire_purchase": { "size": "235/60R17", "quantity": 4 } }""") { MrLube }
    assertEquals(listOf("tire_purchase" to "trait_not_allowed"), assertIs<TraitParseResult.Invalid>(read).errors.map { it.key to it.code })
  }

  @Test
  fun `data that does not fit the trait is trait_invalid`() {
    listOf(
        """{ "odometer": { "km": 85000, "miles": 52816 } }""",
        """{ "odometer": {} }""",
        """{ "odometer": { "km": "85000" } }""",
        """{ "odometer": { "km": 85000.5 } }""",
        """{ "odometer": 85000 }""",
        """{ "odometer": null }""",
        """{ "oil_change": { "viscosity": "0W-20", "filter_replaced": "true" } }""",
        """{ "oil_change": { "spec": "0W-20", "filter_replaced": true } }""",
        """{ "engine_air_filter": { "brand": "Fram" } }""",
        """{ "tire_change": { "season": "Winter" } }""",
        """{ "next_service": { "date": "2027-02-30" } }""",
        """{ "next_service": { "date": "June 1" } }""",
        """{ "receipt": { "invoice_number": "${"A".repeat(101)}" } }""",
      )
      .forEach { json -> assertEquals(listOf(json.substringAfter('"').substringBefore('"') to "trait_invalid"), errors(json), json) }
  }

  @Test
  fun `a string of exactly 100 characters fits`() {
    assertIs<TraitParseResult.Valid>(read("""{ "receipt": { "invoice_number": "${"A".repeat(100)}" } }"""))
  }

  @Test
  fun `every bad key gets its own error`() {
    val errors = errors("""{ "fuel": {}, "odometer": { "km": "x" }, "warranty": { "months": 24 } }""")
    assertEquals(listOf("fuel" to "trait_unknown", "odometer" to "trait_invalid"), errors)
  }

  @Test
  fun `a stored payload still reads leniently`() {
    val stored = TraitBag.of(Json.parseToJsonElement("""{ "odometer": { "km": 85000, "source": "obd" } }""").jsonObject)
    assertEquals(OdometerData(85_000), stored[Odometer])
  }
}
