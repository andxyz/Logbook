package com.andxyz.logbook

import com.andxyz.logbook.config.KtorEnv
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.config.*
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
        environment {
            config = configResources(KtorEnv.TEST).map(::ApplicationConfig).reduce(ApplicationConfig::mergeWith).mergeWith(
                MapApplicationConfig(
                    "database.url" to postgres.jdbcUrl,
                    "sessions.store" to "jdbc",
                    "vault.address" to vault.httpHostAddress,
                    "vault.token" to VAULT_TOKEN,
                )
            )
        }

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
