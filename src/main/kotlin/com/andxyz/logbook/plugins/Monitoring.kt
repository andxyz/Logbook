package com.andxyz.logbook.plugins

import io.ktor.server.application.*
import io.ktor.server.metrics.micrometer.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.request.*
import io.micrometer.core.instrument.Clock
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.micrometer.datadog.DatadogConfig
import io.micrometer.datadog.DatadogMeterRegistry
import org.slf4j.event.Level
import java.util.UUID

fun Application.configureMonitoring() {
    install(CallId) {
        retrieveFromHeader("X-Request-Id")
        generate { UUID.randomUUID().toString() }
        replyToHeader("X-Request-Id")
    }
    install(CallLogging) {
        level = Level.INFO
        callIdMdc("requestId")
        filter { it.request.path() != "/health" }
    }
    install(MicrometerMetrics) {
        registry = this@configureMonitoring.meterRegistry()
    }
}

private fun Application.meterRegistry(): MeterRegistry {
    val cfg = environment.config
    if (cfg.propertyOrNull("datadog.enabled")?.getString()?.toBoolean() != true) {
        return SimpleMeterRegistry()
    }
    val props = mapOf(
        "datadog.apiKey" to cfg.property("datadog.apiKey").getString(),
        "datadog.uri" to (cfg.propertyOrNull("datadog.uri")?.getString() ?: "https://api.datadoghq.com"),
        "datadog.step" to (cfg.propertyOrNull("datadog.step")?.getString() ?: "PT1M"),
    )
    return DatadogMeterRegistry(DatadogConfig { props[it] }, Clock.SYSTEM)
}
