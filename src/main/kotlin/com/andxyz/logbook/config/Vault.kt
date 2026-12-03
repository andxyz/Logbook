package com.andxyz.logbook.config

import io.github.jopenlibs.vault.EnvironmentLoader
import io.github.jopenlibs.vault.Vault
import io.github.jopenlibs.vault.VaultConfig
import io.github.jopenlibs.vault.VaultException
import io.ktor.server.config.*
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.andxyz.logbook.config.Vault")

enum class SecretKey { APP_DB_USER, APP_DB_PASSWORD }

class Secrets internal constructor(private val values: Map<SecretKey, String>) {
    operator fun get(key: SecretKey): String = values.getValue(key)
}

fun loadSecrets(config: ApplicationConfig, env: KtorEnv, environment: Map<String, String> = System.getenv()): Secrets {
    val fromEnv = SecretKey.entries.mapNotNull { key -> environment[key.name]?.takeIf { it.isNotBlank() }?.let { key to it } }.toMap()
    val fromVault = if (config.requiredBoolean("vault.enabled")) {
        readVault(config, env)
    } else {
        log.atWarn().setMessage("Vault disabled by APP_VAULT_ENABLED=false; secrets must come from env").log()
        emptyMap()
    }

    val sources = SecretKey.entries.associateWith { key ->
        when {
            key in fromEnv -> "env"
            !fromVault[key.name].isNullOrBlank() -> "vault"
            else -> "missing"
        }
    }
    log.atInfo().setMessage("Resolved secrets").addKeyValue("secret_sources", sources.mapKeys { it.key.name }).log()

    val missing = sources.filterValues { it == "missing" }.keys
    if (missing.isNotEmpty()) {
        error("Secrets not found in env or Vault: ${missing.joinToString()}. ${missingSecretsFix(env)}")
    }
    return Secrets(SecretKey.entries.associateWith { fromEnv[it] ?: fromVault.getValue(it.name) })
}

private object NoAmbientVaultEnv : EnvironmentLoader() {
    private fun readResolve(): Any = NoAmbientVaultEnv
    override fun loadVariable(name: String): String? = null
}

private fun readVault(config: ApplicationConfig, env: KtorEnv): Map<String, String> {
    val address = config.optionalString("vault.address") ?: error(missingVaultAddress(env))
    val path = config.requiredString("vault.path")
    val maxRetries = config.requiredInt("vault.maxRetries", min = 0)
    val vaultConfig = VaultConfig()
        .environmentLoader(NoAmbientVaultEnv)
        .address(address)
        .token(config.requiredString("vault.token"))
        .engineVersion(2)
        .openTimeout(config.requiredWholeSeconds("vault.openTimeout"))
        .readTimeout(config.requiredWholeSeconds("vault.readTimeout"))
        .build()
    val retryInterval = config.requiredDuration("vault.retryInterval")
    val response = try {
        Vault.create(vaultConfig)
            .withRetries(maxRetries, retryInterval.inWholeMilliseconds.toInt())
            .logical()
            .read(path)
    } catch (e: VaultException) {
        throw IllegalStateException(
            "Could not read Vault secret '$path' at $address after $maxRetries retries: ${e.message}", e
        )
    }

    val status = response.restResponse.status
    if (status != 200) {
        val reason = response.restResponse.body.toString(Charsets.UTF_8).trim()
        error("Vault returned HTTP $status for secret '$path' at $address: $reason. ${vaultStatusFix(status, path, env)}")
    }
    val data = response.data
    if (data.isEmpty()) error("Vault secret '$path' at $address is empty. ${missingSecretsFix(env)}")

    log.atInfo()
        .setMessage("Loaded secrets from Vault")
        .addKeyValue("vault.address", address)
        .addKeyValue("vault.path", path)
        .addKeyValue("vault.secret_keys", data.keys.sorted())
        .log()
    return data
}

private fun missingVaultAddress(env: KtorEnv): String {
    val fix = when (env) {
        KtorEnv.DEV ->
            "Start the local Vault with `docker compose up -d` (it is seeded from secrets-dev.json); " +
                "`./gradlew run` then sets APP_VAULT_ADDR=http://localhost:8200 and the compose app service sets http://vault:8200."
        KtorEnv.TEST ->
            "Tests start Vault with Testcontainers (testVault() in the test fixtures); pass its address as vault.address or APP_VAULT_ADDR."
        KtorEnv.STAGING, KtorEnv.PROD ->
            "Set APP_VAULT_ADDR (and APP_VAULT_TOKEN) in the ${env.id} deployment environment to the https address " +
                "of the ${env.id} Vault, or set APP_VAULT_ENABLED=false and have the platform inject " +
                SecretKey.entries.joinToString(" and ") + "."
    }
    return "APP_VAULT_ADDR is not set, so secrets cannot be loaded from Vault (${KtorEnv.ENV_VAR}=${env.id}). $fix"
}

private fun vaultStatusFix(status: Int, path: String, env: KtorEnv): String = when (status) {
    403 -> "APP_VAULT_TOKEN is invalid, expired, or its policy cannot read '$path'."
    404 -> "Nothing is stored at '$path' (check APP_VAULT_PATH). ${missingSecretsFix(env)}"
    else -> "Check that the Vault at APP_VAULT_ADDR is unsealed and reachable."
}

private fun missingSecretsFix(env: KtorEnv): String = when (env) {
    KtorEnv.DEV ->
        "Add ${SecretKey.entries.joinToString()} to secrets-dev.json and re-seed with `docker compose up -d vault-seed`."
    KtorEnv.TEST ->
        "Add ${SecretKey.entries.joinToString()} to secrets-test.json; testVault() seeds it into secret/logbook/<env>."
    KtorEnv.STAGING, KtorEnv.PROD ->
        "Write ${SecretKey.entries.joinToString()} to the ${env.id} Vault secret (operator or Terraform, `vault kv patch`), " +
            "or inject them as env vars."
}
