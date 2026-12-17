package com.andxyz.logbook

import com.andxyz.logbook.api.response.configureHttp
import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.configureAuthentication
import com.andxyz.logbook.config.configureDatabase
import com.andxyz.logbook.config.configureGoogleLogin
import com.andxyz.logbook.config.configureOpenApi
import com.andxyz.logbook.config.configureSerialization
import com.andxyz.logbook.config.loadSecrets
import com.andxyz.logbook.plugins.*
import com.andxyz.logbook.routes.Repositories
import com.andxyz.logbook.routes.configureRouting
import com.andxyz.logbook.routes.configureWebPages
import com.andxyz.logbook.slices.demo.seedDemoData
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.util.logging.*
import org.slf4j.LoggerFactory

fun main() {
  Thread.setDefaultUncaughtExceptionHandler { _, error ->
    LoggerFactory.getLogger("com.andxyz.logbook.Application").error("Uncaught exception", error)
  }
  val env = KtorEnv.current
  val config = AppConfig.load(env)
  val server =
    serverConfig(applicationEnvironment { log = KtorSimpleLogger("io.ktor.server.Application") }) {
      developmentMode = env == KtorEnv.DEV
      watchPaths = config.httpServer.watchPaths
      module(Application::module)
    }
  embeddedServer(Netty, server) { connector { port = config.httpServer.port } }.start(wait = true)
}

fun Application.module() = module(AppConfig.load(KtorEnv.current))

fun Application.module(config: AppConfig) {
  val env = config.ktorEnv
  log.info("Ktor environment {}", env.id)
  val processEnv = runCatching { KtorEnv.current }.getOrNull()
  if (processEnv != env) {
    log.warn("Config is for {} but {}={}, so log lines carry the wrong environment", env.id, KtorEnv.ENV_VAR, processEnv?.id)
  }
  val secrets = loadSecrets(config.vault, env)
  val database = configureDatabase(config.database, secrets)
  if (config.database.demoSeedEnabled) seedDemoData(database)

  configureSerialization()
  configureHttp()
  configureMonitoring(config.datadog)
  configureSessions(config.sessions, config.redis)
  val repositories = Repositories(database)
  configureAuthentication(repositories.apiTokens::findCaller)
  val google = configureGoogleLogin(config.auth, secrets, config.httpClient)
  configureOpenApi(config.openapi, config.auth.devLoginEnabled)
  configureRouting(repositories, google, config.auth.devLoginEnabled)
  configureWebPages(config.webPages)
}
