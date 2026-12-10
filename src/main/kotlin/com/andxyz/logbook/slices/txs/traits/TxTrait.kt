package com.andxyz.logbook.slices.txs.traits

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.slices.txs.providers.TxProvider
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val TRAIT_STRING_MAX_LENGTH = 100

private val RequestTraitJson = Json { explicitNulls = false }

class TxTrait<D : Any>(val key: String, val serializer: KSerializer<D>) {
  override fun toString() = key
}

/** The typed view of `txs.payload`: one JSON object per trait, keyed by `TxTrait.key`. */
class TraitBag private constructor(val json: JsonObject) {
  val keys: Set<String>
    get() = json.keys

  operator fun <D : Any> get(trait: TxTrait<D>): D? = json[trait.key]?.let { AppJson.decodeFromJsonElement(trait.serializer, it) }

  operator fun contains(trait: TxTrait<*>) = trait.key in json

  fun <D : Any> with(trait: TxTrait<D>, data: D) =
    TraitBag(JsonObject(json + (trait.key to AppJson.encodeToJsonElement(trait.serializer, data))))

  override fun equals(other: Any?) = other is TraitBag && other.json == json

  override fun hashCode() = json.hashCode()

  override fun toString() = json.toString()

  companion object {
    val EMPTY = TraitBag(JsonObject(emptyMap()))

    private val byKey = AllTraits.associateBy { it.key }

    fun of(json: JsonObject) = TraitBag(json)

    /** Reads the `traits` of a request strictly, unlike [get], which reads a stored payload leniently. */
    fun readRequest(json: JsonObject, provider: TxProvider): TraitsRead {
      val errors = mutableListOf<TraitError>()
      val canonical = mutableMapOf<String, JsonElement>()
      json.forEach { (key, value) ->
        val trait = byKey[key]
        val data = if (trait != null && key in provider.traitKeys) trait.canonical(value) else null
        when {
          trait == null -> errors += TraitError(key, "trait_unknown", "$key is not a trait")
          key !in provider.traitKeys -> errors += TraitError(key, "trait_not_allowed", "${provider.key} may not write $key")
          data == null -> errors += TraitError(key, "trait_invalid", "The data of $key does not fit the trait")
          else -> canonical[key] = data
        }
      }
      return if (errors.isEmpty()) TraitsRead.Valid(TraitBag(JsonObject(canonical))) else TraitsRead.Invalid(errors)
    }

    private fun <D : Any> TxTrait<D>.canonical(value: JsonElement): JsonElement? {
      if (value !is JsonObject || value.hasLongString()) return null
      val data =
        try {
          RequestTraitJson.decodeFromJsonElement(serializer, value)
        } catch (_: SerializationException) {
          return null
        } catch (_: IllegalArgumentException) {
          return null
        }
      val encoded = RequestTraitJson.encodeToJsonElement(serializer, data)
      return encoded.takeIf { it == JsonObject(value.filterValues { v -> v != JsonNull }) }
    }

    private fun JsonElement.hasLongString(): Boolean =
      when (this) {
        is JsonObject -> values.any { it.hasLongString() }
        is JsonArray -> any { it.hasLongString() }
        is JsonPrimitive -> isString && content.codePointCount(0, content.length) > TRAIT_STRING_MAX_LENGTH
      }
  }
}

data class TraitError(val key: String, val code: String, val detail: String)

sealed interface TraitsRead {
  data class Valid(val traits: TraitBag) : TraitsRead

  data class Invalid(val errors: List<TraitError>) : TraitsRead
}
