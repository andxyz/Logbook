package com.andxyz.logbook.routes

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.CALLER_AUTH
import com.andxyz.logbook.config.LOGIN_COOKIE
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.plugins.SESSION_COOKIE
import com.andxyz.logbook.plugins.configureMonitoring
import com.andxyz.logbook.plugins.configureSessions
import com.andxyz.logbook.slices.users.NewUser
import com.andxyz.logbook.slices.users.User
import com.andxyz.logbook.slices.users.UserRepository
import com.andxyz.logbook.testing.apiTestConfig
import com.andxyz.logbook.testing.fieldErrors
import com.andxyz.logbook.testing.googleIdToken
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.testGoogleLogin
import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.slf4j.LoggerFactory

/** The whole login in one process, with a fake Google. The browser is raw headers, so each test decides which cookies it sends. */
class GoogleLoginTest {
  private class FakeUsers : UserRepository {
    val known = mutableMapOf<String, User>()
    var signIn: (NewUser) -> User? = { user ->
      known.getOrPut(user.googleSubject) {
        User(known.size + 1L, user.publicUrlSlug, user.googleSubject, user.email, user.displayName, Instant.EPOCH, Instant.EPOCH)
      }
    }

    override suspend fun create(user: NewUser): User = error("not used")

    override suspend fun find(id: Long): User = error("not used")

    override suspend fun findByGoogleSubject(googleSubject: String): User = error("not used")

    override suspend fun signIn(user: NewUser): User? = signIn.invoke(user)
  }

  /** Answers the token request, and keeps each request. The nonce comes from the test, as it does from the browser's trip to Google. */
  private class FakeGoogle {
    var nonce = ""
    var claims: Map<String, JsonElement> = emptyMap()
    var status = HttpStatusCode.OK
    val engine = MockEngine {
      val claims =
        mapOf(
          "iss" to JsonPrimitive("https://accounts.google.com"),
          "aud" to JsonPrimitive("test-client-id"),
          "exp" to JsonPrimitive(Instant.now().epochSecond + 3600),
          "nonce" to JsonPrimitive(nonce),
          "sub" to JsonPrimitive("1001"),
          "hd" to JsonPrimitive("andxyz.com"),
          "email" to JsonPrimitive("sam@andxyz.com"),
          "email_verified" to JsonPrimitive(true),
        ) + claims
      val body =
        if (status == HttpStatusCode.OK) {
          """{"access_token":"google-access-token","expires_in":3599,"token_type":"Bearer","id_token":"${googleIdToken(claims)}"}"""
        } else {
          """{"error":"invalid_client","error_description":"The text of Google"}"""
        }
      respond(body, status, headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"))
    }

    fun tokenRequests(): List<Parameters> =
      engine.requestHistory.map { request ->
        assertEquals("https://oauth2.googleapis.com/token", request.url.toString(), "the secret must not be in the URL")
        assertEquals(HttpMethod.Post, request.method)
        parseQueryString((request.body as TextContent).text)
      }
  }

  private class Start(response: HttpResponse) {
    val toGoogle: Url = Url(assertNotNull(response.headers[HttpHeaders.Location]))
    val cookie: Cookie = assertNotNull(response.cookie(LOGIN_COOKIE))
    val state: String = assertNotNull(toGoogle.parameters["state"])
  }

  private val users = FakeUsers()
  private val google = FakeGoogle()

  private fun loginTest(block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
    application {
      configureSerialization()
      configureHttp()
      configureMonitoring(apiTestConfig.datadog)
      configureSessions(apiTestConfig.sessions, apiTestConfig.redis)
      configureAuthentication { null }
      val login = testGoogleLogin(google.engine)
      routing {
        route("/v1") {
          googleLoginRoutes(login, users)
          authenticate(CALLER_AUTH) { get("/whoami") { call.respondText(call.userId.toString()) } }
        }
      }
    }
    block(createClient { followRedirects = false })
  }

  private suspend fun HttpClient.start(query: String = ""): Start = Start(get("/v1/auth/google/start$query"))

  private suspend fun HttpClient.callback(query: String, vararg cookies: Pair<String, String>): HttpResponse =
    get("/v1/auth/google/callback$query") {
      if (cookies.isNotEmpty()) header(HttpHeaders.Cookie, cookies.joinToString("; ") { (name, value) -> "$name=$value" })
    }

  /** From the start to the callback, as a browser that also sends [session]. */
  private suspend fun HttpClient.login(query: String = "", session: String? = null): HttpResponse {
    val start = start(query)
    google.nonce = assertNotNull(start.toGoogle.parameters["nonce"])
    val cookies = listOfNotNull(LOGIN_COOKIE to start.cookie.value, session?.let { SESSION_COOKIE to it })
    return callback("?code=google-code&state=${start.state}", *cookies.toTypedArray())
  }

  private suspend fun HttpClient.whoAmI(session: String): String {
    val response = get("/v1/whoami") { header(HttpHeaders.Cookie, "$SESSION_COOKIE=$session") }
    return if (response.status == HttpStatusCode.OK) response.bodyAsText() else response.status.value.toString()
  }

  private fun assertRedirect(location: String, response: HttpResponse) {
    assertEquals(HttpStatusCode.Found, response.status)
    assertEquals(location, response.headers[HttpHeaders.Location])
  }

  private fun sha256(text: String): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

  private suspend fun capturedLog(block: suspend () -> Unit): String {
    val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger
    val appender = ListAppender<ILoggingEvent>().apply { start() }
    root.addAppender(appender)
    try {
      block()
    } finally {
      root.detachAppender(appender)
    }
    return appender.list.toList().joinToString("\n") { event ->
      "${event.formattedMessage} ${event.keyValuePairs.orEmpty()} ${event.mdcPropertyMap} ${event.throwableProxy?.message.orEmpty()}"
    }
  }

  @Test
  fun `a login goes to Google and comes back as a session`() = loginTest { browser ->
    val response = browser.login()
    assertRedirect("/", response)
    val session = assertNotNull(response.cookie(SESSION_COOKIE)).value
    assertEquals("1", browser.whoAmI(session))
    assertEquals(listOf("1001" to "sam@andxyz.com"), users.known.values.map { it.googleSubject to it.email })
  }

  @Test
  fun `the start sends the browser to Google with our client and the workspace domain`() = loginTest { browser ->
    val start = browser.start()
    assertEquals("https://accounts.google.com/o/oauth2/v2/auth", start.toGoogle.toString().substringBefore('?'))
    val expected =
      mapOf(
        "client_id" to "test-client-id",
        "redirect_uri" to "http://localhost/v1/auth/google/callback",
        "response_type" to "code",
        "scope" to "openid email profile",
        "hd" to "andxyz.com",
        "code_challenge_method" to "S256",
        "prompt" to "select_account",
        "login_hint" to null,
      )
    assertEquals(expected, expected.mapValues { (name, _) -> start.toGoogle.parameters[name] })
  }

  @Test
  fun `an email goes to Google as the login hint, and Google then does not ask for the account`() = loginTest { browser ->
    val withEmail = browser.start("?login_hint=andy%2Btest%40andxyz.com").toGoogle.parameters
    assertEquals("andy+test@andxyz.com" to null, withEmail["login_hint"] to withEmail["prompt"])
    val blank = browser.start("?login_hint=%20").toGoogle.parameters
    assertEquals(null to "select_account", blank["login_hint"] to blank["prompt"])
  }

  @Test
  fun `the state, the nonce and the verifier are three random values, and Google can check the verifier`() = loginTest { browser ->
    val first = browser.start()
    google.nonce = assertNotNull(first.toGoogle.parameters["nonce"])
    browser.callback("?code=google-code&state=${first.state}", LOGIN_COOKIE to first.cookie.value)
    val request = google.tokenRequests().single()
    val verifier = assertNotNull(request["code_verifier"])
    assertEquals(sha256(verifier), first.toGoogle.parameters["code_challenge"])
    assertEquals("google-code" to "test-client-secret", request["code"] to request["client_secret"])
    assertEquals("http://localhost/v1/auth/google/callback", request["redirect_uri"])

    val second = browser.start()
    val values = listOf(first.state, google.nonce, verifier, second.state, second.toGoogle.parameters["nonce"])
    assertEquals(values.size, values.toSet().size, "$values")
    values.forEach { assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(it.orEmpty()), "$it") }
    assertFalse(verifier in first.toGoogle.toString(), "only the hash of the verifier goes through the browser")
  }

  @Test
  fun `the login cookie is host-only, lives for 10 minutes and goes away after the login`() = loginTest { browser ->
    fun attributes(cookie: Cookie) =
      listOf(cookie.path, cookie.secure, cookie.httpOnly, cookie.domain, cookie.extensions["SameSite"], cookie.maxAge)
    assertEquals(listOf("/", true, true, null, "lax", 600), attributes(browser.start().cookie))
    val deleted = assertNotNull(browser.login().cookie(LOGIN_COOKIE))
    assertEquals(listOf("/", true, true, null, "lax", 0), attributes(deleted))
    assertEquals("", deleted.value)
  }

  @Test
  fun `a login opens its return_to, and a failed one keeps it`() = loginTest { browser ->
    assertRedirect("/pilot/lb_123", browser.login("?return_to=/pilot/lb_123"))
    google.status = HttpStatusCode.Unauthorized
    assertRedirect("/login?error=login_failed&return_to=/pilot/lb_123", browser.login("?return_to=/pilot/lb_123"))
  }

  @Test
  fun `a return_to that leaves the app is a 400 and sets no cookie`() = loginTest { browser ->
    listOf("//evil.example", "https://evil.example", "/pilot%0A", "/pilot%0D%0ASet-Cookie:a=b", "/%5Cevil.example", "", "pilot").forEach {
      val response = browser.get("/v1/auth/google/start?return_to=$it")
      assertEquals(HttpStatusCode.BadRequest, response.status, it)
      assertEquals(listOf("field_invalid" to "?return_to"), response.json().fieldErrors(), it)
      assertNull(response.headers[HttpHeaders.SetCookie], it)
    }
    val longHint = browser.get("/v1/auth/google/start?login_hint=${"a".repeat(321)}")
    assertEquals(listOf("too_long" to "?login_hint"), longHint.json().fieldErrors())
  }

  @Test
  fun `a return_to that changed in the cookie is not used`() = loginTest { browser ->
    val start = browser.start("?return_to=/pilot")
    google.nonce = assertNotNull(start.toGoogle.parameters["nonce"])
    val changed = start.cookie.value.replace("/pilot", "//evil")
    assertRedirect("/", browser.callback("?code=google-code&state=${start.state}", LOGIN_COOKIE to changed))
  }

  @Test
  fun `a callback that this browser did not start calls nothing and keeps the session and the cookie`() = loginTest { browser ->
    val session = assertNotNull(browser.login().cookie(SESSION_COOKIE)).value
    val calls = google.engine.requestHistory.size
    val start = browser.start()
    val cookie = LOGIN_COOKIE to start.cookie.value
    val noState = LOGIN_COOKIE to start.cookie.value.replaceBefore('.', "")
    val cases =
      listOf(
        browser.callback("?code=c&state=${start.state}", SESSION_COOKIE to session),
        browser.callback("?code=c&state=", SESSION_COOKIE to session, cookie),
        browser.callback("?code=c&state=", SESSION_COOKIE to session, noState),
        browser.callback("?code=c&state=wrong", SESSION_COOKIE to session, cookie),
        browser.callback("?code=c", SESSION_COOKIE to session, cookie),
        browser.callback("?state=${start.state}", SESSION_COOKIE to session, cookie),
        browser.callback("", SESSION_COOKIE to session, cookie),
        browser.callback("?error=access_denied&state=wrong", SESSION_COOKIE to session, cookie),
        browser.callback("?error=access_denied", SESSION_COOKIE to session),
      )
    cases.forEachIndexed { case, response ->
      assertRedirect("/login?error=login_failed", response)
      assertNull(response.headers[HttpHeaders.SetCookie], "case $case")
    }
    assertEquals(calls, google.engine.requestHistory.size)
    assertEquals("1", browser.whoAmI(session))
  }

  @Test
  fun `the same callback works once, because the browser then has no login cookie`() = loginTest { browser ->
    val start = browser.start()
    google.nonce = assertNotNull(start.toGoogle.parameters["nonce"])
    val query = "?code=google-code&state=${start.state}"
    assertRedirect("/", browser.callback(query, LOGIN_COOKIE to start.cookie.value))
    assertRedirect("/login?error=login_failed", browser.callback(query))
    assertEquals(1, google.engine.requestHistory.size)
  }

  @Test
  fun `a start in the form of a callback is a 400 and calls nothing`() = loginTest { browser ->
    val start = browser.start()
    listOf("?code=c&state=${start.state}", "?code=c", "?error=access_denied").forEach { query ->
      val response = browser.get("/v1/auth/google/start$query") { header(HttpHeaders.Cookie, "$LOGIN_COOKIE=${start.cookie.value}") }
      assertEquals(HttpStatusCode.BadRequest, response.status, query)
      assertNull(response.headers[HttpHeaders.SetCookie], query)
    }
    assertEquals(0, google.engine.requestHistory.size)
  }

  @Test
  fun `a login as another user ends the session of the first user`() = loginTest { browser ->
    val first = assertNotNull(browser.login().cookie(SESSION_COOKIE)).value
    google.claims = mapOf("sub" to JsonPrimitive("1002"), "email" to JsonPrimitive("lee@andxyz.com"))
    val second = assertNotNull(browser.login(session = first).cookie(SESSION_COOKIE)).value
    assertEquals("2", browser.whoAmI(second))
    assertEquals("401", browser.whoAmI(first))
  }

  @Test
  fun `each failure opens the login page with a fixed code and logs its reason`() = loginTest { browser ->
    suspend fun assertFailure(error: String, reason: String, response: suspend () -> HttpResponse) {
      val log = capturedLog {
        val failed = response()
        assertRedirect("/login?error=$error", failed)
        assertNull(failed.cookie(SESSION_COOKIE), reason)
      }
      assertContains(log, "login.reason=\"$reason\"")
    }
    suspend fun cancelled(error: String): HttpResponse {
      val start = browser.start()
      return browser.callback("?error=$error&state=${start.state}", LOGIN_COOKIE to start.cookie.value)
    }
    assertFailure("login_failed", "cancelled") { cancelled("access_denied") }
    assertFailure("login_failed", "google_error") { cancelled("server_error") }
    assertFailure("login_failed", "no_code") { browser.callback("") }
    assertFailure("login_failed", "no_login_cookie") { browser.callback("?code=c&state=s") }
    assertFailure("login_failed", "state_mismatch") { browser.callback("?code=c&state=s", LOGIN_COOKIE to browser.start().cookie.value) }

    google.claims = mapOf("hd" to JsonPrimitive("evil-andxyz.com"))
    assertFailure("account_not_allowed", "domain_not_allowed") { browser.login() }
    google.claims = mapOf("nonce" to JsonPrimitive("of-another-login"))
    assertFailure("login_failed", "nonce_mismatch") { browser.login() }
    google.claims = emptyMap()
    users.signIn = { null }
    assertFailure("account_not_allowed", "email_taken") { browser.login() }
    users.signIn = { error("the database is down") }
    assertFailure("login_failed", "unexpected_error") { browser.login() }
    google.status = HttpStatusCode.Unauthorized
    assertFailure("login_failed", "token_request_failed") { browser.login() }
  }

  @Test
  fun `the log has no code, token, secret or session id`() = loginTest { browser ->
    val secrets = mutableListOf("google-code", "google-access-token", "test-client-secret", "eyJ", "The text of Google")
    val log = capturedLog {
      val start = browser.start("?login_hint=sam%40andxyz.com")
      secrets += start.cookie.value.split('.').filter { it.isNotEmpty() }
      secrets += assertNotNull(browser.login().cookie(SESSION_COOKIE)).value
      google.status = HttpStatusCode.BadRequest
      browser.login()
      google.status = HttpStatusCode.OK
      google.claims = mapOf("hd" to JsonPrimitive("evil-andxyz.com"))
      browser.login()
      browser.callback("?error=text-from-the-url&error_description=more-text&state=text-state")
    }
    assertContains(log, "Signed in [user.id=\"1\"]")
    assertContains(log, "GET /v1/auth/google/callback 302")
    (secrets + listOf("text-from-the-url", "more-text", "text-state", "evil-andxyz.com", "sam@andxyz.com")).forEach {
      assertFalse(it in log, "'$it' is in the log:\n$log")
    }
  }
}

private fun HttpResponse.cookie(name: String): Cookie? =
  headers.getAll(HttpHeaders.SetCookie).orEmpty().map(::parseServerSetCookieHeader).singleOrNull { it.name == name }
