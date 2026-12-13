package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.testing.text
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class ApiTokenApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private suspend fun ApplicationTestBuilder.signedIn(): HttpClient =
    cookieClient().also { it.devLogin("u-" + UUID.randomUUID().toString().take(8)) }

  private suspend fun HttpClient.createApiToken(body: String = """{"name":"Home script"}"""): HttpResponse =
    sendJson(HttpMethod.Post, "/v1/api_tokens", body)

  @Test
  fun `create needs a session`() = testApplication {
    application { apiTestModule(db.database) }
    val response = client.createApiToken()
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `create returns the token one time and stores only its hash`() = testApplication {
    application { apiTestModule(db.database) }
    val before = Instant.now()
    val response = signedIn().createApiToken()
    assertEquals(HttpStatusCode.Created, response.status)
    assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
    val json = response.json()
    assertEquals(setOf("id", "object", "name", "token_hint", "expires_at", "created_at", "token"), json.keys)
    val token = json.text("token")
    assertTrue(Regex("^logbook_pat_[0-9a-f]{64}$").matches(token), token)
    assertEquals(token.takeLast(4), json.text("token_hint"))
    val expiresAt = Instant.parse(json.text("expires_at"))
    assertTrue(expiresAt >= before.plus(Duration.ofDays(90)) && expiresAt <= Instant.now().plus(Duration.ofDays(90)), "$expiresAt")

    val publicId = assertNotNull(PublicId.parseApiId(IdPrefix.API_TOKEN, json.text("id")))
    val stored = db.query("SELECT token_hash || ' ' || token_last4 FROM api_tokens WHERE public_id = ${publicId.value}")
    assertEquals(listOf("${ApiTokenText.hashOf(token)} ${token.takeLast(4)}"), stored)
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM api_tokens WHERE token_hash = '$token' OR name = '$token'"))
  }

  private suspend fun HttpClient.createLogbook(name: String): String =
    sendJson(HttpMethod.Post, "/v1/logbooks", """{"name":"$name"}""").json().text("id")

  private suspend fun HttpClient.getWithToken(path: String, token: String): HttpResponse =
    get(path) { header(HttpHeaders.Authorization, "Bearer $token") }

  @Test
  fun `a token reads the logbooks of its user and not of another user`() = testApplication {
    application { apiTestModule(db.database) }
    val sam = signedIn()
    val samsLogbook = sam.createLogbook("Toyota Sienna")
    val token = sam.createApiToken().json().text("token")
    val alicesLogbook = signedIn().createLogbook("Bike")

    val list = client.getWithToken("/v1/logbooks", token)
    assertEquals(HttpStatusCode.OK, list.status)
    assertEquals(listOf(samsLogbook), list.json().getValue("data").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
    assertEquals(HttpStatusCode.NotFound, client.getWithToken("/v1/logbooks/$alicesLogbook/tags", token).status)
  }

  @Test
  fun `an expired token is 401`() = testApplication {
    application { apiTestModule(db.database) }
    val created = signedIn().createApiToken().json()
    val publicId = assertNotNull(PublicId.parseApiId(IdPrefix.API_TOKEN, created.text("id")))
    db.execute("UPDATE api_tokens SET expires_at = now() - interval '1 second' WHERE public_id = ${publicId.value}")
    val response = client.getWithToken("/v1/logbooks", created.text("token"))
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertTrue("invalid_token" in response.headers[HttpHeaders.WWWAuthenticate].orEmpty())
  }

  @Test
  fun `a token cannot create a token`() = testApplication {
    application { apiTestModule(db.database) }
    val token = signedIn().createApiToken().json().text("token")
    val response =
      client.post("/v1/api_tokens") {
        header(HttpHeaders.Authorization, "Bearer $token")
        contentType(ContentType.Application.Json)
        setBody("""{"name":"Second token"}""")
      }
    assertEquals(HttpStatusCode.Forbidden, response.status)
    assertEquals("session_scope", response.json().text("code"))
  }
}
