package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.config.DatadogSettings
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.metrics.micrometer.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.request.*
import io.micrometer.core.instrument.Clock
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.micrometer.datadog.DatadogConfig
import io.micrometer.datadog.DatadogMeterRegistry
import java.util.UUID
import org.slf4j.event.Level

fun Application.configureMonitoring(config: DatadogSettings) {
  install(CallId) {
    retrieveFromHeader("X-Request-Id")
    generate { UUID.randomUUID().toString() }
    replyToHeader("X-Request-Id")
  }
  install(CallLogging) {
    level = Level.INFO
    disableDefaultColors()
    callIdMdc("requestId")
    mdc("http.request.method") { it.request.httpMethod.value }
    mdc("url.path") { it.request.path() }
    mdc("url.scheme") { it.request.origin.scheme }
    mdc("client.address") { it.request.origin.remoteAddress }
    mdc("user_agent.original") { it.request.userAgent() }
    mdc("auth.method") { it.principal<Caller>()?.method?.logValue }
    mdc("auth.api_token_id") { it.principal<Caller>()?.apiTokenId }
    mdc("http.response.status_code") { call ->
      call.response.takeIf { it.isCommitted }?.status()?.value?.toString()
    }
    mdc("http.server.request.duration_ms") { call ->
      call.takeIf { it.response.isCommitted }?.processingTimeMillis()?.toString()
    }
    format { call ->
      "${call.request.httpMethod.value} ${call.request.path()} ${call.response.status()?.value ?: "-"}"
    }
    filter { it.request.path() != "/health" }
  }
  install(MicrometerMetrics) {
    registry = meterRegistry(config)
  }
}

private fun meterRegistry(config: DatadogSettings): MeterRegistry {
  if (!config.enabled) {
    return SimpleMeterRegistry()
  }
  val props =
    mapOf(
      "datadog.apiKey" to config.apiKey.value,
      "datadog.uri" to config.uri,
      "datadog.step" to config.step.toIsoString(),
    )
  return DatadogMeterRegistry(DatadogConfig { props[it] }, Clock.SYSTEM)
}
