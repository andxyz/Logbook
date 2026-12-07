package com.andxyz.logbook.logbooks

import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.plugins.AppJson
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.users.NewUser
import com.andxyz.logbook.users.SqlDelightUserRepository
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.BeforeEach
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class LogbookApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  @BeforeEach
  fun useTestDatabase() {
    TransactionManager.defaultDatabase = db.exposed
  }

  private fun newUserName() = "u-" + UUID.randomUUID().toString().take(8)

  private suspend fun ApplicationTestBuilder.signedIn(user: String = newUserName()): HttpClient = cookieClient().also { it.devLogin(user) }

  private suspend fun HttpClient.createLogbook(body: String): HttpResponse =
    post("/v1/logbooks") {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  private suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

  private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

  @Test
  fun `create needs a session`() = testApplication {
    application { apiTestModule(db.database) }
    val response = client.createLogbook("""{"name":"Toyota Sienna"}""")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `create returns the logbook, and only the first logbook is the default`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()

    val first = client.createLogbook("""{"name":"Toyota Sienna"}""")
    assertEquals(HttpStatusCode.Created, first.status)
    val logbook = first.json()
    assertEquals(setOf("id", "object", "name", "is_default", "created_at", "updated_at"), logbook.keys)
    assertTrue(Regex("^lb_[0-9A-Z]{13}$").matches(logbook.text("id")), logbook.text("id"))
    assertEquals("logbook", logbook.text("object"))
    assertEquals("Toyota Sienna", logbook.text("name"))
    assertEquals(true, logbook.getValue("is_default").jsonPrimitive.boolean)
    assertTrue(logbook.text("created_at").endsWith("Z"), logbook.text("created_at"))

    val second = client.createLogbook("""{"name":"House"}""").json()
    assertEquals(false, second.getValue("is_default").jsonPrimitive.boolean)

    val otherUser = signedIn().createLogbook("""{"name":"Bike"}""").json()
    assertEquals(true, otherUser.getValue("is_default").jsonPrimitive.boolean)
  }

  @Test
  fun `create rejects a bad body and lists every bad field`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()

    suspend fun errorsFor(body: String): List<Pair<String, String>> {
      val response = client.createLogbook(body)
      assertEquals(HttpStatusCode.BadRequest, response.status, body)
      return response.json().getValue("errors").jsonArray.map {
        it.jsonObject.text("code") to it.jsonObject.text("pointer")
      }
    }

    assertEquals(listOf("field_required" to "#/name"), errorsFor("{}"))
    assertEquals(listOf("name_invalid" to "#/name"), errorsFor("""{"name":""}"""))
    assertEquals(listOf("name_invalid" to "#/name"), errorsFor("""{"name":"   "}"""))
    assertEquals(listOf("too_long" to "#/name"), errorsFor("""{"name":"${"x".repeat(101)}"}"""))
    assertEquals(
      listOf("field_unknown" to "#/is_default", "field_unknown" to "#/nmae", "field_required" to "#/name"),
      errorsFor("""{"is_default":true,"nmae":"Toyota Sienna"}"""),
    )
    assertEquals(HttpStatusCode.Created, client.createLogbook("""{"name":"${"x".repeat(100)}"}""").status)
  }

  private data class ListPage(val names: List<String>, val ids: List<String>, val hasMore: Boolean)

  private suspend fun HttpClient.listLogbooks(query: String = ""): ListPage {
    val response = get("/v1/logbooks$query")
    assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
    val list = response.json()
    assertEquals("list", list.text("object"))
    val data = list.getValue("data").jsonArray.map { it.jsonObject }
    return ListPage(data.map { it.text("name") }, data.map { it.text("id") }, list.getValue("has_more").jsonPrimitive.boolean)
  }

  private suspend fun HttpClient.createLogbooks(vararg names: String) = names.forEach {
    assertEquals(HttpStatusCode.Created, createLogbook("""{"name":"$it"}""").status)
  }

  private suspend fun pagesForwardAndBack(client: HttpClient) {
    val first = client.listLogbooks("?limit=2")
    assertEquals(ListPage(listOf("L5", "L4"), first.ids, hasMore = true), first)
    val second = client.listLogbooks("?limit=2&starting_after=${first.ids.last()}")
    assertEquals(ListPage(listOf("L3", "L2"), second.ids, hasMore = true), second)
    val third = client.listLogbooks("?limit=2&starting_after=${second.ids.last()}")
    assertEquals(ListPage(listOf("L1"), third.ids, hasMore = false), third)

    assertEquals(second, client.listLogbooks("?limit=2&ending_before=${third.ids.first()}"))
    assertEquals(first.copy(hasMore = false), client.listLogbooks("?limit=2&ending_before=${second.ids.first()}"))
    assertEquals(listOf("L5", "L4", "L3", "L2", "L1"), client.listLogbooks().names)
  }

  @Test
  fun `the list pages forward and back, newest first`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    assertEquals(ListPage(emptyList(), emptyList(), hasMore = false), client.listLogbooks())
    client.createLogbooks("L1", "L2", "L3", "L4", "L5")
    pagesForwardAndBack(client)
  }

  @Test
  fun `logbooks with the same created_at keep their order across pages`() = testApplication {
    application { apiTestModule(db.database) }
    val name = newUserName()
    val client = signedIn(name)
    client.createLogbooks("L1", "L2", "L3", "L4", "L5")
    val user = checkNotNull(SqlDelightUserRepository(db.database).findByGoogleSubject("dev:$name"))
    db.execute("UPDATE logbooks SET created_at = '2026-12-01T00:00:00Z' WHERE user_id = ${user.id}")
    pagesForwardAndBack(client)
  }

  @Test
  fun `the list shows only the caller's logbooks`() = testApplication {
    application { apiTestModule(db.database) }
    val sam = signedIn()
    val alice = signedIn()
    sam.createLogbooks("Sam 1", "Sam 2")
    alice.createLogbooks("Alice 1")
    assertEquals(listOf("Sam 2", "Sam 1"), sam.listLogbooks().names)
    assertEquals(listOf("Alice 1"), alice.listLogbooks().names)
  }

  @Test
  fun `the list rejects a bad limit or cursor`() = testApplication {
    application { apiTestModule(db.database) }
    val sam = signedIn()
    val alice = signedIn()
    sam.createLogbooks("Sam 1")
    alice.createLogbooks("Alice 1")
    val samId = sam.listLogbooks().ids.single()
    val aliceId = alice.listLogbooks().ids.single()

    suspend fun errorFor(query: String): Pair<String, String> {
      val response = sam.get("/v1/logbooks$query")
      assertEquals(HttpStatusCode.BadRequest, response.status, query)
      val error = response.json().getValue("errors").jsonArray.single().jsonObject
      return error.text("code") to error.text("pointer")
    }

    listOf("0", "101", "ten", "").forEach { assertEquals("limit_invalid" to "?limit", errorFor("?limit=$it")) }
    assertEquals("cursor_invalid" to "?starting_after", errorFor("?starting_after=$aliceId"))
    assertEquals("cursor_invalid" to "?ending_before", errorFor("?ending_before=${samId.lowercase()}"))
    assertEquals("cursor_invalid" to "?starting_after", errorFor("?starting_after=tx_${samId.removePrefix("lb_")}"))
    assertEquals("cursor_invalid" to "?ending_before", errorFor("?starting_after=$samId&ending_before=$samId"))
    assertEquals(ListPage(emptyList(), emptyList(), hasMore = false), sam.listLogbooks("?limit=100&starting_after=$samId"))
  }

  private suspend fun HttpClient.renameLogbook(id: String, body: String): HttpResponse =
    patch("/v1/logbooks/$id") {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  @Test
  fun `rename changes the name and moves updated_at`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createLogbook("""{"name":"Toyota Sienna"}""").json()

    val response = client.renameLogbook(created.text("id"), """{"name":"Honda Odyssey"}""")
    assertEquals(HttpStatusCode.OK, response.status)
    val renamed = response.json()
    assertEquals(created.keys, renamed.keys)
    assertEquals("Honda Odyssey", renamed.text("name"))
    assertEquals(created.text("id"), renamed.text("id"))
    assertEquals(created.text("created_at"), renamed.text("created_at"))
    assertEquals(true, renamed.getValue("is_default").jsonPrimitive.boolean)
    assertTrue(Instant.parse(renamed.text("updated_at")) > Instant.parse(created.text("updated_at")))
    assertEquals(listOf("Honda Odyssey"), client.listLogbooks().names)
  }

  @Test
  fun `a rename to the same name writes nothing`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val created = client.createLogbook("""{"name":"Toyota Sienna"}""").json()

    val response = client.renameLogbook(created.text("id"), """{"name":"Toyota Sienna"}""")
    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals(created, response.json())
  }

  @Test
  fun `rename finds only the caller's own logbook`() = testApplication {
    application { apiTestModule(db.database) }
    val sam = signedIn()
    val alice = signedIn()
    val samsId = sam.createLogbook("""{"name":"Toyota Sienna"}""").json().text("id")

    listOf(samsId, PublicId(42).toApiId(IdPrefix.LOGBOOK)).forEach { id ->
      val response = alice.renameLogbook(id, """{"name":"Mine now"}""")
      assertEquals(HttpStatusCode.NotFound, response.status, id)
      assertEquals("not_found", response.json().text("code"))
    }
    assertEquals(listOf("Toyota Sienna"), sam.listLogbooks().names)
    assertEquals(HttpStatusCode.Unauthorized, client.renameLogbook(samsId, """{"name":"x"}""").status)
  }

  @Test
  fun `rename rejects a bad id and a bad body`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val id = client.createLogbook("""{"name":"Toyota Sienna"}""").json().text("id")

    listOf(id.lowercase(), "tx_" + id.removePrefix("lb_"), "lb_nope").forEach { badId ->
      val response = client.renameLogbook(badId, """{"name":"x"}""")
      assertEquals(HttpStatusCode.BadRequest, response.status, badId)
      assertEquals("id_invalid", response.json().text("code"), badId)
    }

    val response = client.renameLogbook(id, """{"is_default":false,"colour":"red"}""")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    val errors = response.json().getValue("errors").jsonArray.map { it.jsonObject.text("code") to it.jsonObject.text("pointer") }
    assertEquals(
      listOf("field_read_only" to "#/is_default", "field_unknown" to "#/colour", "field_required" to "#/name"),
      errors,
    )
  }

  @Test
  fun `creates at the same moment make exactly one default`() = runBlocking {
    val user =
      SqlDelightUserRepository(db.database).create(NewUser("google-${UUID.randomUUID()}", "${UUID.randomUUID()}@example.com", "Sam"))
    val repository = ExposedLogbookRepository()

    val created = (1..8).map { async(Dispatchers.IO) { repository.create(NewLogbook(user.id, "Logbook $it")) } }.awaitAll()

    assertEquals(1, created.count { it.isDefault }, created.toString())
  }
}
