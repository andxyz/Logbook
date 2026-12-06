package com.andxyz.logbook.logbooks

import com.andxyz.logbook.plugins.AppJson
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.users.ExposedUserRepository
import com.andxyz.logbook.users.NewUser
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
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
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.BeforeEach
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class LogbookApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db: Database by lazy { postgres.migratedDatabase() }
  }

  @BeforeEach
  fun useTestDatabase() {
    TransactionManager.defaultDatabase = db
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
    application { apiTestModule() }
    val response = client.createLogbook("""{"name":"Toyota Sienna"}""")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `create returns the logbook, and only the first logbook is the default`() = testApplication {
    application { apiTestModule() }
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
    application { apiTestModule() }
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

  @Test
  fun `creates at the same moment make exactly one default`() = runBlocking {
    val user = ExposedUserRepository().create(NewUser("google-${UUID.randomUUID()}", "${UUID.randomUUID()}@example.com", "Sam"))
    val repository = ExposedLogbookRepository()

    val created = (1..8).map { async(Dispatchers.IO) { repository.create(NewLogbook(user.id, "Logbook $it")) } }.awaitAll()

    assertEquals(1, created.count { it.isDefault }, created.toString())
  }
}
