package com.andxyz.logbook

import com.andxyz.logbook.entries.Entry
import com.andxyz.logbook.entries.EntryRepository
import com.andxyz.logbook.entries.NewEntry
import com.andxyz.logbook.plugins.AppJson
import com.andxyz.logbook.plugins.configureHttp
import com.andxyz.logbook.plugins.configureRouting
import com.andxyz.logbook.plugins.configureSerialization
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals

/** Fast slice test (like @WebMvcTest): routes + plugins against an in-memory repository. */
class EntryRoutesTest {
    private class FakeRepo : EntryRepository {
        private val seq = AtomicLong()
        private val store = ConcurrentHashMap<Long, Entry>()
        override suspend fun all() = store.values.sortedByDescending { it.id }
        override suspend fun find(id: Long) = store[id]
        override suspend fun create(entry: NewEntry) =
            Entry(seq.incrementAndGet(), entry.title, entry.body, Instant.now().toString()).also { store[it.id] = it }
        override suspend fun delete(id: Long) = store.remove(id) != null
    }

    private fun withApp(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            configureSerialization()
            configureHttp()
            configureRouting(FakeRepo())
        }
        block()
    }

    @Test
    fun `create then fetch entry`() = withApp {
        val client = createClient { install(ContentNegotiation) { json(AppJson) } }

        val created = client.post("/api/entries") {
            contentType(ContentType.Application.Json)
            setBody(NewEntry("First", "Hello"))
        }
        assertEquals(HttpStatusCode.Created, created.status)
        val entry = created.body<Entry>()

        val fetched = client.get("/api/entries/${entry.id}").body<Entry>()
        assertEquals("First", fetched.title)
    }

    @Test
    fun `blank title is rejected`() = withApp {
        val response = client.post("/api/entries") {
            contentType(ContentType.Application.Json)
            setBody("""{"title":" ","body":"x"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `missing entry is 404`() = withApp {
        assertEquals(HttpStatusCode.NotFound, client.get("/api/entries/999").status)
    }
}
