package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.pgEnum
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.slices.logbooks.Logbooks
import com.andxyz.logbook.slices.txs.providers.Providers
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.users.Users
import java.math.BigDecimal
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb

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

object Txs : LongIdTable("txs") {
  init {
    id.comment(INTERNAL_ID)
  }

  val publicId = publicId()
  val logbookId = reference("logbook_id", Logbooks, onDelete = ReferenceOption.CASCADE).comment("Deleting the logbook deletes its txs")
  val entryType = pgEnum<TxEntryType>("entry_type", "tx_entry_type").comment("spend or fund")
  val totalAmount =
    decimal("total_amount", 19, 4).comment("Whole amount, never negative, e.g. 129.9900. See docs/arch-decision-record/db-money.md")
  val currencyCode = char("currency_code", 3).comment("ISO 4217, e.g. CAD")
  val payload =
    jsonb<JsonObject>("payload", AppJson)
      .comment("""Trait bag, e.g. {"odometer":{"km":85000},"oil_change":{"viscosity":"0W-20","filter_replaced":true}}""")
  val occurredAt = timestampWithTimeZone("occurred_at").comment("When the work was done, e.g. a tire change logged a month later")
  val createdAt = createdAt()
  val updatedAt = updatedAt()
  val providerId =
    reference("provider_id", Providers).comment("Provider of the current version, e.g. manual. Limits the trait keys of payload")
  val originProviderId = reference("origin_provider_id", Providers).comment("Provider that wrote the tx first, e.g. mr_lube. Never changes")
  val title = text("title").nullable().comment("Short label, e.g. Oil change. 1 to 200 characters")
  val body = text("body").nullable().comment("Free text, e.g. Rear wiper blade is worn. Up to 5,000 characters")
  val meta = jsonb<JsonObject>("meta", AppJson).comment("""The caller's own flat strings, e.g. {"bay":"3"}. The API never reads it""")
  val externalId = text("external_id").nullable().comment("The provider's own ID, e.g. ML-44812. Unique per logbook and origin provider")
  val deletedAt = timestampWithTimeZone("deleted_at").nullable().comment("When the owner deleted the tx. Null while it is live")
  val deletedByUserId =
    reference("deleted_by_user_id", Users, onDelete = ReferenceOption.SET_NULL)
      .nullable()
      .comment("Who deleted the tx. Null when it is live or when that user is gone")
}

data class Tx(
  val id: Long,
  val publicId: PublicId,
  val logbookId: Long,
  val logbookPublicId: PublicId,
  val providedBy: String,
  val originalProvidedBy: String,
  val money: Money,
  val externalId: String?,
  val title: String?,
  val body: String?,
  val traits: TraitBag,
  val meta: Map<String, String>,
  val occurredAt: Instant,
  val createdAt: Instant,
  val updatedAt: Instant,
)

data class NewTx(
  val provider: TxProvider,
  val money: Money,
  val traits: TraitBag,
  val occurredAt: Instant,
  val externalId: String? = null,
  val title: String? = null,
  val body: String? = null,
  val meta: Map<String, String> = emptyMap(),
)

/** The new value of one field in an edit, where `null` clears the field. A `null` [Change] means that the edit did not send it. */
data class Change<T>(val value: T)

/** The fields of an edit. A `null` field was not sent and stays as it is. */
data class TxChanges(
  val provider: TxProvider,
  val entryType: TxEntryType? = null,
  val amount: BigDecimal? = null,
  val currency: String? = null,
  val occurredAt: Instant? = null,
  val title: Change<String?>? = null,
  val body: Change<String?>? = null,
  val traits: TraitBag = TraitBag.EMPTY,
  val removedTraits: Set<String> = emptySet(),
  val meta: Map<String, String>? = null,
)
