package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.logbooks.LogbookRepository
import com.andxyz.logbook.slices.logbooks.NewLogbook
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.testing.fieldErrors
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.signedInAs
import com.andxyz.logbook.testing.text
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.math.BigDecimal
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject

/** The tx routes against fake repositories: request parsing and how each repository result becomes a response. */
class TxRoutesTest {
  private val userId = 42L
  private val created = Instant.parse("2026-12-10T14:02:11Z")
  private val logbook = Logbook(7, PublicId(7), userId, "Toyota Sienna", true, created, created)
  private val createPath = "/v1/logbooks/${PublicId(7).toApiId(IdPrefix.LOGBOOK)}/txs"
  private val txPath = "/v1/txs/${PublicId(5).toApiId(IdPrefix.TX)}"

  private fun tx(new: NewTx) =
    Tx(
      id = 5,
      publicId = PublicId(5),
      logbookId = logbook.id,
      logbookPublicId = logbook.publicId,
      providedBy = new.provider.key,
      originalProvidedBy = new.provider.key,
      money = new.money,
      externalId = new.externalId,
      title = new.title,
      body = new.body,
      traits = new.traits,
      meta = new.meta,
      occurredAt = new.occurredAt,
      createdAt = created,
      updatedAt = created,
    )

  private inner class FakeTxs : TxRepository {
    val created = mutableListOf<NewTx>()
    var updateResult: Tx? = null
    val updates = mutableListOf<TxChanges>()

    override suspend fun create(logbook: Logbook, tx: NewTx): TxCreateResult = TxCreateResult.Created(tx(tx)).also { created += tx }

    override suspend fun update(userId: Long, publicId: PublicId, changes: TxChanges): Tx? = updateResult.also { updates += changes }

    override suspend fun findForUser(userId: Long, publicId: PublicId): Tx? = error("not used")

    override suspend fun delete(userId: Long, publicId: PublicId): Boolean = error("not used")

    override suspend fun listForLogbook(logbook: Logbook, limit: Int, cursor: PageCursor?, externalId: String?): Page<Tx>? =
      error("not used")
  }

  private class FakeLogbooks(private val logbook: Logbook) : LogbookRepository {
    override suspend fun create(logbook: NewLogbook): Logbook = error("not used")

    override suspend fun findForUser(userId: Long, publicId: PublicId): Logbook = logbook

    override suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook? = error("not used")

    override suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor?): Page<Logbook>? = error("not used")
  }

  private fun ApplicationTestBuilder.app(txs: FakeTxs) = application {
    routeTestModule {
      logbookTxRoutes(FakeLogbooks(logbook), txs)
      txRoutes(txs)
    }
  }

  private suspend fun HttpClient.create(body: String, key: String? = "0b8c6c55-5d0e-4c4e-9a1f-2f5b0d3c7e11"): HttpResponse =
    post(createPath) {
      if (key != null) header("Idempotency-Key", key)
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  private suspend fun ApplicationTestBuilder.errorsOf(body: String): List<Pair<String, String>> {
    val txs = FakeTxs()
    app(txs)
    val response = signedInAs(userId).create(body)
    assertEquals(HttpStatusCode.BadRequest, response.status, response.bodyAsText())
    assertEquals(emptyList(), txs.created, "an invalid body must not reach the repository")
    return response.json().fieldErrors()
  }

  @Test
  fun `toResponse writes every field, with null for an empty one`() {
    val new =
      NewTx(TxProviders.Manual, Money(TxEntryType.SPEND, BigDecimal("89.9900")), TraitBag.EMPTY, Instant.parse("2026-12-01T20:30:00Z"))
    val json = AppJson.encodeToJsonElement(TxResponse.serializer(), tx(new).toResponse()).jsonObject
    val keys =
      setOf(
        "id",
        "object",
        "logbook",
        "provided_by",
        "original_provided_by",
        "entry_type",
        "amount",
        "currency",
        "occurred_at",
        "external_id",
        "title",
        "body",
        "traits",
        "meta",
        "created_at",
        "updated_at",
      )
    assertEquals(keys, json.keys)
    assertEquals("tx_0000000000005", json.text("id"))
    assertEquals("lb_0000000000007", json.text("logbook"))
    assertEquals("manual", json.text("provided_by"))
    assertEquals("spend", json.text("entry_type"))
    assertEquals("89.99", json.text("amount"))
    assertEquals("2026-12-01T20:30:00Z", json.text("occurred_at"))
    listOf("external_id", "title", "body").forEach { assertEquals(JsonNull, json[it], it) }
  }

  @Test
  fun `an amount has at least 2 decimals in a response`() {
    val amounts = listOf("89.99", "5", "5.0000", "12.3456", "100", "0", "123456789012345.1")
    assertEquals(
      listOf("89.99", "5.00", "5.00", "12.3456", "100.00", "0.00", "123456789012345.10"),
      amounts.map { BigDecimal(it).toApiAmount() },
    )
  }

  @Test
  fun `amount is required, and must be a decimal string that numeric(19,4) holds`() = testApplication {
    assertEquals(listOf("field_required" to "#/amount"), errorsOf("{}"))
  }

  @Test
  fun `a bad amount is amount_invalid or amount_too_precise`() {
    val invalid = listOf("89.99", "\"-1\"", "\"1e3\"", "\"\"", "\"12.\"", "\".5\"", "\"1,5\"", "\"1234567890123456\"", "null")
    invalid.forEach { amount ->
      testApplication { assertEquals(listOf("amount_invalid" to "#/amount"), errorsOf("""{"amount":$amount}"""), amount) }
    }
    testApplication { assertEquals(listOf("amount_too_precise" to "#/amount"), errorsOf("""{"amount":"1.23456"}""")) }
    testApplication {
      val txs = FakeTxs()
      app(txs)
      assertEquals(HttpStatusCode.Created, signedInAs(userId).create("""{"amount":"123456789012345.123400"}""").status)
    }
  }

  @Test
  fun `entry_type, currency and occurred_at have their own codes`() = testApplication {
    val body = """{"amount":"1","entry_type":"refund","currency":"cad","occurred_at":"2026-12-01T15:30:00"}"""
    assertEquals(
      listOf("entry_type_invalid" to "#/entry_type", "currency_invalid" to "#/currency", "occurred_at_invalid" to "#/occurred_at"),
      errorsOf(body),
    )
  }

  @Test
  fun `a wrong type or an empty string is field_invalid, and a long one is too_long`() = testApplication {
    val body = """{"amount":"1","external_id":"","title":null,"body":5,"traits":[],"meta":"x"}"""
    val expected = listOf("external_id", "title", "body", "traits", "meta").map { "field_invalid" to "#/$it" }
    assertEquals(expected, errorsOf(body))
  }

  @Test
  fun `the text fields have their limits in code points`() = testApplication {
    val body = """{"amount":"1","external_id":"${"x".repeat(256)}","title":"${"🚗".repeat(201)}","body":"${"x".repeat(5001)}"}"""
    assertEquals(listOf("external_id", "title", "body").map { "too_long" to "#/$it" }, errorsOf(body))
  }

  @Test
  fun `the text fields accept their maximum lengths`() = testApplication {
    val txs = FakeTxs()
    app(txs)
    val body = """{"amount":"1","external_id":"${"x".repeat(255)}","title":"${"🚗".repeat(200)}","body":"${"x".repeat(5000)}"}"""
    assertEquals(HttpStatusCode.Created, signedInAs(userId).create(body).status)
  }

  @Test
  fun `a trait error points at the trait key`() = testApplication {
    val body = """{"amount":"1","traits":{"fuel":{},"odometer":{"km":"x"},"tire~change":{}}}"""
    assertEquals(
      listOf("trait_unknown" to "#/traits/fuel", "trait_invalid" to "#/traits/odometer", "trait_unknown" to "#/traits/tire~0change"),
      errorsOf(body),
    )
  }

  @Test
  fun `meta has at most 50 keys`() = testApplication {
    val meta = (1..51).joinToString(",") { "\"k$it\":\"v\"" }
    assertEquals(listOf("meta_too_large" to "#/meta"), errorsOf("""{"amount":"1","meta":{$meta}}"""))
  }

  @Test
  fun `each meta key and value has its limits, with a pointer to the key`() = testApplication {
    val body =
      """{"amount":"1","meta":{"":"v","${"k".repeat(41)}":"v","bay":3,"n":null,"a/b":"${"v".repeat(501)}","ok":"${"v".repeat(500)}"}}"""
    val expected =
      listOf(
        "field_invalid" to "#/meta/",
        "too_long" to "#/meta/${"k".repeat(41)}",
        "field_invalid" to "#/meta/bay",
        "field_invalid" to "#/meta/n",
        "too_long" to "#/meta/a~1b",
      )
    assertEquals(expected, errorsOf(body))
  }

  @Test
  fun `a server field is read-only, and any other field is unknown`() = testApplication {
    val body =
      """{"amount":"1","id":"x","object":"tx","logbook":"x","provided_by":"mr_lube","original_provided_by":"x","created_at":"x","updated_at":"x","occured_at":"x"}"""
    val readOnly = listOf("id", "object", "logbook", "provided_by", "original_provided_by", "created_at", "updated_at")
    assertEquals(readOnly.map { "field_read_only" to "#/$it" } + ("field_unknown" to "#/occured_at"), errorsOf(body))
  }

  @Test
  fun `a create needs an Idempotency-Key of 1 to 255 printable ASCII characters`() = testApplication {
    val txs = FakeTxs()
    app(txs)
    val client = signedInAs(userId)
    val missing = client.create("""{"amount":"1"}""", key = null)
    assertEquals(HttpStatusCode.BadRequest to "idempotency_key_required", missing.status to missing.json().text("code"))
    listOf("", "\"\"", "x".repeat(256), "clé", "a\tb").forEach { key ->
      val response = client.create("""{"amount":"1"}""", key)
      assertEquals(HttpStatusCode.BadRequest to "idempotency_key_invalid", response.status to response.json().text("code"), key)
    }
    listOf("\"abc\"", "x".repeat(255), "\"${"x".repeat(255)}\"", " ~").forEach { key ->
      assertEquals(HttpStatusCode.Created, client.create("""{"amount":"1"}""", key).status, key)
    }
    assertEquals(4, txs.created.size)
  }

  @Test
  fun `an edit reads only the fields that it sends`() = testApplication {
    val txs = FakeTxs()
    app(txs)
    txs.updateResult = tx(NewTx(TxProviders.Manual, Money(TxEntryType.SPEND, BigDecimal.ONE), TraitBag.EMPTY, created))
    val client = signedInAs(userId)
    val body = """{"amount":"2.50","title":null,"body":"New","traits":{"odometer":{"km":1},"oil_change":null},"meta":{"a":"b"}}"""
    assertEquals(HttpStatusCode.OK, client.sendJson(HttpMethod.Patch, txPath, body).status)
    val changes = txs.updates.single()
    assertEquals("manual", changes.provider.key)
    assertEquals(BigDecimal("2.50"), changes.amount)
    assertEquals(listOf(null, null, null), listOf(changes.entryType, changes.currency, changes.occurredAt))
    assertEquals(Change<String?>(null), changes.title)
    assertEquals(Change<String?>("New"), changes.body)
    assertEquals("""{"odometer":{"km":1}}""", changes.traits.toString())
    assertEquals(setOf("oil_change"), changes.removedTraits)
    assertEquals(mapOf("a" to "b"), changes.meta)

    assertEquals(HttpStatusCode.OK, client.sendJson(HttpMethod.Patch, txPath, "{}").status)
    assertEquals(TxChanges(TxProviders.Manual), txs.updates.last())
  }

  @Test
  fun `an edit cannot change external_id or a server field, and null is not a value of a required field`() = testApplication {
    val txs = FakeTxs()
    app(txs)
    val body =
      """{"external_id":"x","id":"x","updated_at":"x","amount":null,"entry_type":null,"traits":{"fuel":null,"odometer":{}},"meta":null}"""
    val response = signedInAs(userId).sendJson(HttpMethod.Patch, txPath, body)
    assertEquals(HttpStatusCode.BadRequest, response.status)
    val expected =
      listOf(
        "field_read_only" to "#/external_id",
        "field_read_only" to "#/id",
        "field_read_only" to "#/updated_at",
        "amount_invalid" to "#/amount",
        "entry_type_invalid" to "#/entry_type",
        "trait_invalid" to "#/traits/odometer",
        "field_invalid" to "#/meta",
      )
    assertEquals(expected, response.json().fieldErrors())
    assertEquals(emptyList(), txs.updates)
  }
}
