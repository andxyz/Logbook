package com.andxyz.logbook.slices.txs

import com.andxyz.logbook.config.AppJson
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
}
