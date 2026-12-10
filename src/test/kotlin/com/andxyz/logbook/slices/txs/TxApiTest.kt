package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class TxApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private fun newUserName() = "u-" + UUID.randomUUID().toString().take(8)

  private suspend fun ApplicationTestBuilder.signedIn(user: String = newUserName()): HttpClient = cookieClient().also { it.devLogin(user) }

  private suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

  private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

  private suspend fun HttpClient.newLogbook(): String =
    post("/v1/logbooks") {
        contentType(ContentType.Application.Json)
        setBody("""{"name":"Toyota Sienna"}""")
      }
      .json()
      .text("id")

  private suspend fun HttpClient.createTx(logbookId: String, body: String): HttpResponse =
    post("/v1/logbooks/$logbookId/txs") {
      header("Idempotency-Key", UUID.randomUUID().toString())
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  @Test
  fun `create needs a session`() = testApplication {
    application { apiTestModule(db.database) }
    val response = client.createTx("lb_0000000000007", """{"amount":"1"}""")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `the smallest create gets the defaults`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    val response = client.createTx(logbook, """{"amount":"5"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    val tx = response.json()
    assertTrue(Regex("^tx_[0-9A-Z]{13}$").matches(tx.text("id")), tx.text("id"))
    assertEquals("tx", tx.text("object"))
    assertEquals(logbook, tx.text("logbook"))
    assertEquals(listOf("manual", "manual"), listOf(tx.text("provided_by"), tx.text("original_provided_by")))
    assertEquals(listOf("spend", "5.00", "CAD"), listOf(tx.text("entry_type"), tx.text("amount"), tx.text("currency")))
    listOf("external_id", "title", "body").forEach { assertEquals(JsonNull, tx[it], it) }
    assertEquals(JsonObject(emptyMap()), tx["traits"])
    assertEquals(JsonObject(emptyMap()), tx["meta"])
    assertTrue(tx.text("occurred_at").endsWith("Z"), tx.text("occurred_at"))
    assertEquals(tx.text("created_at"), tx.text("updated_at"))
  }

  @Test
  fun `a full create round trips every field`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val body =
      """
      {
        "entry_type": "fund", "amount": "12.345600", "currency": "USD", "occurred_at": "2026-12-01T15:30:00-05:00",
        "external_id": "ML-44812", "title": "Refund", "body": "Wrong filter",
        "traits": { "oil_change": { "viscosity": "0W-20", "filter_replaced": true }, "engine_air_filter": {} },
        "meta": { "bay": "3" }
      }
      """
    val tx = client.createTx(client.newLogbook(), body).json()
    assertEquals(listOf("fund", "12.3456", "USD"), listOf(tx.text("entry_type"), tx.text("amount"), tx.text("currency")))
    assertEquals("2026-12-01T20:30:00Z", tx.text("occurred_at"))
    assertEquals(listOf("ML-44812", "Refund", "Wrong filter"), listOf(tx.text("external_id"), tx.text("title"), tx.text("body")))
    val traits = AppJson.parseToJsonElement("""{"oil_change":{"viscosity":"0W-20","filter_replaced":true},"engine_air_filter":{}}""")
    assertEquals(traits, tx["traits"])
    assertEquals(AppJson.parseToJsonElement("""{"bay":"3"}"""), tx["meta"])
  }

  @Test
  fun `a repeated external_id is 409 with the existing tx`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    val first = client.createTx(logbook, """{"amount":"1","external_id":"ML-44812"}""").json().text("id")
    val again = client.createTx(logbook, """{"amount":"2","external_id":"ML-44812"}""")
    assertEquals(HttpStatusCode.Conflict, again.status)
    val problem = again.json()
    assertEquals("tx_already_exists", problem.text("code"))
    assertEquals(first, problem.text("existing_tx"))
    assertEquals(null, problem["deleted"])

    val otherLogbook = client.createTx(client.newLogbook(), """{"amount":"1","external_id":"ML-44812"}""")
    assertEquals(HttpStatusCode.Created, otherLogbook.status)
    assertNotEquals(first, otherLogbook.json().text("id"))
  }

  @Test
  fun `another user's logbook is 404`() = testApplication {
    application { apiTestModule(db.database) }
    val logbook = signedIn().newLogbook()
    val response = signedIn().createTx(logbook, """{"amount":"1"}""")
    assertEquals(HttpStatusCode.NotFound, response.status)
    assertEquals("not_found", response.json().text("code"))
  }

  private suspend fun HttpClient.ids(path: String): List<String> =
    get(path).json().getValue("data").jsonArray.map { it.jsonObject.text("id") }

  @Test
  fun `a new logbook has an empty list`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val response = client.get("/v1/logbooks/${client.newLogbook()}/txs")
    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals(AppJson.parseToJsonElement("""{"object":"list","data":[],"has_more":false}"""), response.json())
  }

  @Test
  fun `the list is newest occurred_at first, with pages forward and back`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    fun at(day: Int) = """{"amount":"1","occurred_at":"2026-11-${"%02d".format(day)}T12:00:00Z"}"""
    val old = client.createTx(logbook, at(1)).json().text("id")
    val sameA = client.createTx(logbook, at(5)).json().text("id")
    val sameB = client.createTx(logbook, at(5)).json().text("id")
    val newest = client.createTx(logbook, at(9)).json().text("id")
    val path = "/v1/logbooks/$logbook/txs"
    val sameDay = listOf(sameB, sameA)
    assertEquals(listOf(newest) + sameDay + old, client.ids(path))

    val first = client.get("$path?limit=2").json()
    assertEquals("true", first.text("has_more"))
    assertEquals(listOf(newest, sameDay[0]), first.getValue("data").jsonArray.map { it.jsonObject.text("id") })
    assertEquals(listOf(sameDay[1], old), client.ids("$path?limit=2&starting_after=${sameDay[0]}"))
    assertEquals(listOf(newest, sameDay[0]), client.ids("$path?limit=2&ending_before=${sameDay[1]}"))
    assertEquals(listOf(sameDay[0], sameDay[1]), client.ids("$path?limit=2&ending_before=$old"))
  }

  @Test
  fun `the external_id filter keeps only the txs with that value`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    val tagged = client.createTx(logbook, """{"amount":"1","external_id":"ML-44812"}""").json().text("id")
    client.createTx(logbook, """{"amount":"1","external_id":"ML-44813"}""")
    client.createTx(logbook, """{"amount":"1"}""")
    assertEquals(listOf(tagged), client.ids("/v1/logbooks/$logbook/txs?external_id=ML-44812"))
    assertEquals(emptyList(), client.ids("/v1/logbooks/$logbook/txs?external_id=ML-44812&starting_after=$tagged"))
    assertEquals(3, client.ids("/v1/logbooks/$logbook/txs").size)
  }

  @Test
  fun `a cursor from another logbook is cursor_invalid, and another user's logbook is 404`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    val elsewhere = client.createTx(client.newLogbook(), """{"amount":"1"}""").json().text("id")
    val response = client.get("/v1/logbooks/$logbook/txs?starting_after=$elsewhere")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    assertEquals("cursor_invalid", response.json().getValue("errors").jsonArray[0].jsonObject.text("code"))
    assertEquals(HttpStatusCode.NotFound, signedIn().get("/v1/logbooks/$logbook/txs").status)
  }

  @Test
  fun `read returns an own tx, and another user's tx is 404`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createTx(client.newLogbook(), """{"amount":"89.99","title":"Oil change"}""").json()
    val path = "/v1/txs/${created.text("id")}"
    val read = client.get(path)
    assertEquals(HttpStatusCode.OK, read.status)
    assertEquals(created, read.json())

    val other = signedIn().get(path)
    assertEquals(HttpStatusCode.NotFound to "not_found", other.status to other.json().text("code"))
    assertEquals("id_invalid", client.get("/v1/txs/lb_0000000000005").json().text("code"))
  }

  private suspend fun HttpClient.patch(path: String, body: String): HttpResponse =
    patch(path) {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  @Test
  fun `an edit changes only the fields that it sends`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val body =
      """
      {
        "amount": "89.99", "title": "Oil change", "body": "Synthetic", "external_id": "ML-1",
        "traits": { "oil_change": { "viscosity": "0W-20", "filter_replaced": true }, "odometer": { "km": 85000 } },
        "meta": { "bay": "3", "technician": "T-118" }
      }
      """
    val created = client.createTx(client.newLogbook(), body).json()
    val path = "/v1/txs/${created.text("id")}"
    val edit =
      """{"amount":"95","body":null,"traits":{"odometer":{"km":85100},"oil_change":null,"engine_air_filter":{}},"meta":{"bay":"4"}}"""
    val response = client.patch(path, edit)
    assertEquals(HttpStatusCode.OK, response.status)
    val tx = response.json()
    assertEquals(listOf("95.00", "Oil change", "ML-1"), listOf(tx.text("amount"), tx.text("title"), tx.text("external_id")))
    assertEquals(JsonNull, tx["body"])
    assertEquals(AppJson.parseToJsonElement("""{"odometer":{"km":85100},"engine_air_filter":{}}"""), tx["traits"])
    assertEquals(AppJson.parseToJsonElement("""{"bay":"4"}"""), tx["meta"])
    assertEquals(created.text("occurred_at"), tx.text("occurred_at"))
    assertNotEquals(created.text("updated_at"), tx.text("updated_at"))
    assertEquals(tx, client.get(path).json())
  }

  @Test
  fun `an edit that changes nothing writes nothing`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createTx(client.newLogbook(), """{"amount":"89.99","title":"Oil change","meta":{"bay":"3"}}""").json()
    val path = "/v1/txs/${created.text("id")}"
    assertEquals(created, client.patch(path, """{"amount":"89.9900","title":"Oil change","meta":{"bay":"3"}}""").json())
    assertEquals(created, client.patch(path, "{}").json())
    val changed = client.patch(path, """{"title":"Oil and filter"}""").json()
    assertEquals(changed, client.patch(path, """{"title":"Oil and filter"}""").json())
  }

  @Test
  fun `an edit of a mr_lube tx makes manual the provider, and keeps the original`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createTx(client.newLogbook(), """{"amount":"89.99","external_id":"ML-44812"}""").json()
    val publicId = checkNotNull(PublicId.parseApiId(IdPrefix.TX, created.text("id"))).value
    db.execute(
      "UPDATE txs SET provider_id = p.id, origin_provider_id = p.id FROM providers p WHERE p.key = 'mr_lube' AND txs.public_id = $publicId",
    )
    val path = "/v1/txs/${created.text("id")}"
    val same = client.patch(path, """{"amount":"89.99"}""").json()
    assertEquals(listOf("mr_lube", "mr_lube"), listOf(same.text("provided_by"), same.text("original_provided_by")))
    val edited = client.patch(path, """{"title":"Oil change"}""").json()
    assertEquals(listOf("manual", "mr_lube"), listOf(edited.text("provided_by"), edited.text("original_provided_by")))
  }

  @Test
  fun `a new occurred_at moves the tx in the list`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    val older = client.createTx(logbook, """{"amount":"1","occurred_at":"2026-11-01T12:00:00Z"}""").json().text("id")
    val newer = client.createTx(logbook, """{"amount":"1","occurred_at":"2026-11-05T12:00:00Z"}""").json().text("id")
    assertEquals(listOf(newer, older), client.ids("/v1/logbooks/$logbook/txs"))
    client.patch("/v1/txs/$older", """{"occurred_at":"2026-11-09T07:00:00-05:00"}""")
    assertEquals(listOf(older, newer), client.ids("/v1/logbooks/$logbook/txs"))
  }

  @Test
  fun `an edit of another user's tx is 404, and external_id is read-only`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createTx(client.newLogbook(), """{"amount":"1"}""").json()
    val path = "/v1/txs/${created.text("id")}"
    assertEquals(HttpStatusCode.NotFound, signedIn().patch(path, """{"title":"Mine now"}""").status)
    val readOnly = client.patch(path, """{"external_id":"ML-1"}""")
    assertEquals(HttpStatusCode.BadRequest, readOnly.status)
    assertEquals(created, client.get(path).json())
  }

  @Test
  fun `a deleted tx leaves every read, but keeps its external_id and still works as a cursor`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.newLogbook()
    fun at(day: Int, extra: String = "") = """{"amount":"1","occurred_at":"2026-11-0${day}T12:00:00Z"$extra}"""
    val older = client.createTx(logbook, at(1)).json().text("id")
    val gone = client.createTx(logbook, at(2, ""","external_id":"ML-9"""")).json().text("id")
    val newer = client.createTx(logbook, at(3)).json().text("id")
    val path = "/v1/txs/$gone"

    assertEquals(HttpStatusCode.NotFound, signedIn().delete(path).status)
    val deleted = client.delete(path)
    assertEquals(HttpStatusCode.OK, deleted.status)
    assertEquals(AppJson.parseToJsonElement("""{"id":"$gone","object":"tx","deleted":true}"""), deleted.json())

    assertEquals(HttpStatusCode.NotFound, client.get(path).status)
    assertEquals(HttpStatusCode.NotFound, client.delete(path).status)
    assertEquals(HttpStatusCode.NotFound, client.patch(path, """{"title":"Back"}""").status)
    assertEquals(listOf(newer, older), client.ids("/v1/logbooks/$logbook/txs"))
    assertEquals(listOf(older), client.ids("/v1/logbooks/$logbook/txs?starting_after=$gone"))
    assertEquals(listOf(newer), client.ids("/v1/logbooks/$logbook/txs?ending_before=$gone"))
    assertEquals(emptyList(), client.ids("/v1/logbooks/$logbook/txs?external_id=ML-9"))

    val again = client.createTx(logbook, """{"amount":"1","external_id":"ML-9"}""")
    assertEquals(HttpStatusCode.Conflict, again.status)
    val problem = again.json()
    assertEquals(listOf(gone, "true"), listOf(problem.text("existing_tx"), problem.text("deleted")))

    val publicId = checkNotNull(PublicId.parseApiId(IdPrefix.TX, gone)).value
    val row =
      db.query(
        "SELECT (deleted_at IS NOT NULL)::text || ' ' || (deleted_by_user_id = logbooks.user_id)::text FROM txs JOIN logbooks ON logbooks.id = txs.logbook_id WHERE txs.public_id = $publicId",
      )
    assertEquals(listOf("true true"), row)
  }
}
