package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.testing.fieldErrors
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.signedInAs
import com.andxyz.logbook.testing.text
import io.ktor.client.request.*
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

    var listResult: Page<ApiToken>? = Page(emptyList(), hasMore = false)
    var deleteResult = true
    val calls = mutableListOf<String>()

    override suspend fun list(userId: Long, limit: Int, cursor: PageCursor?): Page<ApiToken>? = listResult.also {
      calls += "list $userId $limit ${cursor?.direction}"
    }

    override suspend fun delete(userId: Long, publicId: PublicId): Boolean = deleteResult.also { calls += "delete $userId $publicId" }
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
  fun `create needs a login from the last 10 minutes, and the list and the revoke do not`() = testApplication {
    val apiTokens = FakeApiTokens()
    app(apiTokens)
    val body = """{"name":"Home script"}"""
    val recent = signedInAs(userId, minutesAgo = 9)
    assertEquals(HttpStatusCode.Created, recent.sendJson(HttpMethod.Post, "/v1/api_tokens", body).status)

    val old = signedInAs(userId, minutesAgo = 11)
    val refused = old.sendJson(HttpMethod.Post, "/v1/api_tokens", body)
    assertEquals(HttpStatusCode.Forbidden, refused.status)
    assertEquals("reauthentication_required", refused.json().text("code"))
    assertEquals(1, apiTokens.creates.size, "a refused create must not reach the repository")
    assertEquals(HttpStatusCode.OK, old.get("/v1/api_tokens").status)
    assertEquals(HttpStatusCode.OK, old.delete("/v1/api_tokens/tok_0000000000009").status)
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

  @Test
  fun `list answers with the list shape, and a cursor that the repository cannot find is cursor_invalid`() = testApplication {
    val token = ApiTokenText.generate()
    val apiTokens = FakeApiTokens()
    apiTokens.listResult =
      Page(listOf(ApiToken(9, PublicId(9), userId, "Home script", token.takeLast(4), created, created)), hasMore = true)
    app(apiTokens)
    val client = signedInAs(userId)
    val list = client.get("/v1/api_tokens?limit=1").json()
    assertEquals("list", list.text("object"))
    assertEquals("true", list.text("has_more"))
    assertFalse(token in list.toString())

    apiTokens.listResult = null
    val response = client.get("/v1/api_tokens?starting_after=tok_0000000000009")
    assertEquals(listOf("cursor_invalid" to "?starting_after"), response.json().fieldErrors())
    assertEquals(listOf("list 42 1 null", "list 42 25 STARTING_AFTER"), apiTokens.calls)
  }

  @Test
  fun `delete answers with the deleted shape, and an unknown token is 404`() = testApplication {
    val apiTokens = FakeApiTokens()
    app(apiTokens)
    val client = signedInAs(userId)
    val deleted = client.delete("/v1/api_tokens/tok_0000000000009")
    assertEquals(HttpStatusCode.OK, deleted.status)
    assertEquals(AppJson.parseToJsonElement("""{"id":"tok_0000000000009","object":"api_token","deleted":true}"""), deleted.json())

    apiTokens.deleteResult = false
    assertEquals(HttpStatusCode.NotFound, client.delete("/v1/api_tokens/tok_0000000000009").status)
    assertEquals(HttpStatusCode.BadRequest, client.delete("/v1/api_tokens/tag_0000000000009").status)
    assertEquals(listOf("delete 42 0000000000009", "delete 42 0000000000009"), apiTokens.calls)
  }
}
