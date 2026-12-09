package com.andxyz.logbook.slices.tags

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
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class TagApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private fun newUserName() = "u-" + UUID.randomUUID().toString().take(8)

  private suspend fun ApplicationTestBuilder.signedIn(user: String = newUserName()): HttpClient = cookieClient().also { it.devLogin(user) }

  private suspend fun HttpClient.createTag(body: String): HttpResponse =
    post("/v1/tags") {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  private suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

  private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

  @Test
  fun `create needs a session`() = testApplication {
    application { apiTestModule(db.database) }
    val response = client.createTag("""{"name":"Boat trailer"}""")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `create returns the user's own tag`() = testApplication {
    application { apiTestModule(db.database) }
    val response = signedIn().createTag("""{"name":"Boat trailer"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    val tag = response.json()
    assertEquals(setOf("id", "object", "name", "is_global_tag", "created_at", "updated_at"), tag.keys)
    assertTrue(Regex("^tag_[0-9A-Z]{13}$").matches(tag.text("id")), tag.text("id"))
    assertEquals("tag", tag.text("object"))
    assertEquals("Boat trailer", tag.text("name"))
    assertEquals(false, tag.getValue("is_global_tag").jsonPrimitive.boolean)
    assertTrue(tag.text("created_at").endsWith("Z"), tag.text("created_at"))
  }

  @Test
  fun `a name is taken by the same user in any case, and by a global tag`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    assertEquals(HttpStatusCode.Created, client.createTag("""{"name":"Boat trailer"}""").status)

    val again = client.createTag("""{"name":"BOAT TRAILER"}""")
    assertEquals(HttpStatusCode.Conflict, again.status)
    assertEquals("tag_name_taken", again.json().text("code"))
    assertEquals("tag_name_taken", client.createTag("""{"name":"car"}""").json().text("code"))
    assertEquals(HttpStatusCode.Created, signedIn().createTag("""{"name":"Boat trailer"}""").status)
  }

  @Test
  fun `a bad name lists every error`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val response = client.createTag("""{"nmae":"x","is_global_tag":true}""")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    val codes = response.json().getValue("errors").jsonArray.map { it.jsonObject.text("code") }
    assertEquals(listOf("field_unknown", "field_unknown", "field_required"), codes)
    assertEquals(
      "too_long",
      client.createTag("""{"name":"${"x".repeat(51)}"}""").json().getValue("errors").jsonArray[0].jsonObject.text("code"),
    )
    assertEquals("name_invalid", client.createTag("""{"name":"   "}""").json().getValue("errors").jsonArray[0].jsonObject.text("code"))
  }
}
