package com.andxyz.logbook

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.testing.testVault
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals

/** Full-stack test (like @SpringBootTest + Testcontainers). Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
class ApplicationIntegrationTest {
    companion object {
        private val config = AppConfig.load(
            KtorEnv.TEST,
            overrides = mapOf("database" to mapOf("url" to "jdbc:postgresql://set-once-postgres-starts")),
        )

        @Container
        @JvmStatic
        val postgres = testPostgres()

        @Container
        @JvmStatic
        val vault = testVault(config.vault.token.value, KtorEnv.TEST)
    }

    @Test
    fun `boots against postgres with credentials from vault`() = testApplication {
        application {
            module(
                config.copy( // Testcontainers picks random ports, so these two cannot live in application-test.toml
                    database = config.database.copy(url = postgres.jdbcUrl),
                    vault = config.vault.copy(address = vault.httpHostAddress),
                ),
            )
        }

        assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }
}
