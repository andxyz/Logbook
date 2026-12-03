package com.andxyz.logbook.txs.providers

import com.andxyz.logbook.txs.traits.CabinAirFilter
import com.andxyz.logbook.txs.traits.EngineAirFilter
import com.andxyz.logbook.txs.traits.NextService
import com.andxyz.logbook.txs.traits.Odometer
import com.andxyz.logbook.txs.traits.OilChange
import com.andxyz.logbook.txs.traits.Receipt
import com.andxyz.logbook.txs.traits.TxTrait
import com.andxyz.logbook.txs.traits.Warranty
import com.andxyz.logbook.txs.traits.WorkTraits

enum class TxProvidedBy { MANUAL, TOYOTA_DEALERSHIP, MR_LUBE }

/** A provider is the set of traits it may write into `txs.payload`. Each tx holds only the traits that apply. */
data class TxProvider(val providedBy: TxProvidedBy, val traits: Set<TxTrait<*>>) {
    val traitKeys: Set<String> = traits.mapTo(mutableSetOf()) { it.key }
}

object TxProviders {
    val Manual = TxProvider(TxProvidedBy.MANUAL, WorkTraits + Odometer)
    val ToyotaDealership = TxProvider(TxProvidedBy.TOYOTA_DEALERSHIP, WorkTraits + setOf(Odometer, Receipt, Warranty, NextService))
    val MrLube = TxProvider(TxProvidedBy.MR_LUBE, setOf(OilChange, EngineAirFilter, CabinAirFilter, Odometer, Receipt, NextService))

    private val byProvidedBy = listOf(Manual, ToyotaDealership, MrLube).associateBy { it.providedBy }

    operator fun get(providedBy: TxProvidedBy): TxProvider = byProvidedBy.getValue(providedBy)
}
