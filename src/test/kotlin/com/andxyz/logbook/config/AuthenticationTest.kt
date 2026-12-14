package com.andxyz.logbook.config

import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.apitokens.ApiToken
import com.andxyz.logbook.slices.apitokens.ApiTokenRepository
import com.andxyz.logbook.slices.apitokens.ApiTokenText
import com.andxyz.logbook.slices.apitokens.IssuedApiToken
import com.andxyz.logbook.slices.apitokens.apiTokenRoutes
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.signedInAs
import com.andxyz.logbook.testing.text
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The caller provider with a fake token lookup, so it runs without Docker. */
class AuthenticationTest {
  private val goodToken = ApiTokenText.generate()
  private val tokenCaller = Caller(7, AuthMethod.TOKEN, "tok_0000000000009")
  private val lookups = mutableListOf<String>()

  private val findTokenCaller: suspend (String) -> Caller? = { token ->
    lookups += token
    if (token == goodToken) tokenCaller else null
  }

  private object NoApiTokens : ApiTokenRepository {
    override suspend fun create(userId: Long, name: String, expiresAt: Instant): IssuedApiToken = error("not used")

    override suspend fun findCaller(token: String): Caller = error("not used")

    override suspend fun list(userId: Long, limit: Int, cursor: PageCursor?): Page<ApiToken> = error("not used")

    override suspend fun delete(userId: Long, publicId: PublicId): Boolean = error("not used")
  }

  private fun ApplicationTestBuilder.app(lookup: suspend (String) -> Caller? = findTokenCaller) = application {
    routeTestModule(lookup) {
      get("/whoami") { call.respondText("${call.caller.userId} ${call.caller.method.logValue} ${call.caller.apiTokenId}") }
      apiTokenRoutes(NoApiTokens)
    }
  }

  private suspend fun HttpClient.whoAmI(authorization: String? = null): HttpResponse =
    get("/v1/whoami") { authorization?.let { header(HttpHeaders.Authorization, it) } }

  @Test
  fun `no credential is 401 with a bearer challenge and no error`() = testApplication {
    app()
    val response = client.whoAmI()
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("Bearer realm=\"logbook\"", response.headers[HttpHeaders.WWWAuthenticate])
    val problem = response.json()
    assertEquals("unauthenticated", problem.text("code"))
    assertEquals("Authentication is required", problem.text("title"))
    assertFalse("detail" in problem)
  }

  @Test
  fun `a good token is the user of the token`() = testApplication {
    app()
    val response = client.whoAmI("Bearer $goodToken")
    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals("7 token tok_0000000000009", response.bodyAsText())
  }

  @Test
  fun `the scheme is case-insensitive`() = testApplication {
    app()
    assertEquals(HttpStatusCode.OK, client.whoAmI("bearer $goodToken").status)
  }

  @Test
  fun `a session is the user of the session`() = testApplication {
    app()
    assertEquals("42 session null", signedInAs(42).whoAmI().bodyAsText())
  }

  @Test
  fun `an unknown token is 401 with invalid_token`() = testApplication {
    app()
    val response = client.whoAmI("Bearer ${ApiTokenText.generate()}")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("Bearer realm=\"logbook\", error=\"invalid_token\"", response.headers[HttpHeaders.WWWAuthenticate])
    val problem = response.json()
    assertEquals("unauthenticated", problem.text("code"))
    assertEquals("The API token is not valid or has expired", problem.text("detail"))
  }

  @Test
  fun `a good token with the cookie of another user acts as the user of the token`() = testApplication {
    app()
    assertEquals("7 token tok_0000000000009", signedInAs(42).whoAmI("Bearer $goodToken").bodyAsText())
  }

  @Test
  fun `a wrong token with a good cookie is 401, because the cookie is not read`() = testApplication {
    app()
    val response = signedInAs(42).whoAmI("Bearer ${ApiTokenText.generate()}")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("Bearer realm=\"logbook\", error=\"invalid_token\"", response.headers[HttpHeaders.WWWAuthenticate])
  }

  @Test
  fun `a header that is not Bearer and one token is 401 with no lookup`() = testApplication {
    app()
    val client = signedInAs(42)
    listOf(goodToken, "Basic dXNlcjpwYXNz", "Bearer", "Bearer ", "Bearer $goodToken extra", "Bearer  $goodToken", "Token $goodToken")
      .forEach { header ->
        val response = client.whoAmI(header)
        assertEquals(HttpStatusCode.Unauthorized, response.status, header)
        assertEquals("unauthenticated", response.json().text("code"), header)
      }
    assertEquals(emptyList(), lookups)
  }

  @Test
  fun `a lookup that throws is 500, never 401`() = testApplication {
    app { error("the database is down") }
    val response = client.whoAmI("Bearer $goodToken")
    assertEquals(HttpStatusCode.InternalServerError, response.status)
    assertEquals("internal_error", response.json().text("code"))
  }

  @Test
  fun `a good token on the token list and revoke is 403 session_scope`() = testApplication {
    app()
    val list = client.get("/v1/api_tokens") { header(HttpHeaders.Authorization, "Bearer $goodToken") }
    assertEquals(HttpStatusCode.Forbidden, list.status)
    assertEquals("session_scope", list.json().text("code"))
    val delete = client.delete("/v1/api_tokens/tok_0000000000009") { header(HttpHeaders.Authorization, "Bearer $goodToken") }
    assertEquals(HttpStatusCode.Forbidden, delete.status)
    assertEquals("session_scope", delete.json().text("code"))
  }

  @Test
  fun `a good token on the token create is 403 session_scope`() = testApplication {
    app()
    val response =
      client.post("/v1/api_tokens") {
        header(HttpHeaders.Authorization, "Bearer $goodToken")
        contentType(ContentType.Application.Json)
        setBody("""{"name":"Second token"}""")
      }
    assertEquals(HttpStatusCode.Forbidden, response.status)
    assertEquals("session_scope", response.json().text("code"))
    assertEquals(HttpStatusCode.BadRequest, signedInAs(42).sendJson(HttpMethod.Post, "/v1/api_tokens", "{}").status)
  }
}
