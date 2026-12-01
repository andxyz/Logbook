package com.andxyz.logbook.config

import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.ExperimentalHoplite
import com.sksamuel.hoplite.fp.getOrElse
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource

enum class KtorEnv {
    DEVELOPMENT,
    STAGING,
    PRODUCTION;

    val id: String = name.lowercase()

    companion object {
        @OptIn(ExperimentalHoplite::class)
        val current: KtorEnv by lazy {
            ConfigLoaderBuilder.defaultWithoutPropertySources()
                .addPropertySource(EnvironmentVariablesPropertySource(prefix = "KTOR_"))
                .withResolveTypesCaseInsensitive()
                .withExplicitSealedTypes()
                .build()
                .loadConfig<KtorSettings>()
                .getOrElse { failure ->
                    error("KTOR_ENV must be one of ${entries.joinToString { it.id }}: ${failure.description()}")
                }
                .env
        }
    }
}

internal data class KtorSettings(val env: KtorEnv = KtorEnv.DEVELOPMENT)
