package com.andxyz.logbook.slices.tags

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.logbooks.LogbookRepository
import com.andxyz.logbook.slices.logbooks.NewLogbook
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonObject

/** The tag routes against fake repositories: request parsing and how each repository result becomes a response. */
class TagRoutesTest {
  private val userId = 42L
  private val created = Instant.parse("2026-12-09T14:00:00Z")

  private fun tag(id: Long = 9, name: String = "Boat trailer", global: Boolean = false) =
    Tag(id, PublicId(id), if (global) 999 else userId, name, global, created, created)

  private fun logbook(id: Long = 7) = Logbook(id, PublicId(id), userId, "Toyota Sienna", true, created, created)

  private class FakeTags : TagRepository {
    var createResult: Tag? = null
    var changeResult: TagChange = TagChange.NotFound
    var visible: Tag? = null
    var listResult: Page<Tag>? = Page(emptyList(), hasMore = false)
    var untagResult = true
    val calls = mutableListOf<String>()

    override suspend fun create(userId: Long, name: String): Tag? = createResult.also { calls += "create $userId $name" }

    override suspend fun listVisible(userId: Long, limit: Int, cursor: PageCursor?): Page<Tag>? = listResult.also {
      calls += "list $userId $limit ${cursor?.direction}"
    }

    override suspend fun findVisible(userId: Long, publicId: PublicId): Tag? = visible

    override suspend fun rename(userId: Long, publicId: PublicId, name: String): TagChange = changeResult.also { calls += "rename $name" }

    override suspend fun delete(userId: Long, publicId: PublicId): TagChange = changeResult

    override suspend fun tag(logbookId: Long, tagId: Long) {
      calls += "tag $logbookId $tagId"
    }

    override suspend fun untag(logbookId: Long, tagId: Long): Boolean = untagResult.also { calls += "untag $logbookId $tagId" }

    override suspend fun tagsFor(logbookId: Long): List<Tag> = listOfNotNull(visible)
  }

  private class FakeLogbooks(var found: Logbook? = null) : LogbookRepository {
    override suspend fun create(logbook: NewLogbook): Logbook = error("not used")

    override suspend fun findForUser(userId: Long, publicId: PublicId): Logbook? = found

    override suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook? = error("not used")

    override suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor?): Page<Logbook>? = error("not used")
  }

  private fun ApplicationTestBuilder.app(tags: FakeTags, logbooks: FakeLogbooks = FakeLogbooks()) = application {
    routeTestModule {
      tagRoutes(tags)
      logbookTagRoutes(logbooks, tags)
    }
  }

  private val tagPath = "/v1/tags/${PublicId(9).toApiId(IdPrefix.TAG)}"
  private val linkPath = "/v1/logbooks/${PublicId(7).toApiId(IdPrefix.LOGBOOK)}/tags/${PublicId(9).toApiId(IdPrefix.TAG)}"

  @Test
  fun `toResponse writes the api shape of a tag`() {
    val json = AppJson.encodeToJsonElement(TagResponse.serializer(), tag(global = true).toResponse()).jsonObject
    assertEquals(setOf("id", "object", "name", "is_global_tag", "created_at", "updated_at"), json.keys)
    assertEquals("tag_0000000000009", json.text("id"))
    assertEquals("tag", json.text("object"))
    assertEquals("true", json.text("is_global_tag"))
    assertEquals("2026-12-09T14:00:00Z", json.text("created_at"))
  }

  @Test
  fun `create passes the signed-in user and the name to the repository`() = testApplication {
    val tags = FakeTags().apply { createResult = tag() }
    app(tags)
    val response = signedInAs(userId).sendJson(HttpMethod.Post, "/v1/tags", """{"name":"Boat trailer"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    assertEquals("tag_0000000000009", response.json().text("id"))
    assertEquals(listOf("create 42 Boat trailer"), tags.calls)
  }

  @Test
  fun `a name has at most 50 characters, counted as code points`() = testApplication {
    val tags = FakeTags().apply { createResult = tag() }
    app(tags)
    val client = signedInAs(userId)
    val fiftyCars = "🚗".repeat(50) // 100 UTF-16 chars, 50 code points
    assertEquals(HttpStatusCode.Created, client.sendJson(HttpMethod.Post, "/v1/tags", """{"name":"$fiftyCars"}""").status)

    val tooLong = client.sendJson(HttpMethod.Post, "/v1/tags", """{"name":"${"x".repeat(51)}"}""")
    assertEquals(listOf("too_long" to "#/name"), tooLong.json().fieldErrors())
    assertEquals(1, tags.calls.size, "an invalid body must not reach the repository")
  }

  @Test
  fun `a taken name is 409, and the detail names it`() = testApplication {
    app(FakeTags())
    val response = signedInAs(userId).sendJson(HttpMethod.Post, "/v1/tags", """{"name":"Kayak"}""")
    assertEquals(HttpStatusCode.Conflict, response.status)
    val problem = response.json()
    assertEquals("tag_name_taken", problem.text("code"))
    assertTrue("Kayak" in problem.text("detail"), problem.text("detail"))
  }

  @Test
  fun `rename turns each repository result into its response`() = testApplication {
    val tags = FakeTags()
    app(tags)
    val client = signedInAs(userId)

    tags.changeResult = TagChange.Done(tag(name = "Kayak"))
    val done = client.sendJson(HttpMethod.Patch, tagPath, """{"name":"Kayak"}""")
    assertEquals(HttpStatusCode.OK, done.status)
    assertEquals("Kayak", done.json().text("name"))

    val expected =
      mapOf(
        TagChange.NotFound to (HttpStatusCode.NotFound to "not_found"),
        TagChange.GlobalTag to (HttpStatusCode.Forbidden to "tag_read_only"),
        TagChange.NameTaken to (HttpStatusCode.Conflict to "tag_name_taken"),
      )
    expected.forEach { (result, status) ->
      tags.changeResult = result
      val response = client.sendJson(HttpMethod.Patch, tagPath, """{"name":"Kayak"}""")
      assertEquals(status, response.status to response.json().text("code"), "$result")
    }
    assertEquals(4, tags.calls.count { it == "rename Kayak" })
  }

  @Test
  fun `rename refuses every read-only field with its own pointer`() = testApplication {
    val tags = FakeTags()
    app(tags)
    val body = """{"id":"tag_0000000000009","object":"tag","is_global_tag":false,"created_at":"x","updated_at":"x"}"""
    val errors = signedInAs(userId).sendJson(HttpMethod.Patch, tagPath, body).json().fieldErrors()
    val readOnly = listOf("id", "object", "is_global_tag", "created_at", "updated_at").map { "field_read_only" to "#/$it" }
    assertEquals(readOnly + ("field_required" to "#/name"), errors)
    assertEquals(emptyList(), tags.calls)
  }

  @Test
  fun `delete answers with the deleted shape, and a global tag is 403`() = testApplication {
    val tags = FakeTags().apply { changeResult = TagChange.Done(tag()) }
    app(tags)
    val client = signedInAs(userId)
    val deleted = client.delete(tagPath)
    assertEquals(HttpStatusCode.OK, deleted.status)
    assertEquals(AppJson.parseToJsonElement("""{"id":"tag_0000000000009","object":"tag","deleted":true}"""), deleted.json())

    tags.changeResult = TagChange.GlobalTag
    assertEquals("tag_read_only", client.delete(tagPath).json().text("code"))
  }

  @Test
  fun `a cursor that the repository cannot find is cursor_invalid`() = testApplication {
    val tags = FakeTags().apply { listResult = null }
    app(tags)
    val response = signedInAs(userId).get("/v1/tags?ending_before=tag_0000000000009")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    assertEquals(listOf("cursor_invalid" to "?ending_before"), response.json().fieldErrors())
    assertEquals(listOf("list 42 25 ENDING_BEFORE"), tags.calls)
  }

  @Test
  fun `put links the internal ids of the logbook and the tag`() = testApplication {
    val tags = FakeTags().apply { visible = tag(id = 9) }
    app(tags, FakeLogbooks(found = logbook(id = 7)))
    assertEquals(HttpStatusCode.NoContent, signedInAs(userId).put(linkPath).status)
    assertEquals(listOf("tag 7 9"), tags.calls)
  }

  @Test
  fun `the logbook tag routes say which id was not found`() = testApplication {
    val tags = FakeTags()
    val logbooks = FakeLogbooks()
    app(tags, logbooks)
    val client = signedInAs(userId)
    assertEquals("No such logbook", client.put(linkPath).json().text("detail"))

    logbooks.found = logbook()
    assertEquals("No such tag", client.put(linkPath).json().text("detail"))

    tags.visible = tag()
    tags.untagResult = false
    val detach = client.delete(linkPath)
    assertEquals(HttpStatusCode.NotFound, detach.status)
    assertEquals("The logbook does not have this tag", detach.json().text("detail"))
    assertNull(tags.calls.find { it.startsWith("tag ") }, "a failed lookup must not link anything")
  }
}
