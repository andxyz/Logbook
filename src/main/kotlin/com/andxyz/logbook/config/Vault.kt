package com.andxyz.logbook.config

import io.github.jopenlibs.vault.Vault
import io.github.jopenlibs.vault.VaultConfig
import io.ktor.server.config.*
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.andxyz.logbook.config.Vault")

/**
 * Equivalent of spring-cloud-starter-vault-config: reads a KV secret at startup.
 * Values found in Vault take precedence over application.yaml when looked up via [Secrets.get].
 */
class Secrets(private val values: Map<String, String>, private val config: ApplicationConfig) {
    fun get(key: String): String? = values[key] ?: config.propertyOrNull(key)?.getString()
    fun require(key: String): String = get(key) ?: error("Missing required config '$key'")
}

fun loadVaultSecrets(config: ApplicationConfig): Secrets {
    if (config.propertyOrNull("vault.enabled")?.getString()?.toBoolean() != true) {
        return Secrets(emptyMap(), config)
    }
    val vaultConfig = VaultConfig()
        .address(config.property("vault.address").getString())
        .token(config.property("vault.token").getString())
        .engineVersion(2)
        .build()
    val path = config.property("vault.path").getString()
    val data = Vault.create(vaultConfig).logical().read(path).data
    log.atInfo()
        .setMessage("Loaded secrets from Vault")
        .addKeyValue("vault.path", path)
        .addKeyValue("vault.secret_count", data.size)
        .log()
    return Secrets(data, config)
}
