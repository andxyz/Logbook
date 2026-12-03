package com.andxyz.logbook.config

import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.ExperimentalHoplite
import com.sksamuel.hoplite.fp.getOrElse
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource

enum class KtorEnv {
    DEV,
    TEST,
    STAGING,
    PROD;

    val id: String = name.lowercase()

    val configResource: String = "application-$id.toml"

    companion object {
        const val ENV_VAR = "APP_KTOR_ENV"

        @OptIn(ExperimentalHoplite::class)
        val current: KtorEnv by lazy {
            if (System.getenv(ENV_VAR).isNullOrBlank()) {
                error(
                    "$ENV_VAR is not set. Set it to one of ${entries.joinToString { it.id }}. " +
                        "`./gradlew run` and the compose app service set dev; Gradle test tasks set test; the Docker image sets prod."
                )
            }
            ConfigLoaderBuilder.defaultWithoutPropertySources()
                .addPropertySource(EnvironmentVariablesPropertySource(prefix = "APP_KTOR_"))
                .withResolveTypesCaseInsensitive()
                .withExplicitSealedTypes()
                .withReportPrintFn(::logHopliteWarning)
                .build()
                .loadConfig<KtorSettings>()
                .getOrElse { failure ->
                    error("$ENV_VAR must be one of ${entries.joinToString { it.id }}: ${failure.description()}")
                }
                .env
        }
    }
}

internal data class KtorSettings(val env: KtorEnv)
