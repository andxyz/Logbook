package com.andxyz.logbook.testing

import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.plugins.configureMonitoring
import com.andxyz.logbook.plugins.configureSessions
import com.andxyz.logbook.routes.Repositories
import com.andxyz.logbook.routes.configureRouting
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.cookies.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.testing.*
import kotlin.test.assertEquals

val apiTestConfig: AppConfig =
  AppConfig.load(KtorEnv.TEST, overrides = mapOf("database" to mapOf("url" to "jdbc:postgresql://set-by-the-test")))

/** The API part of `Application.module`, without Vault. The test passes its database. */
fun Application.apiTestModule(database: AppDatabase, devLoginEnabled: Boolean = true) {
  configureSerialization()
  configureHttp()
  configureMonitoring(apiTestConfig.datadog)
  configureSessions(apiTestConfig.sessions, apiTestConfig.redis)
  val repositories = Repositories(database)
  configureAuthentication(repositories.apiTokens::findCaller)
  configureRouting(repositories, testGoogleLogin(), devLoginEnabled)
}

fun ApplicationTestBuilder.cookieClient(): HttpClient = createClient {
  install(HttpCookies)
  defaultRequest { url { protocol = URLProtocol.HTTPS } } // the Ktor client sends a Secure cookie only on an https URL
}

suspend fun HttpClient.devLogin(user: String = "dev") {
  assertEquals(HttpStatusCode.NoContent, post("/dev/login?user=$user").status, "dev login as $user")
}
