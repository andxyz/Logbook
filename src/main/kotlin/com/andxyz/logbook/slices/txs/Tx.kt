package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.txs.providers.TxProvidedBy
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.traits.TraitBag
import java.math.BigDecimal
import java.time.Instant

enum class TxEntryType {
  SPEND,
  FUND,
}

data class Money(val entryType: TxEntryType, val totalAmount: BigDecimal, val currencyCode: String = "CAD") {
  init {
    require(totalAmount.signum() >= 0) { "total_amount must not be negative: $totalAmount" }
    require(totalAmount.stripTrailingZeros().scale() <= MAX_DECIMALS) { "total_amount has more than $MAX_DECIMALS decimals: $totalAmount" }
    require(CURRENCY_CODE.matches(currencyCode)) { "currency_code must be 3 capital letters: $currencyCode" }
  }

  companion object {
    const val MAX_DECIMALS = 4
    private val CURRENCY_CODE = Regex("^[A-Z]{3}$")
  }
}

data class Tx(
  val id: Long,
  val publicId: PublicId,
  val logbookId: Long,
  val provider: TxProvider,
  val money: Money,
  val traits: TraitBag,
  val occurredAt: Instant,
  val createdAt: Instant,
  val updatedAt: Instant,
)

data class NewTx(
  val logbookId: Long,
  val providedBy: TxProvidedBy,
  val money: Money,
  val traits: TraitBag,
  val occurredAt: Instant,
)
