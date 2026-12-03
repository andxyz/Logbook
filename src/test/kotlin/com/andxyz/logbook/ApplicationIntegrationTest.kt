package com.andxyz.logbook

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.testing.testVault
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** Full-stack test (like @SpringBootTest + Testcontainers). Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
class ApplicationIntegrationTest {
    companion object {
        private const val VAULT_TOKEN = "test-root-token"

        @Container
        @JvmStatic
        val postgres = testPostgres()

        @Container
        @JvmStatic
        val vault = testVault(VAULT_TOKEN, KtorEnv.TEST)
    }

    @Test
    fun `migrations run and entries round-trip through postgres with credentials from vault`() = testApplication {
        val config = AppConfig.load(
            KtorEnv.TEST,
            overrides = mapOf(
                "database" to mapOf("url" to postgres.jdbcUrl),
                "sessions" to mapOf("store" to "jdbc"),
                "vault" to mapOf("address" to vault.httpHostAddress, "token" to VAULT_TOKEN),
            ),
        )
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
