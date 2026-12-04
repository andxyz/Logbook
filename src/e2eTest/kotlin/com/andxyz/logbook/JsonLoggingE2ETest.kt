package com.andxyz.logbook

import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.testing.TestVault
import com.andxyz.logbook.testing.redisUrl
import com.andxyz.logbook.testing.testPostgres
import com.andxyz.logbook.testing.testRedis
import com.andxyz.logbook.testing.testVault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.testcontainers.containers.GenericContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

private val ANSI = Regex("\u001B\\[[0-9;]*m")
private const val VAULT_TOKEN = "e2e-root-token" // Sent as APP_VAULT_TOKEN like a deploy does; staging and prod TOML have no token

@Testcontainers(disabledWithoutDocker = true)
class JsonLoggingE2ETest {
    companion object {
        @Container
        @JvmStatic
        val postgres = testPostgres()

        @Container
        @JvmStatic
        val redis = testRedis()

        @Container
        @JvmStatic
        val vault = testVault(VAULT_TOKEN, *KtorEnv.entries.toTypedArray())

        private const val ESC = '\u001B'

        @JvmStatic
        fun environments(): List<String> =
            (System.getProperty("e2e.environments") ?: error("e2e.environments system property is not set")).split(',').map { it.trim() }
    }

    @ParameterizedTest
    @MethodSource("environments")
    fun `logs are json in every deployment environment`(environment: String) {
        val app = AppProcess.start(environment, postgres, vault, redis)
        app.use {
            it.awaitHealthy()
            assertEquals(200, it.get("/openapi"))
            assertEquals(404, it.get("/api/missing"))
            it.awaitOutput("GET /openapi 200", "GET /api/missing 404")
        }
        val stdout = app.stdout

        val events = if (environment == "dev") {
            assertTrue(ESC in stdout, "dev logs should be colorized\n$stdout")
            val plain = stdout.replace(ANSI, "")
            parseEvents(plain).also { events ->
                assertTrue(plain.lines().count { line -> line.isNotBlank() } > events.size, "dev logs should be pretty-printed")
            }
        } else {
            assertFalse(ESC in stdout, "$environment logs must not contain ANSI colors\n$stdout")
            stdout.lines().filter { it.isNotBlank() }.map { line ->
                runCatching { Json.parseToJsonElement(line).jsonObject }
                    .getOrElse { fail("$environment log line is not a JSON object: $line") }
            }
        }

        assertTrue(events.isNotEmpty(), "no log events captured")
        events.forEach { event ->
            listOf("@timestamp", "level", "message", "logger_name").forEach { key ->
                assertTrue(key in event, "missing '$key' in $event")
            }
            assertEquals(environment, event.string("deployment.environment.name"))
            assertEquals("logbook", event.string("service.name"))
        }

        val access = events.firstOrNull { it.string("message") == "GET /openapi 200" }
            ?: fail("no access log for GET /openapi\n$stdout")
        val status = access["http.response.status_code"] as? JsonPrimitive
        assertTrue(status != null && !status.isString, "status code should be numeric in $access")
        assertEquals("GET", access.string("http.request.method"))
        assertEquals("/openapi", access.string("url.path"))
        assertTrue(access.string("requestId")?.isNotBlank() == true, "missing requestId in $access")

        val notFound = events.firstOrNull { it.string("url.path") == "/api/missing" && "http.response.status_code" in it }
            ?: fail("no access log for 404 request\n$stdout")
        assertEquals("404", notFound.string("http.response.status_code"))
    }

    @Test
    fun `missing APP_KTOR_ENV refuses to boot and still logs json`() {
        val app = AppProcess.start(null, postgres, vault, redis)
        val exitCode = app.use { it.awaitExit() }
        assertNotEquals(0, exitCode, "app should refuse to boot without KTOR_ENV\n${app.stdout}")

        val events = parseEvents(app.stdout)
        assertTrue(
            events.any { it.string("level") == "ERROR" && "APP_KTOR_ENV is not set" in it.toString() },
            "expected a JSON error about the missing APP_KTOR_ENV\n${app.stdout}",
        )
    }

    @Test
    fun `good boot loads the db credentials from vault`() {
        val app = AppProcess.start("test", postgres, vault, redis)
        app.use {
            it.awaitHealthy()
            assertEquals(200, it.get("/openapi"))
        }
        val events = parseEvents(app.stdout.replace(ANSI, ""))
        val loaded = events.firstOrNull { it.string("message") == "Loaded secrets from Vault" }
            ?: fail("no 'Loaded secrets from Vault' event\n${app.stdout}")
        assertEquals("secret/logbook/test", loaded.string("vault.path"))
        val sources = events.firstOrNull { it.string("message") == "Resolved secrets" }?.get("secret_sources")?.jsonObject
            ?: fail("no 'Resolved secrets' event\n${app.stdout}")
        assertEquals(mapOf("APP_DB_USER" to "vault", "APP_DB_PASSWORD" to "vault"), sources.mapValues { it.value.jsonPrimitive.content })
    }

    @Test
    fun `bad vault token refuses to boot and says why`() {
        val app = AppProcess.start("test", postgres, vault, redis, vaultToken = "not-the-token")
        val exitCode = app.use { it.awaitExit() }
        assertNotEquals(0, exitCode, "app should refuse to boot with a bad Vault token\n${app.stdout}")

        val events = parseEvents(app.stdout.replace(ANSI, ""))
        assertTrue(
            events.any { it.string("level") == "ERROR" && "Vault returned HTTP 403" in it.toString() && "APP_VAULT_TOKEN is invalid" in it.toString() },
            "expected a JSON error explaining the 403 from Vault\n${app.stdout}",
        )
        assertFalse(events.any { it.string("message") == "Loaded secrets from Vault" }, "must not claim success\n${app.stdout}")
    }

    @Test
    fun `unknown deployment environment refuses to boot and still logs json`() {
        val app = AppProcess.start("qa", postgres, vault, redis)
        val exitCode = app.use { it.awaitExit() }
        assertNotEquals(0, exitCode, "app should refuse to boot\n${app.stdout}")

        val events = parseEvents(app.stdout)
        assertTrue(
            events.any { it.string("level") == "ERROR" && "APP_KTOR_ENV must be one of dev, test, staging, prod" in it.toString() && "qa" in it.toString() },
            "expected a JSON error rejecting APP_KTOR_ENV=qa\n${app.stdout}",
        )
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun parseEvents(stdout: String): List<JsonObject> = runCatching {
        Json.decodeToSequence<JsonElement>(stdout.byteInputStream(), DecodeSequenceMode.WHITESPACE_SEPARATED)
            .map { it.jsonObject }
            .toList()
    }.getOrElse { fail("stdout is not a stream of JSON objects: ${it.message}\n$stdout") }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.content
}

private class AppProcess(private val process: Process, private val port: Int) : AutoCloseable {
    private val output = StringBuffer()
    private val reader = thread(isDaemon = true, name = "app-stdout") {
        process.inputStream.bufferedReader().forEachLine { output.append(it).append('\n') }
    }
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()

    val stdout: String
        get() = output.toString()

    fun get(path: String): Int = http.send(
        HttpRequest.newBuilder(URI("http://localhost:$port$path")).timeout(Duration.ofSeconds(10)).GET().build(),
        HttpResponse.BodyHandlers.discarding(),
    ).statusCode()

    fun awaitHealthy(timeout: Duration = Duration.ofSeconds(60)) {
        val deadline = System.nanoTime() + timeout.toNanos()
        while (System.nanoTime() < deadline) {
            if (!process.isAlive) fail("app exited with ${process.exitValue()} before becoming healthy\n$stdout")
            if (runCatching { get("/health") }.getOrNull() == 200) return
            Thread.sleep(250)
        }
        fail("app did not become healthy within $timeout\n$stdout")
    }

    fun awaitOutput(vararg fragments: String, timeout: Duration = Duration.ofSeconds(10)) {
        val deadline = System.nanoTime() + timeout.toNanos()
        while (System.nanoTime() < deadline) {
            val plain = stdout.replace(ANSI, "")
            if (fragments.all { it in plain }) return
            Thread.sleep(50)
        }
        fail("expected ${fragments.toList()} in stdout within $timeout\n$stdout")
    }

    fun awaitExit(timeout: Duration = Duration.ofSeconds(60)): Int {
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) fail("app did not exit within $timeout\n$stdout")
        reader.join(5_000)
        return process.exitValue()
    }

    override fun close() {
        if (process.isAlive) {
            process.destroy()
            if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        }
        reader.join(5_000)
    }

    companion object {
        fun start(environment: String?, postgres: PostgreSQLContainer, vault: TestVault, redis: GenericContainer<*>, vaultToken: String = VAULT_TOKEN): AppProcess {
            val port = ServerSocket(0).use { it.localPort }
            val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
            val jar = System.getProperty("e2e.jar") ?: error("e2e.jar system property is not set")
            val process = ProcessBuilder(java, "-jar", jar)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .apply {
                    environment().apply {
                        keys.removeIf { it.startsWith("APP_") && it != "APP_VAULT_ENABLED" }
                        if (environment != null) put("APP_KTOR_ENV", environment)
                        put("APP_PORT", port.toString())
                        put("APP_DB_URL", postgres.jdbcUrl)
                        put("APP_SESSION_STORE", "redis")
                        put("APP_REDIS_URL", redis.redisUrl())
                        put("APP_VAULT_ADDR", vault.httpHostAddress)
                        put("APP_VAULT_TOKEN", vaultToken)
                        put("APP_DATADOG_ENABLED", "false")
                    }
                }
                .start()
            return AppProcess(process, port)
        }
    }
}
