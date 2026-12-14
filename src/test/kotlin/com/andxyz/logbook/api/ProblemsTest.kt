package com.andxyz.logbook.api

import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.api.response.respondProblem
import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.plugins.configureMonitoring
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ProblemsTest {
  private fun Application.testModule() {
    configureSerialization()
    configureHttp()
    configureMonitoring(config.datadog)
    routing {
      post("/things") {
        val body = call.receiveRequestBody()
        body.allowFields(writable = setOf("name"), readOnly = setOf("id"))
        val name = body.string("name", "name_invalid", maxLength = 5, required = true)
        body.throwIfInvalid()
        call.respondText("ok $name")
      }
      get("/things/{thing_id}") { call.respondText(call.pathId("thing_id", IdPrefix.LOGBOOK).toApiId(IdPrefix.LOGBOOK)) }
      get("/own-not-found") { call.respondProblem(ProblemType.NOT_FOUND, "no such thing") }
      get("/boom") { error("a secret that must not reach the client") }
    }
  }

  private suspend fun HttpResponse.problem(): JsonObject {
    assertEquals(ContentType.Application.ProblemJson, contentType()?.withoutParameters())
    val problem = AppJson.parseToJsonElement(bodyAsText()).jsonObject
    assertEquals(status.value, problem.getValue("status").jsonPrimitive.content.toInt())
    assertEquals(headers["X-Request-Id"], problem.getValue("request_id").jsonPrimitive.content)
    return problem
  }

  private fun JsonObject.code() = getValue("code").jsonPrimitive.content

  private fun JsonObject.fieldErrors(): List<Pair<String, String>> =
    getValue("errors").jsonArray.map {
      it.jsonObject.getValue("code").jsonPrimitive.content to it.jsonObject.getValue("pointer").jsonPrimitive.content
    }

  private suspend fun ApplicationTestBuilder.postThing(body: String, contentType: ContentType = ContentType.Application.Json) =
    client.post("/things") {
      contentType(contentType)
      setBody(body)
    }

  @Test
  fun `a valid body passes`() = testApplication {
    application { testModule() }
    assertEquals("ok Sam", postThing("""{"name":"Sam"}""").bodyAsText())
  }

  @Test
  fun `a body that is not application json is 415`() = testApplication {
    application { testModule() }
    val response = postThing("""{"name":"Sam"}""", ContentType.Text.Plain)
    assertEquals(HttpStatusCode.UnsupportedMediaType, response.status)
    assertEquals("media_type_unsupported", response.problem().code())
  }

  @Test
  fun `a body that is not a json object is body_invalid`() = testApplication {
    application { testModule() }
    listOf("{", "[]", "\"Sam\"", "{name: \"Sam\"}", "").forEach { body ->
      val response = postThing(body)
      assertEquals(HttpStatusCode.BadRequest, response.status, body)
      assertEquals("body_invalid", response.problem().code(), body)
    }
  }

  @Test
  fun `every bad field is listed in one validation_failed`() = testApplication {
    application { testModule() }
    val problem = postThing("""{"id":"lb_1","name":"Samuel","nmae":"x","a/b~c":1}""").problem()
    assertEquals("validation_failed", problem.code())
    assertEquals("4 fields are invalid", problem.getValue("detail").jsonPrimitive.content)
    assertEquals(
      listOf("field_read_only" to "#/id", "field_unknown" to "#/nmae", "field_unknown" to "#/a~1b~0c", "too_long" to "#/name"),
      problem.fieldErrors(),
    )
  }

  @Test
  fun `a missing or mistyped field is reported`() = testApplication {
    application { testModule() }
    assertEquals(listOf("field_required" to "#/name"), postThing("{}").problem().fieldErrors())
    assertEquals(listOf("name_invalid" to "#/name"), postThing("""{"name":5}""").problem().fieldErrors())
    assertEquals(listOf("name_invalid" to "#/name"), postThing("""{"name":null}""").problem().fieldErrors())
  }

  @Test
  fun `a bad path id is id_invalid`() = testApplication {
    application { testModule() }
    val good = PublicId(42).toApiId(IdPrefix.LOGBOOK)
    assertEquals(good, client.get("/things/$good").bodyAsText())
    listOf(PublicId(42).toApiId(IdPrefix.TX), good.lowercase(), "lb_x").forEach { id ->
      val response = client.get("/things/$id")
      assertEquals(HttpStatusCode.BadRequest, response.status, id)
      assertEquals("id_invalid", response.problem().code(), id)
    }
  }

  @Test
  fun `an unknown path and a wrong method are problems`() = testApplication {
    application { testModule() }
    val notFound = client.get("/nothing-here")
    assertEquals(HttpStatusCode.NotFound, notFound.status)
    assertEquals("not_found", notFound.problem().code())
    val wrongMethod = client.delete("/things")
    assertEquals(HttpStatusCode.MethodNotAllowed, wrongMethod.status)
    assertEquals("method_not_allowed", wrongMethod.problem().code())
  }

  @Test
  fun `a handler's own 404 keeps its detail`() = testApplication {
    application { testModule() }
    val problem = client.get("/own-not-found").problem()
    assertEquals("no such thing", problem.getValue("detail").jsonPrimitive.content)
    assertEquals(setOf("type", "title", "status", "code", "detail", "request_id"), problem.keys, "an empty field is left out, not null")
  }

  @Test
  fun `an unhandled error is internal_error and does not leak its message`() = testApplication {
    application { testModule() }
    val response = client.get("/boom")
    assertEquals(HttpStatusCode.InternalServerError, response.status)
    val problem = response.problem()
    assertEquals(ProblemType.INTERNAL_ERROR.code, problem.code())
    assertFalse("secret" in problem.toString())
  }

  @Test
  fun `a normal response and a problem have the two security headers`() = testApplication {
    application { testModule() }
    listOf(postThing("""{"name":"Sam"}"""), client.get("/own-not-found"), client.get("/no/such/path")).forEach { response ->
      assertEquals("nosniff", response.headers["X-Content-Type-Options"], "${response.status}")
      assertEquals("strict-origin-when-cross-origin", response.headers["Referrer-Policy"], "${response.status}")
    }
  }

  private companion object {
    val config = AppConfig.load(KtorEnv.TEST, overrides = mapOf("database" to mapOf("url" to "jdbc:postgresql://not-used")))
  }
}
