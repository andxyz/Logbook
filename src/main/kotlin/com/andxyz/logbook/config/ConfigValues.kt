package com.andxyz.logbook.config

import io.ktor.server.config.*
import kotlin.time.Duration

fun ApplicationConfig.optionalString(key: String): String? =
    propertyOrNull(key)?.getString()?.takeIf { it.isNotBlank() }

fun ApplicationConfig.requiredString(key: String): String =
    optionalString(key) ?: error(
        "Missing required config '$key'. Set its APP_* env var (see application.yaml) " +
            "or give it a default in application-defaults.yaml or ${KtorEnv.fromOrNull(this)?.configResource ?: "application-<env>.yaml"}"
    )

fun ApplicationConfig.requiredBoolean(key: String): Boolean =
    requiredString(key).let { it.toBooleanStrictOrNull() ?: error("Config '$key' must be true or false, was '$it'") }

fun ApplicationConfig.requiredInt(key: String, min: Int = Int.MIN_VALUE): Int =
    requiredString(key).let { raw ->
        raw.toIntOrNull()?.takeIf { it >= min } ?: error("Config '$key' must be a whole number >= $min, was '$raw'")
    }

fun ApplicationConfig.requiredDuration(key: String): Duration =
    requiredString(key).let { raw ->
        Duration.parseOrNull(raw)?.takeIf { it.isPositive() }
            ?: error("Config '$key' must be a positive duration such as 10s or 500ms, was '$raw'")
    }

fun ApplicationConfig.requiredWholeSeconds(key: String): Int =
    requiredDuration(key).let { d ->
        d.inWholeSeconds.toInt().takeIf { it >= 1 && d.inWholeMilliseconds % 1000 == 0L }
            ?: error("Config '$key' must be a whole number of seconds such as 5s, was '$d'")
    }
