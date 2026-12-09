package com.andxyz.logbook.slices.tags

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.testing.apiTestModule
import com.andxyz.logbook.testing.cookieClient
import com.andxyz.logbook.testing.devLogin
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class TagApiTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
    private val GLOBAL_TAGS = listOf("Boat", "Car", "Cottage", "House", "Motorcycle", "RV", "Truck")
  }

  private fun newUserName() = "u-" + UUID.randomUUID().toString().take(8)

  private suspend fun ApplicationTestBuilder.signedIn(user: String = newUserName()): HttpClient = cookieClient().also { it.devLogin(user) }

  private suspend fun HttpClient.createTag(body: String): HttpResponse =
    post("/v1/tags") {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  private suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

  private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

  @Test
  fun `create needs a session`() = testApplication {
    application { apiTestModule(db.database) }
    val response = client.createTag("""{"name":"Boat trailer"}""")
    assertEquals(HttpStatusCode.Unauthorized, response.status)
    assertEquals("unauthenticated", response.json().text("code"))
  }

  @Test
  fun `create returns the user's own tag`() = testApplication {
    application { apiTestModule(db.database) }
    val response = signedIn().createTag("""{"name":"Boat trailer"}""")
    assertEquals(HttpStatusCode.Created, response.status)
    val tag = response.json()
    assertEquals(setOf("id", "object", "name", "is_global_tag", "created_at", "updated_at"), tag.keys)
    assertTrue(Regex("^tag_[0-9A-Z]{13}$").matches(tag.text("id")), tag.text("id"))
    assertEquals("tag", tag.text("object"))
    assertEquals("Boat trailer", tag.text("name"))
    assertEquals(false, tag.getValue("is_global_tag").jsonPrimitive.boolean)
    assertTrue(tag.text("created_at").endsWith("Z"), tag.text("created_at"))
  }

  @Test
  fun `a name is taken by the same user in any case, and by a global tag`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    assertEquals(HttpStatusCode.Created, client.createTag("""{"name":"Boat trailer"}""").status)

    val again = client.createTag("""{"name":"BOAT TRAILER"}""")
    assertEquals(HttpStatusCode.Conflict, again.status)
    assertEquals("tag_name_taken", again.json().text("code"))
    assertEquals("tag_name_taken", client.createTag("""{"name":"car"}""").json().text("code"))
    assertEquals(HttpStatusCode.Created, signedIn().createTag("""{"name":"Boat trailer"}""").status)
  }

  private suspend fun HttpClient.tagNames(query: String = "", path: String = "/v1/tags"): List<String> =
    get("$path$query").json().getValue("data").jsonArray.map { it.jsonObject.text("name") }

  @Test
  fun `a new user sees only the global tags, by name`() = testApplication {
    application { apiTestModule(db.database) }
    val response = signedIn().get("/v1/tags")
    assertEquals(HttpStatusCode.OK, response.status)
    val list = response.json()
    assertEquals("list", list.text("object"))
    assertEquals(false, list.getValue("has_more").jsonPrimitive.boolean)
    val data = list.getValue("data").jsonArray.map { it.jsonObject }
    assertEquals(GLOBAL_TAGS, data.map { it.text("name") })
    assertTrue(data.all { it.getValue("is_global_tag").jsonPrimitive.boolean })
  }

  @Test
  fun `the list mixes own and global tags, and pages forward and back`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    listOf("boat trailer", "Zodiac", "aa first").forEach {
      assertEquals(HttpStatusCode.Created, client.createTag("""{"name":"$it"}""").status)
    }
    val all = listOf("aa first", "Boat", "boat trailer", "Car", "Cottage", "House", "Motorcycle", "RV", "Truck", "Zodiac")
    assertEquals(all, client.tagNames())

    val ids = client.get("/v1/tags").json().getValue("data").jsonArray.map { it.jsonObject.text("id") }
    val first = client.get("/v1/tags?limit=4").json()
    assertEquals(true, first.getValue("has_more").jsonPrimitive.boolean)
    assertEquals(all.take(4), client.tagNames("?limit=4"))
    assertEquals(all.subList(4, 8), client.tagNames("?limit=4&starting_after=${ids[3]}"))
    assertEquals(all.subList(8, 10), client.tagNames("?limit=4&starting_after=${ids[7]}"))
    assertEquals(all.subList(4, 8), client.tagNames("?limit=4&ending_before=${ids[8]}"))
  }

  @Test
  fun `another user's tags never show, and cannot be a cursor`() = testApplication {
    application { apiTestModule(db.database) }
    val owner = signedIn()
    val secret = owner.createTag("""{"name":"Secret project"}""").json().text("id")
    val other = signedIn()
    assertEquals(GLOBAL_TAGS, other.tagNames())
    val response = other.get("/v1/tags?starting_after=$secret")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    assertEquals("cursor_invalid", response.json().getValue("errors").jsonArray[0].jsonObject.text("code"))
  }

  @Test
  fun `get reads an own tag and a global tag, and hides another user's tag`() = testApplication {
    application { apiTestModule(db.database) }
    val owner = signedIn()
    val created = owner.createTag("""{"name":"Boat trailer"}""").json()
    val own = owner.get("/v1/tags/${created.text("id")}")
    assertEquals(HttpStatusCode.OK, own.status)
    assertEquals(created, own.json())

    val carId = owner.get("/v1/tags").json().getValue("data").jsonArray.map { it.jsonObject }.single { it.text("name") == "Car" }.text("id")
    val car = owner.get("/v1/tags/$carId").json()
    assertEquals("Car", car.text("name"))
    assertEquals(true, car.getValue("is_global_tag").jsonPrimitive.boolean)

    val hidden = signedIn().get("/v1/tags/${created.text("id")}")
    assertEquals(HttpStatusCode.NotFound, hidden.status)
    assertEquals("not_found", hidden.json().text("code"))
  }

  @Test
  fun `get needs a tag ID`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    assertEquals("id_invalid", client.get("/v1/tags/lb_0000000000001").json().text("code"))
    assertEquals("id_invalid", client.get("/v1/tags/tag_lowercase").json().text("code"))
    assertEquals(HttpStatusCode.NotFound, client.get("/v1/tags/tag_0000000000001").status)
  }

  private suspend fun HttpClient.renameTag(id: String, body: String): HttpResponse =
    patch("/v1/tags/$id") {
      contentType(ContentType.Application.Json)
      setBody(body)
    }

  private suspend fun HttpClient.globalTagId(name: String): String =
    get("/v1/tags").json().getValue("data").jsonArray.map { it.jsonObject }.single { it.text("name") == name }.text("id")

  @Test
  fun `rename changes an own tag, and the same name writes nothing`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val id = client.createTag("""{"name":"boat trailer"}""").json().text("id")

    val renamed = client.renameTag(id, """{"name":"Utility trailer"}""")
    assertEquals(HttpStatusCode.OK, renamed.status)
    val tag = renamed.json()
    assertEquals(id, tag.text("id"))
    assertEquals("Utility trailer", tag.text("name"))

    val same = client.renameTag(id, """{"name":"Utility trailer"}""").json()
    assertEquals(tag.text("updated_at"), same.text("updated_at"))

    val caseOnly = client.renameTag(id, """{"name":"utility TRAILER"}""").json()
    assertEquals("utility TRAILER", caseOnly.text("name"))
  }

  @Test
  fun `rename refuses a taken name, a global tag and another user's tag`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val id = client.createTag("""{"name":"Trailer"}""").json().text("id")
    client.createTag("""{"name":"Kayak"}""")

    assertEquals("tag_name_taken", client.renameTag(id, """{"name":"KAYAK"}""").json().text("code"))
    val global = client.renameTag(id, """{"name":"car"}""")
    assertEquals(HttpStatusCode.Conflict, global.status)
    assertEquals("tag_name_taken", global.json().text("code"))

    val readOnly = client.renameTag(client.globalTagId("Car"), """{"name":"Automobile"}""")
    assertEquals(HttpStatusCode.Forbidden, readOnly.status)
    assertEquals("tag_read_only", readOnly.json().text("code"))

    assertEquals(HttpStatusCode.NotFound, signedIn().renameTag(id, """{"name":"Mine now"}""").status)
    val fields = client.renameTag(id, """{"name":"Trailer","is_global_tag":true}""").json()
    assertEquals("field_read_only", fields.getValue("errors").jsonArray[0].jsonObject.text("code"))
  }

  @Test
  fun `delete removes an own tag once`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val id = client.createTag("""{"name":"Old trailer"}""").json().text("id")

    val deleted = client.delete("/v1/tags/$id")
    assertEquals(HttpStatusCode.OK, deleted.status)
    assertEquals(AppJson.parseToJsonElement("""{"id":"$id","object":"tag","deleted":true}"""), deleted.json())
    assertEquals(HttpStatusCode.NotFound, client.get("/v1/tags/$id").status)
    assertEquals(HttpStatusCode.NotFound, client.delete("/v1/tags/$id").status)
    assertEquals(HttpStatusCode.Created, client.createTag("""{"name":"Old trailer"}""").status)
  }

  @Test
  fun `delete refuses a global tag and another user's tag`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val global = client.delete("/v1/tags/${client.globalTagId("House")}")
    assertEquals(HttpStatusCode.Forbidden, global.status)
    assertEquals("tag_read_only", global.json().text("code"))

    val id = client.createTag("""{"name":"Kayak"}""").json().text("id")
    assertEquals(HttpStatusCode.NotFound, signedIn().delete("/v1/tags/$id").status)
    assertEquals(HttpStatusCode.OK, client.get("/v1/tags/$id").status)
  }

  private suspend fun HttpClient.createLogbook(name: String): String =
    post("/v1/logbooks") {
        contentType(ContentType.Application.Json)
        setBody("""{"name":"$name"}""")
      }
      .json()
      .text("id")

  @Test
  fun `put attaches a global tag and an own tag, and a second put is the same`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val name = "Sienna ${UUID.randomUUID()}"
    val logbook = client.createLogbook(name)
    val own = client.createTag("""{"name":"Family van"}""").json().text("id")
    val car = client.globalTagId("Car")

    assertEquals(HttpStatusCode.NoContent, client.put("/v1/logbooks/$logbook/tags/$car").status)
    assertEquals(HttpStatusCode.NoContent, client.put("/v1/logbooks/$logbook/tags/$own").status)
    assertEquals(HttpStatusCode.NoContent, client.put("/v1/logbooks/$logbook/tags/$own").status)
    val links = "SELECT count(*) FROM logbooks_tags JOIN logbooks ON logbooks.id = logbook_id WHERE logbooks.name = '$name'"
    assertEquals(listOf("2"), db.query(links))
  }

  @Test
  fun `put hides another user's logbook and tag`() = testApplication {
    application { apiTestModule(db.database) }
    val owner = signedIn()
    val ownersLogbook = owner.createLogbook("House")
    val ownersTag = owner.createTag("""{"name":"Renovation"}""").json().text("id")
    val other = signedIn()
    val othersLogbook = other.createLogbook("Cottage")

    val logbook = other.put("/v1/logbooks/$ownersLogbook/tags/${other.globalTagId("House")}")
    assertEquals(HttpStatusCode.NotFound, logbook.status)
    assertEquals("not_found", logbook.json().text("code"))
    assertEquals(HttpStatusCode.NotFound, other.put("/v1/logbooks/$othersLogbook/tags/$ownersTag").status)
    assertEquals("id_invalid", other.put("/v1/logbooks/$othersLogbook/tags/$othersLogbook").json().text("code"))
  }

  @Test
  fun `the logbook tag list shows the attached tags by name, and drops a deleted tag`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.createLogbook("Toyota Sienna")
    assertEquals(emptyList(), client.tagNames("", "/v1/logbooks/$logbook/tags"))

    val van = client.createTag("""{"name":"family van"}""").json().text("id")
    client.put("/v1/logbooks/$logbook/tags/$van")
    client.put("/v1/logbooks/$logbook/tags/${client.globalTagId("Car")}")
    val list = client.get("/v1/logbooks/$logbook/tags").json()
    assertEquals(false, list.getValue("has_more").jsonPrimitive.boolean)
    assertEquals(listOf("Car", "family van"), client.tagNames("", "/v1/logbooks/$logbook/tags"))

    client.delete("/v1/tags/$van")
    assertEquals(listOf("Car"), client.tagNames("", "/v1/logbooks/$logbook/tags"))
  }

  @Test
  fun `the logbook tag list hides another user's logbook`() = testApplication {
    application { apiTestModule(db.database) }
    val logbook = signedIn().createLogbook("House")
    val response = signedIn().get("/v1/logbooks/$logbook/tags")
    assertEquals(HttpStatusCode.NotFound, response.status)
    assertEquals("not_found", response.json().text("code"))
  }

  @Test
  fun `delete takes a tag off a logbook once, and the tag stays`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val logbook = client.createLogbook("Toyota Sienna")
    val car = client.globalTagId("Car")
    client.put("/v1/logbooks/$logbook/tags/$car")

    assertEquals(HttpStatusCode.NoContent, client.delete("/v1/logbooks/$logbook/tags/$car").status)
    assertEquals(emptyList(), client.tagNames("", "/v1/logbooks/$logbook/tags"))
    val again = client.delete("/v1/logbooks/$logbook/tags/$car")
    assertEquals(HttpStatusCode.NotFound, again.status)
    assertEquals("not_found", again.json().text("code"))
    assertEquals(HttpStatusCode.OK, client.get("/v1/tags/$car").status)
  }

  @Test
  fun `delete hides another user's logbook`() = testApplication {
    application { apiTestModule(db.database) }
    val owner = signedIn()
    val logbook = owner.createLogbook("House")
    val house = owner.globalTagId("House")
    owner.put("/v1/logbooks/$logbook/tags/$house")

    assertEquals(HttpStatusCode.NotFound, signedIn().delete("/v1/logbooks/$logbook/tags/$house").status)
    assertEquals(listOf("House"), owner.tagNames("", "/v1/logbooks/$logbook/tags"))
  }

  @Test
  fun `a bad name lists every error`() = testApplication {
    application { apiTestModule(db.database) }
    val client = signedIn()
    val response = client.createTag("""{"nmae":"x","is_global_tag":true}""")
    assertEquals(HttpStatusCode.BadRequest, response.status)
    val codes = response.json().getValue("errors").jsonArray.map { it.jsonObject.text("code") }
    assertEquals(listOf("field_unknown", "field_unknown", "field_required"), codes)
    assertEquals(
      "too_long",
      client.createTag("""{"name":"${"x".repeat(51)}"}""").json().getValue("errors").jsonArray[0].jsonObject.text("code"),
    )
    assertEquals("name_invalid", client.createTag("""{"name":"   "}""").json().getValue("errors").jsonArray[0].jsonObject.text("code"))
  }
}
