package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.inTransaction
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.retryOnPublicIdCollision
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.txs.traits.TraitBag
import java.math.BigDecimal
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

interface TxRepository {
  suspend fun create(logbook: Logbook, tx: NewTx): Tx

  /** Null for another user's tx, so its existence stays hidden. */
  suspend fun findForUser(userId: Long, publicId: PublicId): Tx?

  suspend fun listForLogbook(logbook: Logbook): List<Tx>
}

class SqlDelightTxRepository(private val db: AppDatabase) : TxRepository {
  override suspend fun create(logbook: Logbook, tx: NewTx): Tx {
    val unknown = tx.traits.keys - tx.provider.traitKeys
    require(unknown.isEmpty()) { "${tx.provider.key} may not write traits $unknown" }
    return retryOnPublicIdCollision("txs_public_id_key") {
      db.inTransaction {
        val publicId =
          txsQueries
            .insert(
              logbook_id = logbook.id,
              provider_key = tx.provider.key,
              entry_type = tx.money.entryType,
              total_amount = tx.money.totalAmount,
              currency_code = tx.money.currencyCode,
              payload = tx.traits.json,
              occurred_at = tx.occurredAt,
              external_id = tx.externalId,
              title = tx.title,
              body = tx.body,
              meta = tx.meta.toJson(),
            )
            .executeAsOne()
        txsQueries.selectForUser(publicId, logbook.userId, ::toTx).executeAsOne()
      }
    }
  }

  override suspend fun findForUser(userId: Long, publicId: PublicId): Tx? = db.io {
    txsQueries.selectForUser(publicId, userId, ::toTx).executeAsOneOrNull()
  }

  override suspend fun listForLogbook(logbook: Logbook): List<Tx> = db.io {
    txsQueries.selectForLogbook(logbook.id, ::toTx).executeAsList()
  }
}

@Suppress("UNUSED_PARAMETER", "LongParameterList")
private fun toTx(
  id: Long,
  publicId: PublicId,
  logbookId: Long,
  entryType: TxEntryType,
  totalAmount: BigDecimal,
  currencyCode: String,
  payload: JsonObject,
  occurredAt: Instant,
  createdAt: Instant,
  updatedAt: Instant,
  providerId: Long,
  originProviderId: Long,
  title: String?,
  body: String?,
  meta: JsonObject,
  externalId: String?,
  deletedAt: Instant?,
  deletedByUserId: Long?,
  logbookPublicId: PublicId,
  providedBy: String,
  originalProvidedBy: String,
) =
  Tx(
    id = id,
    publicId = publicId,
    logbookId = logbookId,
    logbookPublicId = logbookPublicId,
    providedBy = providedBy,
    originalProvidedBy = originalProvidedBy,
    money = Money(entryType, totalAmount, currencyCode),
    externalId = externalId,
    title = title,
    body = body,
    traits = TraitBag.of(payload),
    meta = meta.mapValues { it.value.jsonPrimitive.content },
    occurredAt = occurredAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

private fun Map<String, String>.toJson() = JsonObject(mapValues { JsonPrimitive(it.value) })
