package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.api.RequestBody
import com.andxyz.logbook.api.cursorNotInList
import com.andxyz.logbook.api.listParams
import com.andxyz.logbook.api.pathId
import com.andxyz.logbook.api.receiveRequestBody
import com.andxyz.logbook.api.response.FieldError
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.toListResponse
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.slices.logbooks.LogbookRepository
import com.andxyz.logbook.slices.logbooks.ownLogbook
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.txs.traits.TraitsRead
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.math.BigDecimal
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val EXTERNAL_ID_MAX_LENGTH = 255
private const val TITLE_MAX_LENGTH = 200
private const val BODY_MAX_LENGTH = 5000
private const val META_MAX_KEYS = 50
private const val META_KEY_MAX_LENGTH = 40
private const val META_VALUE_MAX_LENGTH = 500
private const val IDEMPOTENCY_KEY_MAX_LENGTH = 255
private const val AMOUNT_MIN_DECIMALS = 2
private val AMOUNT = Regex("""^\d{1,15}(\.\d+)?$""")
private val CURRENCY = Regex("^[A-Z]{3}$")

private val CREATE_FIELDS = setOf("entry_type", "amount", "currency", "occurred_at", "external_id", "title", "body", "traits", "meta")
private val UPDATE_FIELDS = CREATE_FIELDS - "external_id"
private val SERVER_FIELDS = setOf("id", "object", "logbook", "provided_by", "original_provided_by", "created_at", "updated_at")

@Serializable
data class TxResponse(
  val id: String,
  @SerialName("object") val objectType: String,
  val logbook: String,
  @SerialName("provided_by") val providedBy: String,
  @SerialName("original_provided_by") val originalProvidedBy: String,
  @SerialName("entry_type") val entryType: String,
  val amount: String,
  val currency: String,
  @SerialName("occurred_at") val occurredAt: String,
  @SerialName("external_id") val externalId: String?,
  val title: String?,
  val body: String?,
  val traits: JsonObject,
  val meta: Map<String, String>,
  @SerialName("created_at") val createdAt: String,
  @SerialName("updated_at") val updatedAt: String,
)

@Serializable data class DeletedTxResponse(val id: String, @SerialName("object") val objectType: String, val deleted: Boolean)

fun Tx.toResponse() =
  TxResponse(
    id = publicId.toApiId(IdPrefix.TX),
    objectType = "tx",
    logbook = logbookPublicId.toApiId(IdPrefix.LOGBOOK),
    providedBy = providedBy,
    originalProvidedBy = originalProvidedBy,
    entryType = money.entryType.name.lowercase(),
    amount = money.totalAmount.toApiAmount(),
    currency = money.currencyCode,
    occurredAt = occurredAt.toString(),
    externalId = externalId,
    title = title,
    body = body,
    traits = traits.json,
    meta = meta,
    createdAt = createdAt.toString(),
    updatedAt = updatedAt.toString(),
  )

fun BigDecimal.toApiAmount(): String {
  val stripped = stripTrailingZeros()
  return (if (stripped.scale() < AMOUNT_MIN_DECIMALS) stripped.setScale(AMOUNT_MIN_DECIMALS) else stripped).toPlainString()
}

/** One tx, found through the caller's own logbooks. Another user's tx is 404. */
fun Route.txRoutes(txs: TxRepository) {
  route("/txs/{tx_id}") {
    get {
      val id = call.pathId("tx_id", IdPrefix.TX)
      val tx = txs.findForUser(call.userId, id) ?: throw noSuchTx()
      call.respond(tx.toResponse())
    }
    patch {
      val id = call.pathId("tx_id", IdPrefix.TX)
      val body = call.receiveRequestBody()
      body.allowFields(writable = UPDATE_FIELDS, readOnly = SERVER_FIELDS + "external_id")
      val changes = body.txChanges(call.sessionProvider())
      body.throwIfInvalid()
      val tx = txs.update(call.userId, id, checkNotNull(changes)) ?: throw noSuchTx()
      call.respond(tx.toResponse())
    }
    delete {
      val id = call.pathId("tx_id", IdPrefix.TX)
      if (!txs.delete(call.userId, id)) throw noSuchTx()
      call.respond(DeletedTxResponse(id.toApiId(IdPrefix.TX), "tx", deleted = true))
    }
  }
}

private fun noSuchTx() = ProblemException(ProblemType.NOT_FOUND, "No such tx")

/** Txs of one of the caller's own logbooks. Another user's logbook is 404. */
fun Route.logbookTxRoutes(logbooks: LogbookRepository, txs: TxRepository) {
  route("/logbooks/{logbook_id}/txs") {
    get {
      val params = call.listParams(IdPrefix.TX)
      val externalId = call.externalIdFilter()
      val logbook = call.ownLogbook(logbooks)
      val page = txs.listForLogbook(logbook, params.limit, params.cursor, externalId) ?: cursorNotInList(checkNotNull(params.cursor))
      call.respond(page.toListResponse { it.toResponse() })
    }
    post {
      call.requireIdempotencyKey()
      val logbook = call.ownLogbook(logbooks)
      val body = call.receiveRequestBody()
      body.allowFields(writable = CREATE_FIELDS, readOnly = SERVER_FIELDS)
      val tx = body.newTx(call.sessionProvider())
      body.throwIfInvalid()
      when (val result = txs.create(logbook, checkNotNull(tx))) {
        is TxCreate.Created -> call.respond(HttpStatusCode.Created, result.tx.toResponse())
        is TxCreate.Exists ->
          throw ProblemException(
            ProblemType.TX_ALREADY_EXISTS,
            "This logbook already has a tx with external_id ${tx.externalId}",
            existingTx = result.publicId.toApiId(IdPrefix.TX),
            deleted = result.deleted.takeIf { it },
          )
      }
    }
  }
}

private fun ApplicationCall.externalIdFilter(): String? {
  val text = request.queryParameters["external_id"] ?: return null
  val error =
    when {
      text.isEmpty() -> FieldError("field_invalid", "external_id must not be empty", "?external_id")
      text.codePointCount(0, text.length) > EXTERNAL_ID_MAX_LENGTH ->
        FieldError("too_long", "external_id is over $EXTERNAL_ID_MAX_LENGTH characters", "?external_id")
      else -> return text
    }
  throw ProblemException(ProblemType.VALIDATION_FAILED, "The list parameters are invalid", listOf(error))
}

/** Every session is a normal session for now, so `manual` writes every tx. A kiosk session gives its business later. */
private fun ApplicationCall.sessionProvider(): TxProvider = TxProviders.Manual

/** The key is checked but not stored yet, so a retry still makes a second tx. */
private fun ApplicationCall.requireIdempotencyKey() {
  val header = request.header("Idempotency-Key") ?: throw ProblemException(ProblemType.IDEMPOTENCY_KEY_REQUIRED)
  val key = if (header.length >= 2 && header.startsWith('"') && header.endsWith('"')) header.substring(1, header.length - 1) else header
  if (key.length !in 1..IDEMPOTENCY_KEY_MAX_LENGTH || key.any { it !in ' '..'~' }) {
    throw ProblemException(ProblemType.IDEMPOTENCY_KEY_INVALID, "Idempotency-Key must be 1 to 255 printable ASCII characters")
  }
}

private fun RequestBody.newTx(provider: TxProvider): NewTx? {
  val amount = amount(required = true)
  val entryType = entryType()
  val currency = currency()
  val occurredAt = occurredAt()
  val externalId = text("external_id", EXTERNAL_ID_MAX_LENGTH, allowEmpty = false)
  val title = text("title", TITLE_MAX_LENGTH, allowEmpty = false)
  val body = text("body", BODY_MAX_LENGTH, allowEmpty = true)
  val traits = if (json["traits"] == null) TraitBag.EMPTY else traits(provider)?.first
  val meta = if (json["meta"] == null) emptyMap() else meta()
  if (amount == null || traits == null || meta == null) return null
  return NewTx(
    provider = provider,
    money = Money(entryType ?: TxEntryType.SPEND, amount, currency ?: "CAD"),
    traits = traits,
    occurredAt = occurredAt ?: Instant.now(),
    externalId = externalId,
    title = title,
    body = body,
    meta = meta,
  )
}

private fun RequestBody.txChanges(provider: TxProvider): TxChanges? {
  val amount = amount(required = false)
  val entryType = entryType()
  val currency = currency()
  val occurredAt = occurredAt()
  val title = nullableText("title", TITLE_MAX_LENGTH, allowEmpty = false)
  val body = nullableText("body", BODY_MAX_LENGTH, allowEmpty = true)
  val traits = if (json["traits"] == null) TraitBag.EMPTY to emptySet() else traits(provider, removable = true)
  val meta = if (json["meta"] == null) null else meta()
  if (traits == null || (json["meta"] != null && meta == null)) return null
  return TxChanges(provider, entryType, amount, currency, occurredAt, title, body, traits.first, traits.second, meta)
}

private fun RequestBody.stringOrError(field: String, code: String, detail: String): String? {
  val value = json[field] ?: return null
  val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
  if (text == null) error(field, code, detail)
  return text
}

private fun RequestBody.amount(required: Boolean): BigDecimal? {
  if (json["amount"] == null) {
    if (required) error("amount", "field_required", "amount is required")
    return null
  }
  val detail = "amount must be a decimal string such as \"89.99\", with up to 15 digits before the point"
  val text = stringOrError("amount", "amount_invalid", detail) ?: return null
  if (!AMOUNT.matches(text)) {
    error("amount", "amount_invalid", detail)
    return null
  }
  val amount = BigDecimal(text)
  if (amount.stripTrailingZeros().scale() > Money.MAX_DECIMALS) {
    error("amount", "amount_too_precise", "amount has more than ${Money.MAX_DECIMALS} decimals")
    return null
  }
  return amount
}

private fun RequestBody.entryType(): TxEntryType? {
  val text = stringOrError("entry_type", "entry_type_invalid", "entry_type must be spend or fund") ?: return null
  return TxEntryType.entries.firstOrNull { it.name.lowercase() == text }
    ?: null.also { error("entry_type", "entry_type_invalid", "entry_type must be spend or fund") }
}

private fun RequestBody.currency(): String? {
  val detail = "currency must be 3 capital letters, such as CAD"
  val text = stringOrError("currency", "currency_invalid", detail) ?: return null
  return text.takeIf { CURRENCY.matches(it) } ?: null.also { error("currency", "currency_invalid", detail) }
}

private fun RequestBody.occurredAt(): Instant? {
  val detail = "occurred_at must be an RFC 3339 timestamp with an offset, such as 2026-12-01T15:30:00-05:00"
  val text = stringOrError("occurred_at", "occurred_at_invalid", detail) ?: return null
  return try {
    OffsetDateTime.parse(text).toInstant()
  } catch (_: DateTimeParseException) {
    null.also { error("occurred_at", "occurred_at_invalid", detail) }
  }
}

private fun RequestBody.text(field: String, maxLength: Int, allowEmpty: Boolean): String? {
  if (json[field] == null) return null
  val text = string(field, "field_invalid", maxLength) ?: return null
  if (text.isEmpty() && !allowEmpty) {
    error(field, "field_invalid", "$field must not be empty")
    return null
  }
  return text
}

private fun RequestBody.nullableText(field: String, maxLength: Int, allowEmpty: Boolean): Sent<String?>? =
  when (json[field]) {
    null -> null
    JsonNull -> Sent(null)
    else -> text(field, maxLength, allowEmpty)?.let { Sent(it) }
  }

/** The traits to write, and in an edit the keys to remove, which the request sends as `null`. */
private fun RequestBody.traits(provider: TxProvider, removable: Boolean = false): Pair<TraitBag, Set<String>>? {
  val value = json["traits"]
  if (value !is JsonObject) {
    error("traits", "field_invalid", "traits must be an object")
    return null
  }
  val removed = if (removable) value.filterValues { it == JsonNull }.keys else emptySet()
  return when (val read = TraitBag.readRequest(JsonObject(value - removed), provider)) {
    is TraitsRead.Valid -> read.traits to removed
    is TraitsRead.Invalid -> null.also { read.errors.forEach { error(listOf("traits", it.key), it.code, it.detail) } }
  }
}

private fun RequestBody.meta(): Map<String, String>? {
  val value = json["meta"]
  if (value !is JsonObject) {
    error("meta", "field_invalid", "meta must be an object")
    return null
  }
  if (value.size > META_MAX_KEYS) {
    error("meta", "meta_too_large", "meta has more than $META_MAX_KEYS keys")
    return null
  }
  val meta = value.mapNotNull { (key, element) -> metaEntry(key, element)?.let { key to it } }
  return if (meta.size == value.size) meta.toMap() else null
}

private fun RequestBody.metaEntry(key: String, element: JsonElement): String? {
  val path = listOf("meta", key)
  val text = (element as? JsonPrimitive)?.takeIf { it.isString && it !is JsonNull }?.content
  when {
    key.isEmpty() -> error(path, "field_invalid", "A meta key must not be empty")
    key.codePointCount(0, key.length) > META_KEY_MAX_LENGTH -> error(path, "too_long", "A meta key is over $META_KEY_MAX_LENGTH characters")
    text == null -> error(path, "field_invalid", "meta.$key must be a string")
    text.codePointCount(0, text.length) > META_VALUE_MAX_LENGTH ->
      error(path, "too_long", "meta.$key is over $META_VALUE_MAX_LENGTH characters")
    else -> return text
  }
  return null
}
