package com.andxyz.logbook

import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.OpenApiSettings
import com.andxyz.logbook.config.SAME_ORIGIN_SERVER_URL
import com.andxyz.logbook.config.SessionStore
import com.andxyz.logbook.config.SessionsSettings
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureOpenApi
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.config.openApiSpec
import com.andxyz.logbook.db.appDatabase
import com.andxyz.logbook.plugins.configureMonitoring
import com.andxyz.logbook.plugins.configureSessions
import com.andxyz.logbook.routes.Repositories
import com.andxyz.logbook.routes.configureRouting
import com.andxyz.logbook.testing.testGoogleLogin
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.swagger.v3.parser.OpenAPIV3Parser
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import org.postgresql.ds.PGSimpleDataSource

class OpenApiRoutesTest {
  private val config = load(KtorEnv.TEST)

  private fun specOperations(devLoginEnabled: Boolean): Set<String> {
    val result = OpenAPIV3Parser().readContents(openApiSpec(javaClass.classLoader, devLoginEnabled))
    val openApi = checkNotNull(result.openAPI) { "the served spec does not parse: ${result.messages}" }
    assertTrue(result.messages.isEmpty(), "the served spec has parser messages: ${result.messages}")
    return openApi.paths.flatMap { (path, item) -> item.readOperationsMap().keys.map { method -> "${method.name} $path" } }.toSet()
  }

  private fun Application.apiModule(docsEnabled: Boolean, outputDir: File, devLoginEnabled: Boolean = false) {
    configureSerialization()
    configureHttp()
    configureMonitoring(config.datadog)
    configureSessions(SessionsSettings(SessionStore.MEMORY, 30.minutes), config.redis)
    configureAuthentication { null }
    configureOpenApi(OpenApiSettings(outputDir.path, docsEnabled), devLoginEnabled)
    configureRouting(
      Repositories(appDatabase(PGSimpleDataSource())),
      testGoogleLogin(),
      devLoginEnabled,
    ) // no test here runs a query, so nothing connects
  }

  @Test fun `the spec and the ktor routes list the same operations`(@TempDir outputDir: File) = assertSpecMatchesRoutes(false, outputDir)

  @Test
  fun `with dev login on, the spec and the ktor routes list the same operations`(@TempDir outputDir: File) =
    assertSpecMatchesRoutes(true, outputDir)

  private fun assertSpecMatchesRoutes(devLoginEnabled: Boolean, outputDir: File) = testApplication {
    var routeOperations = emptySet<String>()
    application {
      apiModule(docsEnabled = false, outputDir, devLoginEnabled)
      routeOperations =
        routing {}
          .getAllRoutes()
          .mapNotNull { route ->
            val method = (route.selector as? HttpMethodRouteSelector)?.method ?: return@mapNotNull null
            "${method.value} ${route.path()}"
          }
          .toSet()
    }
    startApplication()

    val specOperations = specOperations(devLoginEnabled)
    assertEquals(emptySet(), specOperations - routeOperations, "in the served spec but not a Ktor route")
    assertEquals(emptySet(), routeOperations - specOperations, "a Ktor route but not in the served spec")
  }

  @Test
  fun `every operation has an operationId that is used once`() {
    val text = openApiSpec(javaClass.classLoader, devLoginEnabled = true)
    val ids = OpenAPIV3Parser().readContents(text).openAPI.paths.values.flatMap { it.readOperations() }.map { it.operationId }
    assertTrue(ids.none { it.isNullOrBlank() }, "an operation has no operationId")
    assertEquals(ids.size, ids.toSet().size, "an operationId is used twice: $ids")
  }

  @Test
  fun `a stub returns a 501 problem with the request id`(@TempDir outputDir: File) = testApplication {
    application { apiModule(docsEnabled = false, outputDir) }

    val response = client.get("/v1/me")

    assertEquals(HttpStatusCode.NotImplemented, response.status)
    assertEquals(ContentType.Application.ProblemJson, response.contentType()?.withoutParameters())
    val problem = AppJson.parseToJsonElement(response.bodyAsText()).jsonObject
    assertEquals("not_implemented", problem.getValue("code").jsonPrimitive.content)
    assertEquals("https://api.logbook.andxyz.com/problems/not_implemented", problem.getValue("type").jsonPrimitive.content)
    assertEquals(501, problem.getValue("status").jsonPrimitive.content.toInt())
    assertEquals(response.headers["X-Request-Id"], problem.getValue("request_id").jsonPrimitive.content)
  }

  @Test
  fun `the docs pages are served only when docs are enabled`(@TempDir outputDir: File) {
    testApplication {
      application { apiModule(docsEnabled = true, outputDir) }
      assertEquals(HttpStatusCode.OK, client.get("/openapi").status)
      assertEquals(HttpStatusCode.OK, client.get("/swagger").status)
      assertTrue(outputDir.resolve("openapi.yaml").isFile, "no openapi.yaml copy in $outputDir")
      assertFalse("/dev/login" in client.get("/swagger/documentation.yaml").bodyAsText(), "dev login is off but in the spec")
    }
    testApplication {
      application { apiModule(docsEnabled = true, outputDir, devLoginEnabled = true) }
      assertTrue("/dev/login" in client.get("/swagger/documentation.yaml").bodyAsText(), "dev login is on but not in the spec")
    }
    testApplication {
      application { apiModule(docsEnabled = false, outputDir) }
      assertEquals(HttpStatusCode.NotFound, client.get("/openapi").status)
      assertEquals(HttpStatusCode.NotFound, client.get("/swagger").status)
    }
  }

  @Test
  fun `swagger sends try it out to the host that serves the docs`(@TempDir outputDir: File) {
    for (devLoginEnabled in listOf(false, true)) {
      testApplication {
        application { apiModule(docsEnabled = true, outputDir, devLoginEnabled) }
        val servers = OpenAPIV3Parser().readContents(client.get("/swagger/documentation.yaml").bodyAsText()).openAPI.servers
        assertEquals(SAME_ORIGIN_SERVER_URL, servers.first().url, "dev login $devLoginEnabled: the first server is not same-origin")
        assertTrue(servers.size > 1, "dev login $devLoginEnabled: the servers of documentation.yaml are missing")
      }
    }
  }

  @Test
  fun `docs are on in dev and off in every other environment`() {
    val enabled = KtorEnv.entries.associateWith { load(it).openapi.docsEnabled }
    assertEquals(KtorEnv.entries.associateWith { it == KtorEnv.DEV }, enabled)
  }

  private fun RoutingNode.path(): String = // from the path selectors only, so an authenticate { } block does not change the path
    generateSequence(this) { it.parent }
      .toList()
      .asReversed()
      .mapNotNull {
        when (val selector = it.selector) {
          is PathSegmentConstantRouteSelector -> selector.value
          is PathSegmentParameterRouteSelector -> "{${selector.name}}"
          else -> null
        }
      }
      .joinToString("/", prefix = "/")

  private companion object {
    fun load(env: KtorEnv) =
      AppConfig.load(
        env,
        overrides =
          mapOf(
            "database" to mapOf("url" to "jdbc:postgresql://not-used"),
            "auth" to mapOf("google_redirect_uri" to "https://app.example.com/v1/auth/google/callback"),
            "sessions" to mapOf("store" to "redis"),
          ),
      )
  }
}
