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

enum class TxProvidedBy {
  MANUAL,
  TOYOTA_DEALERSHIP,
  MR_LUBE,
}

/** A provider is the set of traits it may write into `txs.payload`. Each tx holds only the traits that apply. */
data class TxProvider(val providedBy: TxProvidedBy, val traits: Set<TxTrait<*>>) {
  val key = providedBy.name.lowercase()
  val traitKeys: Set<String> = traits.mapTo(mutableSetOf()) { it.key }
}

object TxProviders {
  val Manual = TxProvider(TxProvidedBy.MANUAL, AllTraits)
  val ToyotaDealership = TxProvider(TxProvidedBy.TOYOTA_DEALERSHIP, WorkTraits + setOf(Odometer, Receipt, Warranty, NextService))
  val MrLube = TxProvider(TxProvidedBy.MR_LUBE, setOf(OilChange, EngineAirFilter, CabinAirFilter, Odometer, Receipt, NextService))

  val all = listOf(Manual, ToyotaDealership, MrLube)

  private val byProvidedBy = all.associateBy { it.providedBy }

  operator fun get(providedBy: TxProvidedBy): TxProvider = byProvidedBy.getValue(providedBy)
}
