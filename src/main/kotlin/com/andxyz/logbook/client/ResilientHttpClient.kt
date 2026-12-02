package com.andxyz.logbook.client

import com.andxyz.logbook.config.requiredDuration
import com.andxyz.logbook.config.requiredInt
import com.andxyz.logbook.plugins.AppJson
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.kotlin.circuitbreaker.executeSuspendFunction
import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.config.*
import kotlin.time.toJavaDuration

/** RestClient + resilience4j circuit breaker equivalent. */
fun httpClient(config: ApplicationConfig, engine: HttpClientEngine = CIO.create()) = HttpClient(engine) {
    expectSuccess = true
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = config.requiredDuration("httpClient.connectTimeout").inWholeMilliseconds
        requestTimeoutMillis = config.requiredDuration("httpClient.requestTimeout").inWholeMilliseconds
    }
}

fun circuitBreaker(name: String, config: ApplicationConfig): CircuitBreaker = CircuitBreaker.of(
    name,
    CircuitBreakerConfig.custom()
        .failureRateThreshold(config.requiredInt("circuitBreaker.failureRateThreshold", min = 1).toFloat())
        .slidingWindowSize(config.requiredInt("circuitBreaker.slidingWindowSize", min = 1))
        .minimumNumberOfCalls(config.requiredInt("circuitBreaker.minimumNumberOfCalls", min = 1))
        .waitDurationInOpenState(config.requiredDuration("circuitBreaker.waitDurationInOpenState").toJavaDuration())
        .build(),
)

/** Runs [block] through [breaker]; returns [fallback] when the call fails or the breaker is open. */
suspend fun <T> CircuitBreaker.call(fallback: (Throwable) -> T, block: suspend () -> T): T =
    try {
        executeSuspendFunction { block() }
    } catch (e: Exception) {
        fallback(e)
    }
