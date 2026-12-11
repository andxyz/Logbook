package com.andxyz.logbook.slices.txs.providers

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.slices.txs.traits.AllTraits
import com.andxyz.logbook.slices.txs.traits.CabinAirFilter
import com.andxyz.logbook.slices.txs.traits.EngineAirFilter
import com.andxyz.logbook.slices.txs.traits.NextService
import com.andxyz.logbook.slices.txs.traits.Odometer
import com.andxyz.logbook.slices.txs.traits.OilChange
import com.andxyz.logbook.slices.txs.traits.Receipt
import com.andxyz.logbook.slices.txs.traits.TxTrait
import com.andxyz.logbook.slices.txs.traits.Warranty
import com.andxyz.logbook.slices.txs.traits.WorkTraits
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object Providers : LongIdTable("providers") {
  init {
    id.comment(INTERNAL_ID)
  }

  val publicId = publicId()
  val key = text("key").comment("Stable name in the API and the code, e.g. mr_lube. Never changes")
  val name = text("name").comment("Display name, e.g. Mr. Lube")
  val createdAt = createdAt()
  val updatedAt = updatedAt()
}

/** A provider is the set of traits it may write into `txs.payload`. Each tx holds only the traits that apply. */
data class TxProvider(val key: String, val traits: Set<TxTrait<*>>) {
  val traitKeys: Set<String> = traits.mapTo(mutableSetOf()) { it.key }
}

object TxProviders {
  val Manual = TxProvider("manual", AllTraits)
  val ToyotaDealership = TxProvider("toyota_dealership", WorkTraits + setOf(Odometer, Receipt, Warranty, NextService))
  val MrLube = TxProvider("mr_lube", setOf(OilChange, EngineAirFilter, CabinAirFilter, Odometer, Receipt, NextService))
  val Apple = TxProvider("apple", setOf(Receipt, Warranty))
  val BestBuy = TxProvider("best_buy", setOf(Receipt, Warranty))

  val all = listOf(Manual, ToyotaDealership, MrLube, Apple, BestBuy)
}
