package com.andxyz.logbook

import com.andxyz.logbook.config.loadVaultSecrets
import com.andxyz.logbook.entries.ExposedEntryRepository
import com.andxyz.logbook.plugins.*
import io.ktor.server.application.*
import io.ktor.server.netty.*

fun main(args: Array<String>) = EngineMain.main(args)

/** Wired from `ktor.application.modules` in application.yaml. */
fun Application.module() {
    val secrets = loadVaultSecrets(environment.config)
    configureDatabase(secrets)

    configureSerialization()
    configureHttp()
    configureMonitoring()
    configureSessions()
    configureOpenApi()
    configureRouting(ExposedEntryRepository())
}
