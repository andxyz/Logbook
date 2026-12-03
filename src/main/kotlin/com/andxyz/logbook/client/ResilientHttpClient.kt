package com.andxyz.logbook.client

import com.andxyz.logbook.config.CircuitBreakerSettings
import com.andxyz.logbook.config.HttpClientSettings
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
import kotlin.time.toJavaDuration

/** RestClient + resilience4j circuit breaker equivalent. */
fun httpClient(config: HttpClientSettings, engine: HttpClientEngine = CIO.create()) = HttpClient(engine) {
    expectSuccess = true
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = config.connectTimeout.inWholeMilliseconds
        requestTimeoutMillis = config.requestTimeout.inWholeMilliseconds
    }
}

fun circuitBreaker(name: String, config: CircuitBreakerSettings): CircuitBreaker = CircuitBreaker.of(
    name,
    CircuitBreakerConfig.custom()
        .failureRateThreshold(config.failureRateThreshold.toFloat())
        .slidingWindowSize(config.slidingWindowSize)
        .minimumNumberOfCalls(config.minimumNumberOfCalls)
        .waitDurationInOpenState(config.waitDurationInOpenState.toJavaDuration())
        .build(),
)

/** Runs [block] through [breaker]; returns [fallback] when the call fails or the breaker is open. */
suspend fun <T> CircuitBreaker.call(fallback: (Throwable) -> T, block: suspend () -> T): T =
    try {
        executeSuspendFunction { block() }
    } catch (e: Exception) {
        fallback(e)
    }
