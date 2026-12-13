package com.andxyz.logbook.slices.demo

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
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

private const val DEMO_USER_IDS = "SELECT id FROM users WHERE google_subject LIKE 'demo:%'"

@Testcontainers(disabledWithoutDocker = true)
class DemoSeedTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
    private val seededAt = Instant.parse("2026-12-12T15:00:00Z")
  }

  private val cast = demoCast(seededAt)

  private fun removeDemoUsers() = db.execute("DELETE FROM users WHERE google_subject LIKE 'demo:%'") // as `mise run app_db_demo_reset`

  private fun freshSeed() {
    removeDemoUsers()
    seedDemoData(db.database, seededAt)
  }

  private fun count(table: String, where: String) = db.query("SELECT count(*) FROM $table WHERE $where").single().toInt()

  private fun counts() =
    listOf(
      count("users", "google_subject LIKE 'demo:%'"),
      count("logbooks", "user_id IN ($DEMO_USER_IDS)"),
      count("txs", "logbook_id IN (SELECT id FROM logbooks WHERE user_id IN ($DEMO_USER_IDS))"),
      count("tags", "user_id IN ($DEMO_USER_IDS)"),
    )

  private fun txSnapshot() = db.query("SELECT md5(string_agg(id || ' ' || updated_at, ',' ORDER BY id)) FROM txs").single()

  private suspend fun ApplicationTestBuilder.signedInAs(user: String): HttpClient = cookieClient().also { it.devLogin(user) }

  private suspend fun HttpResponse.json(): JsonObject = AppJson.parseToJsonElement(bodyAsText()).jsonObject

  private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

  private fun JsonObject.data() = getValue("data").jsonArray.map { it.jsonObject }

  @Test
  fun `a first run adds the cast, and a second run changes nothing`() {
    removeDemoUsers()
    assertEquals(cast.map { it.name }, seedDemoData(db.database, seededAt))
    val expected =
      listOf(
        cast.size,
        cast.sumOf { it.logbooks.size },
        cast.sumOf { user -> user.logbooks.sumOf { it.txs.size } },
        cast.sumOf { it.ownTags.size },
      )
    assertEquals(expected, counts())
    val snapshot = txSnapshot()

    assertEquals(emptyList(), seedDemoData(db.database, seededAt + Duration.ofDays(40)))
    assertEquals(expected, counts())
    assertEquals(snapshot, txSnapshot())
  }

  @Test
  fun `a demo user that exists keeps its rows`() {
    removeDemoUsers()
    db.execute(
      "INSERT INTO users (public_url_slug, google_subject, email, display_name) " +
        "VALUES ('family-man', 'demo:family-man', 'family-man@demo.logbook.test', 'Changed in a demo')",
    )
    assertEquals(cast.map { it.name } - "family-man", seedDemoData(db.database, seededAt))
    assertEquals(0, count("logbooks", "user_id = (SELECT id FROM users WHERE google_subject = 'demo:family-man')"))
    assertEquals("Changed in a demo", db.query("SELECT display_name FROM users WHERE google_subject = 'demo:family-man'").single())
  }

  @Test
  fun `no own tag of a demo user has the name of a global tag`() {
    freshSeed()
    assertEquals(0, count("tags", "user_id IN ($DEMO_USER_IDS) AND name IN (SELECT name FROM tags WHERE is_global_tag)"))
  }

  @Test
  fun `dev login signs in as the demo user, also when a dev user has the same name`() = testApplication {
    application { apiTestModule(db.database) }
    removeDemoUsers()
    assertEquals(0, signedInAs("family-man").get("/v1/logbooks").json().data().size) // makes the user dev:family-man
    seedDemoData(db.database, seededAt)

    val logbooks = signedInAs("family-man").get("/v1/logbooks").json().data()
    assertEquals(setOf("Toyota Sienna", "House", "Home office"), logbooks.map { it.text("name") }.toSet())
    assertEquals(listOf("lb_3ZK8M1QW7T4HC"), logbooks.filter { it.text("is_default") == "true" }.map { it.text("id") })
  }

  @Test
  fun `the IDs of the OpenAPI examples give the rows of the docs`() = testApplication {
    application { apiTestModule(db.database) }
    freshSeed()
    val client = signedInAs("family-man")

    val response = client.get("/v1/txs/tx_7Q2M9X4K1B8ZP")
    assertEquals(HttpStatusCode.OK, response.status)
    val tx = response.json()
    assertEquals(
      listOf("lb_3ZK8M1QW7T4HC", "mr_lube", "mr_lube"),
      listOf("logbook", "provided_by", "original_provided_by").map { tx.text(it) },
    )
    assertEquals(listOf("spend", "89.99", "CAD"), listOf("entry_type", "amount", "currency").map { tx.text(it) })
    assertEquals(
      listOf("ML-44812", "Oil change", "Synthetic oil. Rear wiper blade is worn."),
      listOf("external_id", "title", "body").map { tx.text(it) },
    )
    assertEquals(
      listOf("2026-12-01T20:30:00Z", "2026-12-01T20:35:00Z", "2026-12-01T20:35:00Z"),
      listOf("occurred_at", "created_at", "updated_at").map { tx.text(it) },
    )
    val traits = """{"oil_change":{"viscosity":"0W-20","filter_replaced":true},"engine_air_filter":{},"odometer":{"km":85000}}"""
    assertEquals(AppJson.parseToJsonElement(traits), tx["traits"])
    assertEquals(AppJson.parseToJsonElement("""{"bay":"3","technician":"T-118"}"""), tx["meta"])

    val tags = client.get("/v1/logbooks/lb_3ZK8M1QW7T4HC/tags").json().data()
    assertEquals(listOf("Car", "Family van"), tags.map { it.text("name") })
    assertEquals("tag_3ZK8M1QW7T4HC", tags.single { it.text("name") == "Family van" }.text("id"))

    assertEquals(HttpStatusCode.NotFound, signedInAs("biker").get("/v1/txs/tx_7Q2M9X4K1B8ZP").status)
  }

  @Test
  fun `a provider tx that the owner corrected shows both providers`() = testApplication {
    application { apiTestModule(db.database) }
    freshSeed()
    val client = signedInAs("vanlife")
    val van = client.get("/v1/logbooks").json().data().single { it.text("name") == "Ford Transit van" }.text("id")

    val tx = client.get("/v1/logbooks/$van/txs?external_id=ML-51907").json().data().single()
    assertEquals(listOf("manual", "mr_lube"), listOf("provided_by", "original_provided_by").map { tx.text(it) })
    assertEquals(listOf("2026-11-21T15:35:00Z", "2026-11-23T15:35:00Z"), listOf("created_at", "updated_at").map { tx.text(it) })
  }

  @Test
  fun `the hero logbook fills more than one page`() = testApplication {
    application { apiTestModule(db.database) }
    freshSeed()
    val client = signedInAs("pilot")
    val cessna = client.get("/v1/logbooks").json().data().single { it.text("name") == "Cessna 172 trainer" }.text("id")

    val first = client.get("/v1/logbooks/$cessna/txs").json()
    assertEquals(listOf(25, "true"), listOf(first.data().size, first.text("has_more")))
    assertEquals(
      listOf("100-hour inspection", "4312.6"),
      first.data().first().let { listOf(it.text("title"), it.getValue("meta").jsonObject.text("tach_hours")) },
    )

    val second = client.get("/v1/logbooks/$cessna/txs?starting_after=${first.data().last().text("id")}").json()
    assertEquals(listOf(3, "false"), listOf(second.data().size, second.text("has_more")))
  }
}
