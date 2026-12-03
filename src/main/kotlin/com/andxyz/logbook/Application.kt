package com.andxyz.logbook

import com.andxyz.logbook.config.loadSecrets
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
    val env = KtorEnv.current
    EngineMain.main(args + configResources(env).map { "-config=$it" } + "-P:ktor.development=${env == KtorEnv.DEV}")
}

fun configResources(env: KtorEnv): List<String> = listOf("application.yaml", "application-defaults.yaml", env.configResource)

/** Wired from `ktor.application.modules` in application.yaml. */
fun Application.module() {
    val env = KtorEnv.from(environment.config)
    log.info("Ktor environment {}", env.id)
    val secrets = loadSecrets(environment.config, env)
    configureDatabase(secrets)

    configureSerialization()
    configureHttp()
    configureMonitoring()
    configureSessions()
    configureOpenApi()
    configureRouting(ExposedEntryRepository())
}
