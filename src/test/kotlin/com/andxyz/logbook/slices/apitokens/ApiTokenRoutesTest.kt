package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.testing.fieldErrors
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.signedInAs
import com.andxyz.logbook.testing.text
import io.ktor.http.*
import io.ktor.server.testing.*
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonObject

/** The API token routes against a fake repository: request parsing and the response shape. */
class ApiTokenRoutesTest {
  private val userId = 42L
  private val created = Instant.parse("2026-12-12T14:02:11Z")

  private class FakeApiTokens : ApiTokenRepository {
    val creates = mutableListOf<Triple<Long, String, Instant>>()

    override suspend fun create(userId: Long, name: String, expiresAt: Instant): IssuedApiToken {
      creates += Triple(userId, name, expiresAt)
      val token = ApiTokenText.generate()
      return IssuedApiToken(ApiToken(9, PublicId(9), userId, name, token.takeLast(4), expiresAt, Instant.now()), token)
    }

    override suspend fun findCaller(token: String): Caller? = null
  }

  private fun ApplicationTestBuilder.app(apiTokens: FakeApiTokens) = application { routeTestModule { apiTokenRoutes(apiTokens) } }

  private fun days(n: Long) = Instant.now().plus(Duration.ofDays(n))

  @Test
  fun `a token is the prefix and 64 lowercase hex characters, and its hash is 64 hex characters`() {
    val token = ApiTokenText.generate()
    assertTrue(Regex("^logbook_pat_[0-9a-f]{64}$").matches(token), token)
    assertEquals(76, token.length)
    assertTrue(Regex("^[0-9a-f]{64}$").matches(assertNotNull(ApiTokenText.hashOf(token))))
    assertEquals(ApiTokenText.hashOf(token), ApiTokenText.hashOf(token))
    assertNotEquals(token, ApiTokenText.generate())
  }

  @Test
  fun `a text that cannot be a token has no hash`() {
    val token = ApiTokenText.generate()
    listOf(
        "",
        token.dropLast(1),
        token + "0",
        token.replace("logbook_pat_", "logbook_xyz_"),
        token.uppercase(),
        token.dropLast(1) + "g",
      )
      .forEach { assertNull(ApiTokenText.hashOf(it), it) }
  }

  @Test
  fun `the response shape has the hint and no token, and the created shape adds the token`() {
    val token = ApiTokenText.generate()
    val apiToken = ApiToken(9, PublicId(9), userId, "Home script", token.takeLast(4), created.plus(Duration.ofDays(90)), created)
    val json = AppJson.encodeToJsonElement(ApiTokenResponse.serializer(), apiToken.toResponse()).jsonObject
    assertEquals(setOf("id", "object", "name", "token_hint", "expires_at", "created_at"), json.keys)
    assertEquals("tok_0000000000009", json.text("id"))
    assertEquals("api_token", json.text("object"))
    assertEquals(token.takeLast(4), json.text("token_hint"))
    assertEquals("2027-03-12T14:02:11Z", json.text("expires_at"))

    val issued = IssuedApiToken(apiToken, token)
    val createdJson = AppJson.encodeToJsonElement(ApiTokenCreatedResponse.serializer(), issued.toResponse()).jsonObject
    assertEquals(json.keys + "token", createdJson.keys)
    assertEquals(token, createdJson.text("token"))
    assertFalse(token in issued.toString(), "the token text must not reach a log through toString")
    assertFalse(token in issued.toResponse().toString(), "the token text must not reach a log through toString")
  }

  @Test
  fun `create defaults to 90 days and sends no-store`() = testApplication {
    val apiTokens = FakeApiTokens()
    app(apiTokens)
    val before = days(90)
    val response = signedInAs(userId).sendJson(HttpMethod.Post, "/v1/api_tokens", """{"name":"Home script"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
    val (user, name, expiresAt) = apiTokens.creates.single()
    assertEquals(userId to "Home script", user to name)
    assertTrue(expiresAt >= before && expiresAt <= days(90), "$expiresAt")
    assertTrue(response.json().text("token").startsWith("logbook_pat_"))
  }

  @Test
  fun `create takes an expires_at with an offset up to 365 days away`() = testApplication {
    val apiTokens = FakeApiTokens()
    app(apiTokens)
    val expiresAt = Instant.now().plus(Duration.ofDays(364)).toString().replace("Z", "+00:00")
    val response = signedInAs(userId).sendJson(HttpMethod.Post, "/v1/api_tokens", """{"name":"Kiosk","expires_at":"$expiresAt"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    assertEquals(Instant.parse(expiresAt.replace("+00:00", "Z")), apiTokens.creates.single().third)
  }

  @Test
  fun `each rule of a create field is a validation error`() = testApplication {
    val apiTokens = FakeApiTokens()
    app(apiTokens)
    val client = signedInAs(userId)
    val cases =
      mapOf(
        """{}""" to listOf("field_required" to "#/name"),
        """{"name":""}""" to listOf("name_invalid" to "#/name"),
        """{"name":"   "}""" to listOf("name_invalid" to "#/name"),
        """{"name":7}""" to listOf("name_invalid" to "#/name"),
        """{"name":"${"x".repeat(101)}"}""" to listOf("too_long" to "#/name"),
        """{"name":"a","expires_at":null}""" to listOf("expires_at_invalid" to "#/expires_at"),
        """{"name":"a","expires_at":"2030-01-01"}""" to listOf("expires_at_invalid" to "#/expires_at"),
        """{"name":"a","expires_at":"2030-01-01T00:00:00"}""" to listOf("expires_at_invalid" to "#/expires_at"),
        """{"name":"a","expires_at":"${days(-1)}"}""" to listOf("expires_at_invalid" to "#/expires_at"),
        """{"name":"a","expires_at":"${days(366)}"}""" to listOf("expires_at_invalid" to "#/expires_at"),
        """{"name":"a","token":"x","token_hint":"x","id":"x","object":"x","created_at":"x"}""" to
          listOf("token", "token_hint", "id", "object", "created_at").map { "field_read_only" to "#/$it" },
        """{"name":"a","scope":"all"}""" to listOf("field_unknown" to "#/scope"),
      )
    cases.forEach { (body, errors) ->
      val response = client.sendJson(HttpMethod.Post, "/v1/api_tokens", body)
      assertEquals(HttpStatusCode.BadRequest, response.status, body)
      assertEquals(errors, response.json().fieldErrors(), body)
    }
    assertEquals(emptyList(), apiTokens.creates, "an invalid body must not reach the repository")
    val longest = client.sendJson(HttpMethod.Post, "/v1/api_tokens", """{"name":"${"🔑".repeat(100)}"}""")
    assertEquals(HttpStatusCode.Created, longest.status)
  }
}
