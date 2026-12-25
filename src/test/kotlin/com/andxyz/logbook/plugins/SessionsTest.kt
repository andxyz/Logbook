package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.AuthMethod
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.routes.logoutRoute
import com.andxyz.logbook.slices.apitokens.ApiTokenText
import com.andxyz.logbook.testing.apiTestConfig
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.text
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

/** The session cookie as raw headers, so each test decides which session ID it sends. */
class SessionsTest {
  private val token = ApiTokenText.generate()

  private fun ApplicationTestBuilder.app() = application {
    routeTestModule(findTokenCaller = { if (it == token) Caller(7, AuthMethod.TOKEN, "tok_0000000000009") else null }) {
      get("/whoami") { call.respondText(call.userId.toString()) }
      logoutRoute()
    }
  }

  private fun HttpRequestBuilder.session(id: String) = header(HttpHeaders.Cookie, "$SESSION_COOKIE=$id")

  private fun HttpResponse.sessionCookie(): Cookie? =
    headers.getAll(HttpHeaders.SetCookie).orEmpty().map(::parseServerSetCookieHeader).singleOrNull { it.name == SESSION_COOKIE }

  private suspend fun ApplicationTestBuilder.login(userId: Long, oldId: String? = null): String {
    val response = client.post("/test/login/$userId") { oldId?.let { session(it) } }
    return checkNotNull(response.sessionCookie()).value
  }

  private suspend fun ApplicationTestBuilder.whoAmI(id: String): String {
    val response = client.get("/v1/whoami") { session(id) }
    return if (response.status == HttpStatusCode.OK) response.bodyAsText() else response.status.value.toString()
  }

  @Test
  fun `a login gets a new session id, and the session before it ends`() = testApplication {
    app()
    val first = login(1)
    assertEquals("1", whoAmI(first))
    val second = login(2, oldId = first)
    assertNotEquals(first, second)
    assertEquals("2", whoAmI(second))
    assertEquals("401", whoAmI(first))
  }

  @Test
  fun `a login does not use an id that the browser sent`() = testApplication {
    app()
    val id = login(1, oldId = "planted")
    assertNotEquals("planted", id)
    assertEquals("401", whoAmI("planted"))
  }

  @Test
  fun `a logout ends the session and clears the cookie`() = testApplication {
    app()
    val id = login(1)
    val response = client.post("/v1/auth/logout") { session(id) }
    assertEquals(HttpStatusCode.NoContent, response.status)
    val cleared = checkNotNull(response.sessionCookie())
    assertEquals("", cleared.value)
    assertEquals(0, cleared.maxAge)
    assertEquals("401", whoAmI(id))
    assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/auth/logout") { session(id) }.status)
  }

  @Test
  fun `a logout takes the cookie only`() = testApplication {
    app()
    assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/auth/logout").status)
    val response = client.post("/v1/auth/logout") { header(HttpHeaders.Authorization, "Bearer $token") }
    assertEquals(HttpStatusCode.Forbidden, response.status)
    assertEquals("session_scope", response.json().text("code"))
  }

  @Test
  fun `the cookie ends 8 hours after the login, and a request does not extend it`() = testApplication {
    app()
    assertEquals(8.hours, apiTestConfig.sessions.ttl)
    val login = client.post("/test/login/1")
    val cookie = checkNotNull(login.sessionCookie())
    assertEquals(8.hours.inWholeSeconds.toInt(), cookie.maxAge)
    assertNull(client.get("/v1/whoami") { session(cookie.value) }.sessionCookie())
  }

  @Test
  fun `only a cookie with exactly our name is a session`() = testApplication {
    app()
    val id = login(1)
    suspend fun status(cookies: String) = client.get("/v1/whoami") { header(HttpHeaders.Cookie, cookies) }.status
    listOf("$SESSION_COOKIE=$id", "theme=dark; $SESSION_COOKIE=$id", "a=b;$SESSION_COOKIE=$id;c=d").forEach {
      assertEquals(HttpStatusCode.OK, status(it), it)
    }
    listOf(
        ",$SESSION_COOKIE=$id",
        " $SESSION_COOKIE=$id",
        "$SESSION_COOKIE =$id",
        "x$SESSION_COOKIE=$id",
        "${SESSION_COOKIE.lowercase()}=$id",
        "$SESSION_COOKIE=$id; $SESSION_COOKIE=other",
        SESSION_COOKIE,
      )
      .forEach { assertEquals(HttpStatusCode.Unauthorized, status(it), it) }
  }

  @Test
  fun `a session from another version of the app still loads`() {
    assertEquals(UserSession(42, authenticatedAt = 0), userSessionSerializer.deserialize("""{"userId":42}"""))
    assertEquals(
      UserSession(42, 1_797_000_000),
      userSessionSerializer.deserialize("""{"userId":42,"authenticatedAt":1797000000,"new":"x"}"""),
    )
    assertContains(userSessionSerializer.serialize(UserSession(42, 1_797_000_000)), "\"authenticatedAt\":1797000000")
  }
}
