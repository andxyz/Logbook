package com.andxyz.logbook.routes

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.CALLER_AUTH
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.plugins.SESSION_COOKIE
import com.andxyz.logbook.slices.users.SYSTEM_SEED_USER_ID
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class DevLoginTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private fun ApplicationTestBuilder.appWithWhoAmI(devLoginEnabled: Boolean = true) = application {
    apiTestModule(db.database, devLoginEnabled)
    routing { authenticate(CALLER_AUTH) { get("/whoami") { call.respondText(call.userId.toString()) } } }
  }

  @Test
  fun `no session is a 401 problem`() = testApplication {
    appWithWhoAmI()
    val response = client.get("/whoami")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals(ContentType.Application.ProblemJson, response.contentType()?.withoutParameters())
    assertContains(response.bodyAsText(), "\"code\":\"unauthenticated\"")
  }

  @Test
  fun `dev login signs in the same user each time, and a different name is a different user`() = testApplication {
    appWithWhoAmI()
    suspend fun idOf(user: String): String =
      cookieClient().run {
        devLogin(user)
        get("/whoami").bodyAsText()
      }

    assertEquals(idOf("sam"), idOf("sam"))
    assertNotEquals(idOf("sam"), idOf("alice"))
  }

  @Test
  fun `the session cookie is host-only and secure`() = testApplication {
    appWithWhoAmI()
    val setCookie = client.post("/dev/login").headers.getAll(HttpHeaders.SetCookie).orEmpty().single()
    val attributes = setCookie.split("; ")
    assertTrue(attributes.first().startsWith("$SESSION_COOKIE="), setCookie)
    assertTrue(SESSION_COOKIE.startsWith("__Host-"), "a browser enforces host-only only for the __Host- prefix")
    assertTrue(attributes.containsAll(listOf("Path=/", "Secure", "HttpOnly", "SameSite=lax")), setCookie)
    assertTrue(attributes.none { it.startsWith("Domain", ignoreCase = true) }, setCookie)
  }

  @Test
  fun `dev login rejects a bad user name`() = testApplication {
    appWithWhoAmI()
    assertEquals(HttpStatusCode.BadRequest, client.post("/dev/login?user=Not%20Valid").status)
  }

  @Test
  fun `dev login never signs in as the system seed user`() = testApplication {
    appWithWhoAmI()
    assertEquals(HttpStatusCode.BadRequest, client.post("/dev/login?user=system:seed").status)
    val id =
      cookieClient().run {
        devLogin("system")
        get("/whoami").bodyAsText()
      }
    assertNotEquals(SYSTEM_SEED_USER_ID.toString(), id)
  }

  @Test
  fun `dev login is not routed when it is off`() = testApplication {
    appWithWhoAmI(devLoginEnabled = false)
    assertEquals(HttpStatusCode.NotFound, client.post("/dev/login").status)
  }

  @Test
  fun `dev login is on in dev and test, and staging and prod refuse it`() {
    val auth = mapOf("google_redirect_uri" to "https://app.example.com/v1/auth/google/callback")
    val stubs = // staging and prod TOML have no defaults for these on purpose
      mapOf(
        "auth" to auth,
        "database" to mapOf("url" to "jdbc:postgresql://localhost:5432/logbook"),
        "sessions" to mapOf("store" to "redis"),
        "redis" to mapOf("url" to "redis://localhost:6379"),
        "vault" to mapOf("address" to "http://localhost:8200", "token" to "token"),
      )
    val enabled = KtorEnv.entries.associateWith { AppConfig.load(it, stubs).auth.devLoginEnabled }
    assertEquals(KtorEnv.entries.associateWith { it == KtorEnv.DEV || it == KtorEnv.TEST }, enabled)
    listOf(KtorEnv.STAGING, KtorEnv.PROD).forEach { env ->
      val error = assertFailsWith<IllegalStateException> { AppConfig.load(env, stubs + ("auth" to auth + ("dev_login_enabled" to "true"))) }
      assertContains(error.message.orEmpty(), "APP_AUTH_DEV_LOGIN=true is not allowed in ${env.id}")
    }
  }
}
