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
}
