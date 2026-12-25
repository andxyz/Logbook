package com.andxyz.logbook.config

import com.sksamuel.hoplite.ConfigException
import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.ExperimentalHoplite
import com.sksamuel.hoplite.Secret
import com.sksamuel.hoplite.SnakeCaseParamMapper
import com.sksamuel.hoplite.sources.MapPropertySource
import kotlin.time.Duration
import org.slf4j.LoggerFactory

data class AppConfig(
  val ktorEnv: KtorEnv,
  val httpServer: HttpServerSettings,
  val openapi: OpenApiSettings,
  val webPages: WebPagesSettings,
  val database: DatabaseSettings,
  val sessions: SessionsSettings,
  val auth: AuthSettings,
  val redis: RedisSettings,
  val vault: VaultSettings,
  val datadog: DatadogSettings,
  val httpClient: HttpClientSettings,
  val circuitBreaker: CircuitBreakerSettings,
) {
  companion object {
    const val BASE_RESOURCE = "application.toml"

    @OptIn(ExperimentalHoplite::class)
    fun load(env: KtorEnv, overrides: Map<String, Any?> = emptyMap()): AppConfig =
      try {
          ConfigLoaderBuilder.empty()
            .addDefaultDecoders()
            .addDefaultPreprocessors()
            .addDefaultParsers()
            .addParameterMapper(SnakeCaseParamMapper)
            .addPropertySource(MapPropertySource(overrides))
            .withResolveTypesCaseInsensitive()
            .withExplicitSealedTypes()
            .withReportPrintFn(::logHopliteWarning)
            .strict()
            .build()
            .loadConfigOrThrow<AppConfig>("/${env.configResource}", "/$BASE_RESOURCE")
        } catch (e: ConfigException) {
          throw IllegalStateException(
            "Invalid config for ${KtorEnv.ENV_VAR}=${env.id}. Each value comes from the APP_* env var " +
              "named next to it in $BASE_RESOURCE or ${env.configResource}.\n${e.message}",
            e,
          )
        }
        .also { config ->
          check(config.ktorEnv == env) { "${env.configResource} sets ktor_env = \"${config.ktorEnv.id}\", expected \"${env.id}\"" }
          check(config.sessions.store == SessionStore.REDIS || env !in setOf(KtorEnv.STAGING, KtorEnv.PROD)) {
            "APP_SESSION_STORE=${config.sessions.store.name.lowercase()} is not allowed in ${env.id}. Set APP_SESSION_STORE=redis."
          }
          check(!config.auth.devLoginEnabled || env !in setOf(KtorEnv.STAGING, KtorEnv.PROD)) {
            "APP_AUTH_DEV_LOGIN=true is not allowed in ${env.id}. It lets anyone sign in as any user."
          }
          check(!config.database.demoSeedEnabled || env !in setOf(KtorEnv.STAGING, KtorEnv.PROD)) {
            "APP_DB_DEMO_SEED=true is not allowed in ${env.id}. It adds demo users that are not real people."
          }
        }
  }
}

data class HttpServerSettings(val port: Int, val watchPaths: List<String>) {
  init {
    require(port in 1..65535) { "http_server.port must be 1..65535 (APP_PORT), was $port" }
  }
}

data class OpenApiSettings(val outputDir: String, val docsEnabled: Boolean)

data class WebPagesSettings(val staticFilesDir: String)

data class DatabaseSettings(val url: String, val maxPoolSize: Int, val demoSeedEnabled: Boolean) {
  init {
    requireSet(url, "database.url", "APP_DB_URL")
    require(maxPoolSize >= 1) { "database.max_pool_size must be >= 1 (APP_DB_MAX_POOL_SIZE), was $maxPoolSize" }
  }
}

enum class SessionStore {
  REDIS,
  MEMORY,
}

data class SessionsSettings(val store: SessionStore, val ttl: Duration) {
  init {
    requirePositive(ttl, "sessions.ttl", "APP_SESSION_TTL")
  }
}

data class RedisSettings(val url: String)

data class AuthSettings(val devLoginEnabled: Boolean, val googleRedirectUri: String, val googleWorkspaceDomain: String) {
  init {
    requireSet(googleRedirectUri, "auth.google_redirect_uri", "APP_GOOGLE_REDIRECT_URI")
    requireSet(googleWorkspaceDomain, "auth.google_workspace_domain", "APP_GOOGLE_DOMAIN")
  }
}

data class VaultSettings(
  val enabled: Boolean,
  val address: String,
  val token: Secret,
  val path: String,
  val openTimeout: Duration,
  val readTimeout: Duration,
  val maxRetries: Int,
  val retryInterval: Duration,
) {
  init {
    requireWholeSeconds(openTimeout, "vault.open_timeout", "APP_VAULT_OPEN_TIMEOUT")
    requireWholeSeconds(readTimeout, "vault.read_timeout", "APP_VAULT_READ_TIMEOUT")
    require(maxRetries >= 0) { "vault.max_retries must be >= 0 (APP_VAULT_MAX_RETRIES), was $maxRetries" }
    requirePositive(retryInterval, "vault.retry_interval", "APP_VAULT_RETRY_INTERVAL")
    if (enabled) requireSet(path, "vault.path", "APP_VAULT_PATH")
  }
}

data class DatadogSettings(val enabled: Boolean, val apiKey: Secret, val uri: String, val step: Duration) {
  init {
    if (enabled) requireSet(apiKey.value, "datadog.api_key", "APP_DATADOG_API_KEY")
    requirePositive(step, "datadog.step", "APP_DATADOG_STEP")
  }
}

data class HttpClientSettings(val connectTimeout: Duration, val requestTimeout: Duration) {
  init {
    requirePositive(connectTimeout, "http_client.connect_timeout", "APP_HTTP_CONNECT_TIMEOUT")
    requirePositive(requestTimeout, "http_client.request_timeout", "APP_HTTP_REQUEST_TIMEOUT")
  }
}

data class CircuitBreakerSettings(
  val failureRateThreshold: Int,
  val slidingWindowSize: Int,
  val minimumNumberOfCalls: Int,
  val waitDurationInOpenState: Duration,
) {
  init {
    require(failureRateThreshold in 1..100) {
      "circuit_breaker.failure_rate_threshold must be 1..100 (APP_BREAKER_FAILURE_RATE), was $failureRateThreshold"
    }
    require(slidingWindowSize >= 1) { "circuit_breaker.sliding_window_size must be >= 1 (APP_BREAKER_WINDOW_SIZE)" }
    require(minimumNumberOfCalls >= 1) { "circuit_breaker.minimum_number_of_calls must be >= 1 (APP_BREAKER_MIN_CALLS)" }
    requirePositive(waitDurationInOpenState, "circuit_breaker.wait_duration_in_open_state", "APP_BREAKER_OPEN_WAIT")
  }
}

internal fun logHopliteWarning(message: String) = LoggerFactory.getLogger("com.sksamuel.hoplite").warn(message)

internal fun requireSet(value: String, key: String, envVar: String) =
  require(value.isNotBlank()) { "Missing required config '$key'. Set $envVar or give it a default in ${AppConfig.BASE_RESOURCE}" }

private fun requirePositive(value: Duration, key: String, envVar: String) =
  require(value.isPositive()) { "Config '$key' ($envVar) must be a positive duration such as 10s or 500ms, was '$value'" }

private fun requireWholeSeconds(value: Duration, key: String, envVar: String) =
  require(value.inWholeSeconds >= 1 && value.inWholeMilliseconds % 1000 == 0L) {
    "Config '$key' ($envVar) must be a whole number of seconds such as 5s, was '$value'"
  }
