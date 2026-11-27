package com.andxyz.logbook

import com.andxyz.logbook.config.loadVaultSecrets
import com.andxyz.logbook.entries.ExposedEntryRepository
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.plugins.*
import io.ktor.server.application.*
import io.ktor.server.netty.*
import org.slf4j.LoggerFactory

fun main(args: Array<String>) {
    Thread.setDefaultUncaughtExceptionHandler { _, error ->
        LoggerFactory.getLogger("com.andxyz.logbook.Application").error("Uncaught exception", error)
    }
    EngineMain.main(args + "-P:ktor.development=${KtorEnv.current == KtorEnv.DEVELOPMENT}")
}

/** Wired from `ktor.application.modules` in application.yaml. */
fun Application.module() {
    log.info("Ktor environment {}", KtorEnv.current.id)
    val secrets = loadVaultSecrets(environment.config)
    configureDatabase(secrets)

    configureSerialization()
    configureHttp()
    configureMonitoring()
    configureSessions()
    configureOpenApi()
    configureRouting(ExposedEntryRepository())
}
