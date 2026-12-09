package com.andxyz.logbook.slices.logbooks

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.testing.fieldErrors
import com.andxyz.logbook.testing.json
import com.andxyz.logbook.testing.routeTestModule
import com.andxyz.logbook.testing.sendJson
import com.andxyz.logbook.testing.signedInAs
import com.andxyz.logbook.testing.text
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.jsonObject

/** The logbook routes against a fake repository: request parsing and how each repository result becomes a response. */
class LogbookRoutesTest {
  private val userId = 42L
  private val created = Instant.parse("2026-12-09T14:00:00.123456Z")

  private fun logbook(id: Long = 7, name: String = "Toyota Sienna") = Logbook(id, PublicId(id), userId, name, true, created, created)

  private class FakeLogbooks : LogbookRepository {
    var renameResult: Logbook? = null
    var listResult: Page<Logbook>? = Page(emptyList(), hasMore = false)
    val calls = mutableListOf<String>()

    override suspend fun create(logbook: NewLogbook): Logbook =
      Logbook(1, PublicId(1), logbook.userId, logbook.name, false, Instant.EPOCH, Instant.EPOCH).also {
        calls += "create ${logbook.userId} ${logbook.name}"
      }

    override suspend fun findForUser(userId: Long, publicId: PublicId): Logbook? = null

    override suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook? = renameResult.also {
      calls += "rename $userId ${publicId.value} $name"
    }

    override suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor?): Page<Logbook>? = listResult.also {
      calls += "list $userId $limit ${cursor?.direction}"
    }
  }

  private fun ApplicationTestBuilder.app(logbooks: FakeLogbooks) = application { routeTestModule { logbookRoutes(logbooks) } }

  private val path = "/v1/logbooks/${PublicId(7).toApiId(IdPrefix.LOGBOOK)}"

  @Test
  fun `toResponse writes the api shape of a logbook, with microseconds in UTC`() {
    val json = AppJson.encodeToJsonElement(LogbookResponse.serializer(), logbook().toResponse()).jsonObject
    assertEquals(setOf("id", "object", "name", "is_default", "created_at", "updated_at"), json.keys)
    assertEquals("lb_0000000000007", json.text("id"))
    assertEquals("logbook", json.text("object"))
    assertEquals("true", json.text("is_default"))
    assertEquals("2026-12-09T14:00:00.123456Z", json.text("created_at"))
  }

  @Test
  fun `create passes the signed-in user and the name to the repository`() = testApplication {
    val logbooks = FakeLogbooks()
    app(logbooks)
    val response = signedInAs(userId).sendJson(HttpMethod.Post, "/v1/logbooks", """{"name":"Toyota Sienna"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    assertEquals(listOf("create 42 Toyota Sienna"), logbooks.calls)
  }

  @Test
  fun `a name has at most 100 characters, counted as code points`() = testApplication {
    val logbooks = FakeLogbooks()
    app(logbooks)
    val client = signedInAs(userId)
    val hundredHouses = "🏠".repeat(100) // 200 UTF-16 chars, 100 code points
    assertEquals(HttpStatusCode.Created, client.sendJson(HttpMethod.Post, "/v1/logbooks", """{"name":"$hundredHouses"}""").status)

    val tooLong = client.sendJson(HttpMethod.Post, "/v1/logbooks", """{"name":"${"x".repeat(101)}"}""")
    assertEquals(listOf("too_long" to "#/name"), tooLong.json().fieldErrors())
    val notString = client.sendJson(HttpMethod.Post, "/v1/logbooks", """{"name":42}""")
    assertEquals(listOf("name_invalid" to "#/name"), notString.json().fieldErrors())
    assertEquals(1, logbooks.calls.size, "an invalid body must not reach the repository")
  }

  @Test
  fun `rename sends the decoded public id, and a missing logbook is 404`() = testApplication {
    val logbooks = FakeLogbooks()
    app(logbooks)
    val client = signedInAs(userId)
    val missing = client.sendJson(HttpMethod.Patch, path, """{"name":"House"}""")
    assertEquals(HttpStatusCode.NotFound, missing.status)
    assertEquals("not_found", missing.json().text("code"))

    logbooks.renameResult = logbook(name = "House")
    val renamed = client.sendJson(HttpMethod.Patch, path, """{"name":"House"}""")
    assertEquals(HttpStatusCode.OK, renamed.status)
    assertEquals("House", renamed.json().text("name"))
    assertEquals(listOf("rename 42 7 House", "rename 42 7 House"), logbooks.calls)
  }

  @Test
  fun `rename refuses is_default, because PATCH v1 me changes the default`() = testApplication {
    val logbooks = FakeLogbooks()
    app(logbooks)
    val errors = signedInAs(userId).sendJson(HttpMethod.Patch, path, """{"name":"House","is_default":false}""").json().fieldErrors()
    assertEquals(listOf("field_read_only" to "#/is_default"), errors)
    assertEquals(emptyList(), logbooks.calls)
  }

  @Test
  fun `a cursor that the repository cannot find is cursor_invalid`() = testApplication {
    val logbooks = FakeLogbooks().apply { listResult = null }
    app(logbooks)
    val response = signedInAs(userId).get("/v1/logbooks?limit=3&starting_after=lb_0000000000007")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    assertEquals(listOf("cursor_invalid" to "?starting_after"), response.json().fieldErrors())
    assertEquals(listOf("list 42 3 STARTING_AFTER"), logbooks.calls)
  }

  @Test
  fun `the list passes has_more through`() = testApplication {
    val logbooks = FakeLogbooks().apply { listResult = Page(listOf(logbook()), hasMore = true) }
    app(logbooks)
    val list = signedInAs(userId).get("/v1/logbooks").json()
    assertEquals("list", list.text("object"))
    assertEquals("true", list.text("has_more"))
    assertEquals(listOf("list 42 25 null"), logbooks.calls)
  }
}
