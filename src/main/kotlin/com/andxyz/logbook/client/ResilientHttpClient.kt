package com.andxyz.logbook.client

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
import java.time.Duration

/** RestClient + resilience4j circuit breaker equivalent. */
fun httpClient(engine: HttpClientEngine = CIO.create()) = HttpClient(engine) {
    expectSuccess = true
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = 2_000
        requestTimeoutMillis = 5_000
    }
}

fun circuitBreaker(name: String): CircuitBreaker = CircuitBreaker.of(
    name,
    CircuitBreakerConfig.custom()
        .failureRateThreshold(50f)
        .slidingWindowSize(20)
        .minimumNumberOfCalls(5)
        .waitDurationInOpenState(Duration.ofSeconds(30))
        .build(),
)

/** Runs [block] through [breaker]; returns [fallback] when the call fails or the breaker is open. */
suspend fun <T> CircuitBreaker.call(fallback: (Throwable) -> T, block: suspend () -> T): T =
    try {
        executeSuspendFunction { block() }
    } catch (e: Exception) {
        fallback(e)
    }
