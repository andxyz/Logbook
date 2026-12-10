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
  /** `Exists` when the logbook already has a tx with the `external_id` from the same origin provider, even a deleted one. */
  suspend fun create(logbook: Logbook, tx: NewTx): TxCreate

  /** Null for another user's tx, so its existence stays hidden. */
  suspend fun findForUser(userId: Long, publicId: PublicId): Tx?

  suspend fun listForLogbook(logbook: Logbook): List<Tx>
}

sealed interface TxCreate {
  data class Created(val tx: Tx) : TxCreate

  data class Exists(val publicId: PublicId, val deleted: Boolean) : TxCreate
}

class SqlDelightTxRepository(private val db: AppDatabase) : TxRepository {
  override suspend fun create(logbook: Logbook, tx: NewTx): TxCreate {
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
            .executeAsOneOrNull()
        if (publicId != null)
          return@inTransaction TxCreate.Created(txsQueries.selectForUser(publicId, logbook.userId, ::toTx).executeAsOne())
        val existing = txsQueries.selectByExternalId(logbook.id, tx.externalId, tx.provider.key).executeAsOne()
        TxCreate.Exists(existing.public_id, existing.deleted_at != null)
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
