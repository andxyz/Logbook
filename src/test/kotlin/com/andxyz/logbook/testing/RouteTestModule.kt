package com.andxyz.logbook.testing

import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.CALLER_AUTH
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.plugins.UserSession
import com.andxyz.logbook.plugins.configureMonitoring
import com.andxyz.logbook.plugins.configureSessions
import com.andxyz.logbook.plugins.startSession
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import io.ktor.server.testing.*
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Mounts [routes] under `/v1` with the real plugins and no database. `POST /test/login/{user_id}?minutes_ago=0` signs in. */
fun Application.routeTestModule(findTokenCaller: suspend (String) -> Caller? = { null }, routes: Route.() -> Unit) {
  configureSerialization()
  configureHttp()
  configureMonitoring(apiTestConfig.datadog)
  configureSessions(apiTestConfig.sessions, apiTestConfig.redis)
  configureAuthentication(findTokenCaller)
  routing {
    post("/test/login/{user_id}") {
      val userId = checkNotNull(call.parameters["user_id"]).toLong()
      when (val minutesAgo = call.queryParameters["minutes_ago"]?.toLong() ?: 0) {
        0L -> call.startSession(userId)
        else -> call.sessions.set(UserSession(userId, Instant.now().minus(Duration.ofMinutes(minutesAgo)).epochSecond))
      }
      call.respond(HttpStatusCode.NoContent)
    }
    route("/v1") { authenticate(CALLER_AUTH) { routes() } }
  }
}

suspend fun ApplicationTestBuilder.signedInAs(userId: Long, minutesAgo: Long = 0): HttpClient =
  cookieClient().also { assertEquals(HttpStatusCode.NoContent, it.post("/test/login/$userId?minutes_ago=$minutesAgo").status) }

suspend fun HttpClient.sendJson(method: HttpMethod, path: String, body: String): HttpResponse =
  request(path) {
    this.method = method
    contentType(ContentType.Application.Json)
    setBody(body)
  }

suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

/** `code` and `pointer` of each entry in a `validation_failed` problem. */
fun JsonObject.fieldErrors(): List<Pair<String, String>> =
  getValue("errors").jsonArray.map { it.jsonObject.text("code") to it.jsonObject.text("pointer") }
