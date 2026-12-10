package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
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
  /** [TxCreateResult.AlreadyExists] when the logbook has a tx with this `external_id` from the same origin provider, even a deleted one. */
  suspend fun create(logbook: Logbook, tx: NewTx): TxCreateResult

  /** Null for another user's tx, so its existence stays hidden. */
  suspend fun findForUser(userId: Long, publicId: PublicId): Tx?

  /** Null for no such tx. An edit that changes no value writes nothing, so `updated_at` and `provided_by` stay. */
  suspend fun update(userId: Long, publicId: PublicId, changes: TxChanges): Tx?

  /** A soft delete: the row stays, and the tx leaves every list and read. False for no such tx, or one already deleted. */
  suspend fun delete(userId: Long, publicId: PublicId): Boolean

  /** Newest `occurred_at` first, with no deleted tx. Null when the cursor is not a tx of the logbook. A deleted tx is still a cursor. */
  suspend fun listForLogbook(logbook: Logbook, limit: Int, cursor: PageCursor? = null, externalId: String? = null): Page<Tx>?
}

sealed interface TxCreateResult {
  data class Created(val tx: Tx) : TxCreateResult

  data class AlreadyExists(val publicId: PublicId, val deleted: Boolean) : TxCreateResult
}

class SqlDelightTxRepository(private val db: AppDatabase) : TxRepository {
  override suspend fun create(logbook: Logbook, tx: NewTx): TxCreateResult {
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
              meta = tx.meta.toJsonObject(),
            )
            .executeAsOneOrNull()
        if (publicId != null)
          return@inTransaction TxCreateResult.Created(txsQueries.selectForUser(publicId, logbook.userId, ::toTx).executeAsOne())
        val existing = txsQueries.selectByExternalId(logbook.id, tx.externalId, tx.provider.key).executeAsOne()
        TxCreateResult.AlreadyExists(existing.public_id, existing.deleted_at != null)
      }
    }
  }

  override suspend fun findForUser(userId: Long, publicId: PublicId): Tx? = db.io {
    txsQueries.selectForUser(publicId, userId, ::toTx).executeAsOneOrNull()
  }

  override suspend fun update(userId: Long, publicId: PublicId, changes: TxChanges): Tx? = db.inTransaction {
    val tx = txsQueries.selectForUserForUpdate(publicId, userId, ::toTx).executeAsOneOrNull() ?: return@inTransaction null
    val merged = tx.merge(changes)
    if (merged == tx) return@inTransaction tx
    txsQueries.update(
      provider_key = changes.provider.key,
      entry_type = merged.money.entryType,
      total_amount = merged.money.totalAmount,
      currency_code = merged.money.currencyCode,
      occurred_at = merged.occurredAt,
      title = merged.title,
      body = merged.body,
      payload = merged.traits.json,
      meta = merged.meta.toJsonObject(),
      id = tx.id,
    )
    txsQueries.selectForUser(publicId, userId, ::toTx).executeAsOne()
  }

  override suspend fun delete(userId: Long, publicId: PublicId): Boolean = db.io {
    txsQueries.softDelete(user_id = userId, public_id = publicId).value > 0
  }

  override suspend fun listForLogbook(logbook: Logbook, limit: Int, cursor: PageCursor?, externalId: String?): Page<Tx>? =
    db.inTransaction {
      val after = cursor?.direction != PageCursor.Direction.ENDING_BEFORE
      val fetch = limit + 1L
      val query =
        if (cursor == null) {
          if (externalId == null) txsQueries.selectFirstPage(logbook.id, fetch, ::toTx)
          else txsQueries.selectFirstPageByExternalId(logbook.id, externalId, fetch, ::toTx)
        } else {
          val past = txsQueries.selectCursor(logbook.id, cursor.id).executeAsOneOrNull() ?: return@inTransaction null
          when {
            after && externalId == null -> txsQueries.selectPageAfter(logbook.id, past.occurred_at, past.id, fetch, ::toTx)
            after -> txsQueries.selectPageAfterByExternalId(logbook.id, externalId, past.occurred_at, past.id, fetch, ::toTx)
            externalId == null -> txsQueries.selectPageBefore(logbook.id, past.occurred_at, past.id, fetch, ::toTx)
            else -> txsQueries.selectPageBeforeByExternalId(logbook.id, externalId, past.occurred_at, past.id, fetch, ::toTx)
          }
        }
      val rows = query.executeAsList()
      val page = rows.take(limit)
      Page(if (after) page else page.asReversed(), hasMore = rows.size > limit)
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

private fun Map<String, String>.toJsonObject() = JsonObject(mapValues { JsonPrimitive(it.value) })

private fun Tx.merge(changes: TxChanges): Tx {
  val amount = changes.amount?.takeIf { it.compareTo(money.totalAmount) != 0 } ?: money.totalAmount
  val traits = JsonObject(traits.json - changes.removedTraits + changes.traits.json)
  return copy(
    money = Money(changes.entryType ?: money.entryType, amount, changes.currency ?: money.currencyCode),
    occurredAt = changes.occurredAt ?: occurredAt,
    title = if (changes.title != null) changes.title.value else title,
    body = if (changes.body != null) changes.body.value else body,
    traits = TraitBag.of(traits),
    meta = changes.meta ?: meta,
  )
}
