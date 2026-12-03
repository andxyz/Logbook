package com.andxyz.logbook

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.SessionStore
import com.sksamuel.hoplite.Secret
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import org.testcontainers.vault.VaultContainer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** Full-stack test (like @SpringBootTest + Testcontainers). Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
class ApplicationIntegrationTest {
    companion object {
        private const val VAULT_TOKEN = "test-root-token"
        private val devSecrets: Map<String, String> =
            Json.parseToJsonElement(File("secrets-dev.json").readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }

        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:18").apply {
            withUsername(devSecrets.getValue("APP_DB_USER"))
            withPassword(devSecrets.getValue("APP_DB_PASSWORD"))
        }

        @Container
        @JvmStatic
        val vault = TestVault().apply {
            withVaultToken(VAULT_TOKEN)
            withCopyFileToContainer(MountableFile.forHostPath("secrets-dev.json"), "/seed/secrets-dev.json")
            withInitCommand("kv put secret/logbook/dev @/seed/secrets-dev.json")
        }
    }

    @Test
    fun `migrations run and entries round-trip through postgres with credentials from vault`() = testApplication {
        val config = AppConfig.load(KtorEnv.DEV).let {
            it.copy(
                database = it.database.copy(url = postgres.jdbcUrl),
                sessions = it.sessions.copy(store = SessionStore.JDBC),
                vault = it.vault.copy(address = vault.httpHostAddress, token = Secret(VAULT_TOKEN)),
            )
        }
        application { module(config) }

        val created = client.post("/api/entries") {
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Integration","body":"via postgres"}""")
        }
        assertEquals(HttpStatusCode.Created, created.status)
        assertContains(client.get("/api/entries").bodyAsText(), "Integration")

        val session = client.get("/api/session")
        assertEquals(HttpStatusCode.OK, session.status)
    }
}

class TestVault : VaultContainer<TestVault>("hashicorp/vault:1.21")
