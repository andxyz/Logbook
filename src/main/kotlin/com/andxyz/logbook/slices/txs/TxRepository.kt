package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.migrations.Txs as TxRow
import com.andxyz.logbook.db.retryOnPublicIdCollision
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.TraitBag

interface TxRepository {
  suspend fun create(tx: NewTx): Tx

  suspend fun find(publicId: PublicId): Tx?

  suspend fun listForLogbook(logbookId: Long): List<Tx>
}

class SqlDelightTxRepository(private val db: AppDatabase) : TxRepository {
  override suspend fun create(tx: NewTx): Tx {
    val provider = TxProviders[tx.providedBy]
    val unknown = tx.traits.keys - provider.traitKeys
    require(unknown.isEmpty()) { "${tx.providedBy} may not write traits $unknown" }
    return retryOnPublicIdCollision("txs_public_id_key") {
      db.io {
        txsQueries
          .insert(
            logbook_id = tx.logbookId,
            provided_by = tx.providedBy,
            entry_type = tx.money.entryType,
            total_amount = tx.money.totalAmount,
            currency_code = tx.money.currencyCode,
            payload = tx.traits.json,
            occurred_at = tx.occurredAt,
          )
          .executeAsOne()
          .toTx()
      }
    }
  }

  override suspend fun find(publicId: PublicId): Tx? = db.io { txsQueries.selectByPublicId(publicId).executeAsOneOrNull()?.toTx() }

  override suspend fun listForLogbook(logbookId: Long): List<Tx> = db.io {
    txsQueries.selectForLogbook(logbookId).executeAsList().map { it.toTx() }
  }

  private fun TxRow.toTx() =
    Tx(
      id = id,
      publicId = public_id,
      logbookId = logbook_id,
      provider = TxProviders[provided_by],
      money = Money(entry_type, total_amount, currency_code),
      traits = TraitBag.of(payload),
      occurredAt = occurred_at,
      createdAt = created_at,
      updatedAt = updated_at,
    )
}
