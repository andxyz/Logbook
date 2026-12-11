package com.andxyz.logbook.testing

import com.andxyz.logbook.config.KtorEnv
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.containers.GenericContainer
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import org.testcontainers.utility.MountableFile
import org.testcontainers.vault.VaultContainer

object TestSecrets {
  const val FILE = "config/secrets/secrets-test.json"
  const val SEED = "/seed/secrets-test.json"

  val values: Map<String, String> by lazy {
    Json.parseToJsonElement(File(FILE).readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
  }

  operator fun get(key: String): String = values.getValue(key)
}

class TestVault : VaultContainer<TestVault>("hashicorp/vault:1.21")

fun testPostgres(): PostgreSQLContainer =
  PostgreSQLContainer("postgres:18").apply {
    withUsername(TestSecrets["APP_DB_USER"])
    withPassword(TestSecrets["APP_DB_PASSWORD"])
  }

const val REDIS_PORT = 6379

fun testRedis(): GenericContainer<*> = GenericContainer(DockerImageName.parse("redis:8")).withExposedPorts(REDIS_PORT)

fun GenericContainer<*>.redisUrl(): String = "redis://$host:${getMappedPort(REDIS_PORT)}"

fun testVault(token: String, vararg envs: KtorEnv): TestVault =
  TestVault().apply {
    require(envs.isNotEmpty()) { "testVault() needs at least one KtorEnv to seed, such as KtorEnv.TEST" }
    withVaultToken(token)
    withCopyFileToContainer(MountableFile.forHostPath(TestSecrets.FILE), TestSecrets.SEED)
    withInitCommand(*envs.map { "kv put secret/logbook/${it.id} @${TestSecrets.SEED}" }.toTypedArray())
  }
