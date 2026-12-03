package com.andxyz.logbook.txs.traits

import com.andxyz.logbook.plugins.AppJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject

class TxTrait<D : Any>(val key: String, val serializer: KSerializer<D>) {
    override fun toString() = key
}

/** The typed view of `txs.payload`: one JSON object per trait, keyed by `TxTrait.key`. */
class TraitBag private constructor(val json: JsonObject) {
    val keys: Set<String> get() = json.keys

    operator fun <D : Any> get(trait: TxTrait<D>): D? = json[trait.key]?.let { AppJson.decodeFromJsonElement(trait.serializer, it) }

    operator fun contains(trait: TxTrait<*>) = trait.key in json

    fun <D : Any> with(trait: TxTrait<D>, data: D) = TraitBag(JsonObject(json + (trait.key to AppJson.encodeToJsonElement(trait.serializer, data))))

    override fun equals(other: Any?) = other is TraitBag && other.json == json
    override fun hashCode() = json.hashCode()
    override fun toString() = json.toString()

    companion object {
        val EMPTY = TraitBag(JsonObject(emptyMap()))

        fun of(json: JsonObject) = TraitBag(json)
    }
}
