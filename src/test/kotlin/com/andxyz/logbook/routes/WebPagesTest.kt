package com.andxyz.logbook.routes

import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.OpenApiSettings
import com.andxyz.logbook.config.WebPagesSettings
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureOpenApi
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.db.appDatabase
import com.andxyz.logbook.plugins.configureMonitoring
import com.andxyz.logbook.plugins.configureSessions
import com.andxyz.logbook.testing.apiTestConfig
import com.andxyz.logbook.testing.testGoogleLogin
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.testing.*
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import org.postgresql.ds.PGSimpleDataSource

class WebPagesTest {
  @TempDir lateinit var webDir: File

  private val immutable = "public, max-age=31536000, immutable"
  private val pagePolicy = "frame-ancestors 'none'; base-uri 'none'; object-src 'none'; form-action 'self'"
  private val wwwHost = "www.logbook.localhost:11443"

  @BeforeTest
  fun writeBuild() {
    write("www/index.html", page("www-home"))
    write("www/about.html", page("www-about"))
    write("www/404.html", page("www-not-found"))
    write("www/robots.txt", "User-agent: *\nAllow: /\n")
    write("www/_app/immutable/www.js", "www()")
    write("app/200.html", page("app-shell"))
    write("app/login.html", page("app-login"))
    write("app/robots.txt", "User-agent: *\nDisallow: /\n")
    write("app/_app/immutable/app.js", "app()")
    write("app/_app/version.json", """{"version":"1"}""")
    write("admin/200.html", page("admin-shell"))
    write("admin/_app/immutable/admin.js", "admin()")
    write("secret.txt", "outside every SvelteKit app")
    write("app/_app/immutable/app.js.br", "app-as-brotli")
    write("app/_app/immutable/app.js.gz", "app-as-gzip")
    write("app/login.html.br", "login-as-brotli")
  }

  private fun write(path: String, text: String) = webDir.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

  private fun page(name: String) = "<!doctype html><title>$name</title>"

  private fun Application.pagesModule(staticFilesDir: String, docsDir: File? = null) {
    configureSerialization()
    configureHttp()
    configureMonitoring(apiTestConfig.datadog)
    configureSessions(apiTestConfig.sessions, apiTestConfig.redis)
    configureAuthentication { null }
    if (docsDir != null) configureOpenApi(OpenApiSettings(docsDir.path, docsEnabled = true), devLoginEnabled = true)
    configureRouting(
      Repositories(appDatabase(PGSimpleDataSource())),
      testGoogleLogin(),
      devLoginEnabled = true,
    ) // no test here runs a query
    configureWebPages(WebPagesSettings(staticFilesDir))
  }

  private fun pagesTest(staticFilesDir: String = webDir.path, block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
    application { pagesModule(staticFilesDir) }
    block()
  }

  private suspend fun ApplicationTestBuilder.onWww(path: String) = client.get(path) { header(HttpHeaders.Host, wwwHost) }

  private suspend fun assertProblem(response: HttpResponse, status: HttpStatusCode, code: String) {
    val url = response.request.url.toString()
    assertEquals(status, response.status, url)
    assertEquals(ContentType.Application.ProblemJson, response.contentType()?.withoutParameters(), url)
    assertEquals(code, AppJson.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("code").jsonPrimitive.content, url)
  }

  private suspend fun assertNotFound(response: HttpResponse) = assertProblem(response, HttpStatusCode.NotFound, "not_found")

  private suspend fun assertPage(response: HttpResponse, name: String, status: HttpStatusCode = HttpStatusCode.OK) {
    val url = response.request.url.toString()
    assertEquals(status, response.status, url)
    assertEquals(ContentType.Text.Html, response.contentType()?.withoutParameters(), url)
    assertEquals(page(name), response.bodyAsText(), url)
    assertEquals("no-cache", response.headers[HttpHeaders.CacheControl], url)
    assertEquals(pagePolicy, response.headers["Content-Security-Policy"], url)
  }

  private suspend fun assertFile(response: HttpResponse, body: String, cacheControl: String) {
    val url = response.request.url.toString()
    assertEquals(HttpStatusCode.OK, response.status, url)
    assertEquals(body, response.bodyAsText(), url)
    assertEquals(cacheControl, response.headers[HttpHeaders.CacheControl], url)
    assertNull(response.headers["Content-Security-Policy"], url)
  }

  @Test
  fun `the host and the path decide the SvelteKit app`() {
    fun svelteKitApp(host: String, path: String) = svelteKitAppPath(host, path.split('/'))
    val onApp =
      mapOf(
        "/" to SvelteKitAppPath(SvelteKitApp.APP, emptyList()),
        "/andy/lb_123" to SvelteKitAppPath(SvelteKitApp.APP, listOf("andy", "lb_123")),
        "/login" to SvelteKitAppPath(SvelteKitApp.APP, listOf("login")),
        "/login/" to SvelteKitAppPath(SvelteKitApp.APP, listOf("login")),
        "/administrator" to SvelteKitAppPath(SvelteKitApp.APP, listOf("administrator")),
        "/healthy" to SvelteKitAppPath(SvelteKitApp.APP, listOf("healthy")),
        "/_app/immutable/app.js" to SvelteKitAppPath(SvelteKitApp.APP, listOf("_app", "immutable", "app.js")),
        "/admin" to SvelteKitAppPath(SvelteKitApp.ADMIN, emptyList()),
        "/admin/" to SvelteKitAppPath(SvelteKitApp.ADMIN, emptyList()),
        "/admin/users/7" to SvelteKitAppPath(SvelteKitApp.ADMIN, listOf("users", "7")),
        "/admin/_app/immutable/admin.js" to SvelteKitAppPath(SvelteKitApp.ADMIN, listOf("_app", "immutable", "admin.js")),
        "/v1" to null,
        "/v1/nope" to null,
        "/api/missing" to null,
        "/dev/login" to null,
        "/health" to null,
        "/openapi" to null,
        "/swagger" to null,
      )
    assertEquals(onApp, onApp.mapValues { (path, _) -> svelteKitApp("app.logbook.localhost", path) })
    val onWww =
      mapOf(
        "/" to SvelteKitAppPath(SvelteKitApp.WWW, emptyList()),
        "/about" to SvelteKitAppPath(SvelteKitApp.WWW, listOf("about")),
        "/admin/users" to SvelteKitAppPath(SvelteKitApp.WWW, listOf("admin", "users")),
        "/v1/nope" to null,
        "/health" to null,
      )
    assertEquals(onWww, onWww.mapValues { (path, _) -> svelteKitApp("www.logbook.localhost", path) })
  }

  @Test
  fun `a path that tries to leave the directory of the SvelteKit app is not found`() {
    val appDir = webDir.resolve("app")
    listOf(
        listOf("..", "secret.txt"),
        listOf("_app", "..", "..", "secret.txt"),
        listOf("../secret.txt"),
        listOf("..\\secret.txt"),
        listOf("."),
      )
      .forEach { segments -> assertEquals(SvelteKitAppAnswer.NotFound, svelteKitAppAnswer(appDir, segments), "$segments") }
  }

  @Test
  fun `a page path returns the shell or the prerendered page of its SvelteKit app`() = pagesTest {
    val pages =
      mapOf(
        "/" to "app-shell",
        "/andy" to "app-shell",
        "/andy/lb_123/tx_9" to "app-shell",
        "/settings?tab=profile" to "app-shell",
        "/_app" to "app-shell",
        "/login" to "app-login",
        "/login/" to "app-login",
        "/login?error=access_denied&return_to=/andy" to "app-login",
        "/admin" to "admin-shell",
        "/admin/" to "admin-shell",
        "/admin/users/7" to "admin-shell",
      )
    pages.forEach { (path, name) -> assertPage(client.get(path), name) }
  }

  @Test
  fun `the www host has its prerendered pages and its own not found page`() = pagesTest {
    assertPage(onWww("/"), "www-home")
    assertPage(onWww("/about"), "www-about")
    assertPage(onWww("/about/"), "www-about")
    assertPage(onWww("/nope"), "www-not-found", HttpStatusCode.NotFound)
    assertPage(onWww("/admin"), "www-not-found", HttpStatusCode.NotFound)
    assertFile(onWww("/robots.txt"), "User-agent: *\nAllow: /\n", "no-cache")
    assertFile(onWww("/_app/immutable/www.js"), "www()", immutable)
    assertNotFound(onWww("/v1/nope"))
  }

  @Test
  fun `login on the www host redirects to the app host and keeps the port and the query`() = testApplication {
    application { pagesModule(webDir.path) }
    val noRedirects = createClient { followRedirects = false }
    suspend fun location(host: String, path: String): String? {
      val response = noRedirects.get(path) { header(HttpHeaders.Host, host) }
      assertEquals(HttpStatusCode.Found, response.status, "$host$path")
      return response.headers[HttpHeaders.Location]
    }
    assertEquals("https://app.logbook.localhost:11443/login", location(wwwHost, "/login"))
    assertEquals("https://app.logbook.localhost:11443/login", location(wwwHost, "/login/"))
    assertEquals("https://app.logbook.localhost:11443/login?return_to=/andy", location(wwwHost, "/login?return_to=/andy"))
    assertEquals("https://app.logbook.com/login", location("www.logbook.com", "/login"))
  }

  @Test
  fun `a file comes from the directory of its SvelteKit app`() = pagesTest {
    assertFile(client.get("/_app/immutable/app.js"), "app()", immutable)
    assertFile(client.get("/admin/_app/immutable/admin.js"), "admin()", immutable)
    assertFile(client.get("/_app/version.json"), """{"version":"1"}""", "no-cache")
    assertFile(client.get("/robots.txt"), "User-agent: *\nDisallow: /\n", "no-cache")
    assertEquals(ContentType.Text.JavaScript, client.get("/_app/immutable/app.js").contentType()?.withoutParameters())
  }

  @Test
  fun `a file with a compressed copy is sent in the best encoding that the request accepts`() = pagesTest {
    suspend fun get(path: String, acceptEncoding: String?) =
      client.get(path) { if (acceptEncoding != null) header(HttpHeaders.AcceptEncoding, acceptEncoding) }
    val chunk = "/_app/immutable/app.js"
    val encodings =
      mapOf(
        "gzip, deflate, br, zstd" to ("br" to "app-as-brotli"),
        "gzip" to ("gzip" to "app-as-gzip"),
        "br;q=0, gzip" to ("gzip" to "app-as-gzip"),
        "*" to ("br" to "app-as-brotli"),
        "identity" to (null to "app()"),
        "zstd" to (null to "app()"),
        null to (null to "app()"),
      )
    encodings.forEach { (acceptEncoding, expected) ->
      val response = get(chunk, acceptEncoding)
      assertEquals(HttpStatusCode.OK, response.status, "$acceptEncoding")
      assertEquals(expected.first, response.headers[HttpHeaders.ContentEncoding], "$acceptEncoding")
      assertEquals(expected.second, response.bodyAsText(), "$acceptEncoding")
      assertEquals(HttpHeaders.AcceptEncoding, response.headers[HttpHeaders.Vary], "$acceptEncoding")
      assertEquals(ContentType.Text.JavaScript, response.contentType()?.withoutParameters(), "$acceptEncoding")
      assertEquals(immutable, response.headers[HttpHeaders.CacheControl], "$acceptEncoding")
    }

    val login = get("/login", "br")
    assertEquals("br", login.headers[HttpHeaders.ContentEncoding])
    assertEquals("login-as-brotli", login.bodyAsText())
    assertEquals(ContentType.Text.Html, login.contentType()?.withoutParameters())
    assertEquals(pagePolicy, login.headers["Content-Security-Policy"])

    val noCopy = get("/robots.txt", "br, gzip")
    assertNull(noCopy.headers[HttpHeaders.ContentEncoding])
    assertEquals("User-agent: *\nDisallow: /\n", noCopy.bodyAsText())

    val head = client.head(chunk) { header(HttpHeaders.AcceptEncoding, "br") }
    assertEquals("br", head.headers[HttpHeaders.ContentEncoding])
    assertEquals("app-as-brotli".length.toLong(), head.contentLength())

    assertNotFound(get("$chunk.br", "br"))
    assertNotFound(get("$chunk.gz", null))
  }

  @Test
  fun `a missing file is a problem and has no long cache`() = pagesTest {
    val missingChunk = client.get("/_app/immutable/nope.js")
    assertNotFound(missingChunk)
    assertNotEquals(immutable, missingChunk.headers[HttpHeaders.CacheControl])
    assertNotFound(client.get("/favicon.ico"))
    assertNotFound(client.get("/andy/report.pdf"))
    assertNotFound(client.get("/_app/immutable/admin.js"))
  }

  @Test
  fun `an html file has one address`() = pagesTest {
    assertNotFound(client.get("/login.html"))
    assertNotFound(client.get("/200.html"))
    assertNotFound(client.get("/admin/200.html"))
    assertNotFound(onWww("/index.html"))
    assertNotFound(onWww("/404.html"))
  }

  @Test
  fun `a request cannot read a file outside the directory of its SvelteKit app`() = pagesTest {
    listOf("/_app/%2e%2e/%2e%2e/secret.txt", "/admin/%2e%2e/%2e%2e/secret.txt", "/..%2fsecret.txt", "/%2e%2e/secret.txt").forEach { path ->
      val response = client.get(path)
      assertNotEquals("outside every SvelteKit app", response.bodyAsText(), path)
    }
  }

  @Test
  fun `the api answers stay the same with the pages on`(@TempDir docsDir: File) = testApplication {
    application { pagesModule(webDir.path, docsDir) }

    assertNotFound(client.get("/v1/nope"))
    assertNotFound(client.post("/v1/nope"))
    assertProblem(client.get("/v1/logbooks"), HttpStatusCode.Unauthorized, "unauthenticated")
    assertProblem(client.get("/dev/login"), HttpStatusCode.MethodNotAllowed, "method_not_allowed")
    assertNotFound(client.get("/api/missing"))
    val health = client.get("/health")
    assertEquals(HttpStatusCode.OK, health.status)
    assertEquals(ContentType.Application.Json, health.contentType()?.withoutParameters())
    val swagger = client.get("/swagger")
    assertEquals(HttpStatusCode.OK, swagger.status)
    assertNull(swagger.headers["Content-Security-Policy"], "Swagger UI loads its scripts from another host")
  }

  @Test
  fun `a head request gets the headers and no body`() = pagesTest {
    val login = client.head("/login")
    assertEquals(HttpStatusCode.OK, login.status)
    assertEquals(ContentType.Text.Html, login.contentType()?.withoutParameters())
    assertEquals(page("app-login").length.toLong(), login.contentLength())
    assertEquals("no-cache", login.headers[HttpHeaders.CacheControl])
    assertEquals("", login.bodyAsText())
    val chunk = client.head("/_app/immutable/app.js")
    assertEquals(HttpStatusCode.OK, chunk.status)
    assertEquals(immutable, chunk.headers[HttpHeaders.CacheControl])
    assertEquals("", chunk.bodyAsText())
  }

  @Test
  fun `a page path answers only get and head`() = pagesTest {
    assertNotFound(client.post("/settings"))
    assertNotFound(client.delete("/login"))
  }

  @Test
  fun `a blank directory turns the pages off`() =
    pagesTest(staticFilesDir = "") {
      assertNotFound(client.get("/login"))
      assertNotFound(client.get("/_app/immutable/app.js"))
    }

  @Test
  fun `the app starts with no build and a page is then a 404`() =
    pagesTest(staticFilesDir = webDir.resolve("no-build").path) {
      assertNotFound(client.get("/login"))
      assertNotFound(client.get("/_app/immutable/app.js"))
      assertNotFound(onWww("/"))
      assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }

  @Test
  fun `a SvelteKit app with no shell is a 404 and the other SvelteKit apps work`() = pagesTest {
    webDir.resolve("admin/200.html").delete()
    assertNotFound(client.get("/admin"))
    assertPage(client.get("/login"), "app-login")
  }

  @Test
  fun `a new build is served with no restart`() = pagesTest {
    assertPage(client.get("/login"), "app-login")
    write("app/login.html", page("second-build"))
    assertPage(client.get("/login"), "second-build")
  }

  @Test
  fun `the pages are off by default and dev reads the local build`() {
    val stubs = // staging and prod TOML have no defaults for these on purpose
      mapOf(
        "database" to mapOf("url" to "jdbc:postgresql://localhost:5432/logbook"),
        "auth" to mapOf("google_redirect_uri" to "https://app.example.com/v1/auth/google/callback"),
        "sessions" to mapOf("store" to "redis"),
        "redis" to mapOf("url" to "redis://localhost:6379"),
        "vault" to mapOf("address" to "http://localhost:8200", "token" to "token"),
      )
    val dirs = KtorEnv.entries.associateWith { AppConfig.load(it, stubs).webPages.staticFilesDir }
    assertEquals(KtorEnv.entries.associateWith { if (it == KtorEnv.DEV) "frontend/dist" else "" }, dirs)
  }
}
