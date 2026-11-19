package com.andxyz.logbook

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.config.*
import io.ktor.server.testing.*
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** Full-stack test (like @SpringBootTest + Testcontainers). Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
class ApplicationIntegrationTest {
    companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:18")
    }

    @Test
    fun `migrations run and entries round-trip through postgres`() = testApplication {
        environment {
            config = ApplicationConfig("application.yaml").mergeWith(
                MapApplicationConfig(
                    "database.url" to postgres.jdbcUrl,
                    "database.user" to postgres.username,
                    "database.password" to postgres.password,
                    "sessions.store" to "jdbc",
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
