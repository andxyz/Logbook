package com.andxyz.logbook

import com.andxyz.logbook.db.isUniqueViolation
import com.andxyz.logbook.db.migrate
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.logbooks.NewLogbook
import com.andxyz.logbook.slices.logbooks.SqlDelightLogbookRepository
import com.andxyz.logbook.slices.tags.SqlDelightTagRepository
import com.andxyz.logbook.slices.txs.Money
import com.andxyz.logbook.slices.txs.NewTx
import com.andxyz.logbook.slices.txs.SqlDelightTxRepository
import com.andxyz.logbook.slices.txs.Tx
import com.andxyz.logbook.slices.txs.TxCreateResult
import com.andxyz.logbook.slices.txs.TxEntryType
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.CabinAirFilter
import com.andxyz.logbook.slices.txs.traits.Odometer
import com.andxyz.logbook.slices.txs.traits.OdometerData
import com.andxyz.logbook.slices.txs.traits.OilChange
import com.andxyz.logbook.slices.txs.traits.OilChangeData
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.txs.traits.Warranty
import com.andxyz.logbook.slices.txs.traits.WarrantyData
import com.andxyz.logbook.slices.users.NewUser
import com.andxyz.logbook.slices.users.SYSTEM_SEED_USER_ID
import com.andxyz.logbook.slices.users.SqlDelightUserRepository
import com.andxyz.logbook.slices.users.User
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import java.math.BigDecimal
import java.sql.SQLException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class SchemaTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private val users by lazy { SqlDelightUserRepository(db.database) }
  private val logbooks by lazy { SqlDelightLogbookRepository(db.database) }
  private val tags by lazy { SqlDelightTagRepository(db.database) }
  private val txs by lazy { SqlDelightTxRepository(db.database) }

  private fun unique() = UUID.randomUUID().toString()

  private suspend fun createTx(logbook: Logbook, tx: NewTx): Tx = assertIs<TxCreateResult.Created>(txs.create(logbook, tx)).tx

  private suspend fun newUser(slug: String? = null): User {
    val user = NewUser("google-${unique()}", "${unique()}@example.com", "Sam")
    return users.create(if (slug == null) user else user.copy(publicUrlSlug = slug))
  }

  @Test
  fun `every column has a comment`() {
    val noComment =
      db.query(
        """
        SELECT c.relname || '.' || a.attname
        FROM pg_attribute a
        JOIN pg_class c ON c.oid = a.attrelid
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'public' AND c.relkind = 'r' AND c.relname <> 'flyway_schema_history'
          AND a.attnum > 0 AND NOT a.attisdropped AND col_description(c.oid, a.attnum) IS NULL
        ORDER BY 1
        """,
      )
    assertEquals(emptyList(), noComment, "Add a .comment() to the Exposed table, then run `mise run app_db_comments`")
    val comment =
      db.query(
        "SELECT col_description('txs'::regclass, attnum) FROM pg_attribute WHERE attrelid = 'txs'::regclass AND attname = 'payload'",
      )
    assertTrue(comment.single().startsWith("Trait bag, e.g."), "txs.payload comment: $comment")
  }

  @Test
  fun `kotlin enums match the postgres enums`() {
    assertEquals(TxEntryType.entries.map { it.name.lowercase() }, db.query("SELECT unnest(enum_range(NULL::tx_entry_type))::text"))
  }

  @Test
  fun `users are found by google subject, which is unique`() = runBlocking {
    val user = newUser()
    assertEquals(user, users.findByGoogleSubject(user.googleSubject))
    assertFailsWith<SQLException> { users.create(NewUser(user.googleSubject, "other@example.com", "Other")) }
    Unit
  }

  @Test
  fun `the migrations seed the system seed user, and real users start after it`() = runBlocking {
    val seed = assertNotNull(users.find(SYSTEM_SEED_USER_ID))
    assertEquals("system:seed", seed.googleSubject)
    assertEquals("system-seed@logbook.invalid", seed.email)
    assertEquals("System Seed User", seed.displayName)
    assertEquals("system", seed.publicUrlSlug)
    assertTrue(newUser().id >= 1000, "a real user must never get the seed user's id")
  }

  @Test
  fun `users get a random 16-char public url slug until they pick one`() = runBlocking {
    val first = newUser()
    val second = newUser()
    assertTrue(Regex("^[a-z0-9]{16}$").matches(first.publicUrlSlug), first.publicUrlSlug)
    assertTrue(first.publicUrlSlug != second.publicUrlSlug)
    val picked = newUser(slug = "sam-${unique()}")
    assertTrue(picked.publicUrlSlug.startsWith("sam-"))
    assertFailsWith<SQLException> { newUser(slug = picked.publicUrlSlug) }
    Unit
  }

  @Test
  fun `updated_at changes on update`() = runBlocking {
    val user = newUser()
    db.execute("UPDATE users SET display_name = 'Sam Stevens' WHERE id = ${user.id}")
    val updated = assertNotNull(users.find(user.id))
    assertEquals(user.createdAt, updated.createdAt)
    assertTrue(updated.updatedAt > user.updatedAt, "updated_at should move forward")
  }

  @Test
  fun `logbooks get a random public id`() = runBlocking {
    val user = newUser()
    val logbook = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    assertEquals(logbook, logbooks.findForUser(user.id, logbook.publicId))
    assertEquals(null, logbooks.findForUser(newUser().id, logbook.publicId))
    assertTrue(logbook.publicId.value != logbook.id, "public_id should not be the internal id")
    assertEquals(listOf(logbook), logbooks.listForUser(user.id, limit = 10)?.items)
  }

  @Test
  fun `a user has at most one default logbook`() = runBlocking {
    val user = newUser()
    val first = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    val second = logbooks.create(NewLogbook(user.id, "House"))
    val other = logbooks.create(NewLogbook(newUser().id, "Bike"))
    fun makeDefault(logbook: Logbook) = db.execute("UPDATE logbooks SET is_default = true WHERE id = ${logbook.id}")

    makeDefault(first)
    makeDefault(other)
    val error = assertFailsWith<SQLException> { makeDefault(second) }
    assertTrue(error.isUniqueViolation("logbooks_one_default_per_user"), error.message)
  }

  @Test
  fun `txs round trip their money and traits`() = runBlocking {
    val user = newUser()
    val logbook = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    val occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
    val traits =
      TraitBag.EMPTY.with(OilChange, OilChangeData(viscosity = "0W-20", filterReplaced = true))
        .with(CabinAirFilter, Unit)
        .with(Odometer, OdometerData(km = 85_000))
    val created = createTx(logbook, NewTx(TxProviders.MrLube, Money(TxEntryType.SPEND, BigDecimal("129.9912")), traits, occurredAt))
    val found = assertNotNull(txs.findForUser(user.id, created.publicId))
    assertEquals(created, found)
    assertEquals(null, txs.findForUser(newUser().id, created.publicId))
    assertEquals(logbook.publicId, found.logbookPublicId)
    assertEquals("mr_lube", found.providedBy)
    assertEquals("mr_lube", found.originalProvidedBy)
    assertEquals(BigDecimal("129.9912"), found.money.totalAmount)
    assertEquals("CAD", found.money.currencyCode)
    assertEquals(occurredAt, found.occurredAt)
    assertEquals(85_000, found.traits[Odometer]?.km)
    assertEquals(OilChangeData("0W-20", true), found.traits[OilChange])
    assertTrue(CabinAirFilter in found.traits)
    assertEquals(null, found.traits[Warranty])
    val withOilChange = db.query("SELECT id FROM txs WHERE jsonb_exists(payload, 'oil_change') AND logbook_id = ${logbook.id}")
    assertEquals(listOf(created.id.toString()), withOilChange)
  }

  @Test
  fun `a provider cannot write traits outside its set`() = runBlocking {
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val error =
      assertFailsWith<IllegalArgumentException> {
        txs.create(
          logbook,
          NewTx(
            TxProviders.MrLube,
            Money(TxEntryType.SPEND, BigDecimal.TEN),
            TraitBag.EMPTY.with(Warranty, WarrantyData(months = 24)),
            Instant.now(),
          ),
        )
      }
    assertTrue("warranty" in error.message.orEmpty(), error.message)
  }

  @Test
  fun `a tx needs a provider row`() = runBlocking {
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val free = Money(TxEntryType.SPEND, BigDecimal.ZERO)
    val error =
      assertFailsWith<SQLException> { txs.create(logbook, NewTx(TxProvider("acme", emptySet()), free, TraitBag.EMPTY, Instant.now())) }
    assertTrue("provider_id" in error.message.orEmpty(), error.message)
  }

  @Test
  fun `txs round trip their title, body, meta and external id`() = runBlocking {
    val user = newUser()
    val logbook = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    val money = Money(TxEntryType.SPEND, BigDecimal("89.99"))
    val full =
      NewTx(TxProviders.MrLube, money, TraitBag.EMPTY, Instant.now(), "ML-44812", "Oil change", "Wiper is worn", mapOf("bay" to "3"))
    val created = createTx(logbook, full)
    assertEquals(created, txs.findForUser(user.id, created.publicId))
    assertEquals(
      listOf("ML-44812", "Oil change", "Wiper is worn", "3"),
      listOf(created.externalId, created.title, created.body, created.meta["bay"]),
    )
    val bare = createTx(logbook, NewTx(TxProviders.Manual, money, TraitBag.EMPTY, Instant.now()))
    assertEquals(listOf(null, null, null), listOf(bare.externalId, bare.title, bare.body))
    assertEquals(emptyMap(), bare.meta)
    assertFailsWith<SQLException> { db.execute("UPDATE txs SET meta = '[]' WHERE id = ${bare.id}") }
    assertFailsWith<SQLException> { db.execute("UPDATE txs SET external_id = '' WHERE id = ${bare.id}") }
    Unit
  }

  @Test
  fun `an external id is unique per logbook and origin provider`() = runBlocking {
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val other = logbooks.create(NewLogbook(newUser().id, "Bike"))
    fun insert(logbookId: Long, providerKey: String, externalId: String?) =
      db.execute(
        """
        INSERT INTO txs (logbook_id, provider_id, origin_provider_id, entry_type, total_amount, occurred_at, external_id)
        SELECT $logbookId, id, id, 'spend', 1, now(), ${externalId?.let { "'$it'" } ?: "NULL"} FROM providers WHERE key = '$providerKey'
        """,
      )
    insert(logbook.id, "mr_lube", "INV-1")
    insert(logbook.id, "toyota_dealership", "INV-1")
    insert(other.id, "mr_lube", "INV-1")
    repeat(2) { insert(logbook.id, "mr_lube", null) }
    val error = assertFailsWith<SQLException> { insert(logbook.id, "mr_lube", "INV-1") }
    assertTrue(error.isUniqueViolation("txs_logbook_external_id_origin_provider_key"), error.message)
  }

  @Test
  fun `a repeated external id gives the tx that has it, even a deleted one`() = runBlocking {
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val money = Money(TxEntryType.SPEND, BigDecimal.TEN)
    val first = createTx(logbook, NewTx(TxProviders.Manual, money, TraitBag.EMPTY, Instant.now(), externalId = "INV-7"))
    assertEquals(
      TxCreateResult.AlreadyExists(first.publicId, deleted = false),
      txs.create(logbook, NewTx(TxProviders.Manual, money, TraitBag.EMPTY, Instant.now(), "INV-7")),
    )
    db.execute("UPDATE txs SET deleted_at = now() WHERE id = ${first.id}")
    assertEquals(
      TxCreateResult.AlreadyExists(first.publicId, deleted = true),
      txs.create(logbook, NewTx(TxProviders.Manual, money, TraitBag.EMPTY, Instant.now(), "INV-7")),
    )
    assertIs<TxCreateResult.Created>(txs.create(logbook, NewTx(TxProviders.MrLube, money, TraitBag.EMPTY, Instant.now(), "INV-7")))
    Unit
  }

  @Test
  fun `deleting the user who deleted a tx keeps the tx deleted`() = runBlocking {
    val owner = newUser()
    val admin = newUser()
    val logbook = logbooks.create(NewLogbook(owner.id, "Toyota Sienna"))
    val tx = createTx(logbook, NewTx(TxProviders.Manual, Money(TxEntryType.SPEND, BigDecimal.ONE), TraitBag.EMPTY, Instant.now()))
    db.execute("UPDATE txs SET deleted_at = now(), deleted_by_user_id = ${admin.id} WHERE id = ${tx.id}")
    db.execute("DELETE FROM users WHERE id = ${admin.id}")
    assertEquals(listOf("t"), db.query("SELECT deleted_at IS NOT NULL AND deleted_by_user_id IS NULL FROM txs WHERE id = ${tx.id}"))
  }

  @Test
  fun `tag names are unique per owner and case-insensitive`() = runBlocking {
    val sam = newUser()
    val alice = newUser()
    val samsTrailer = assertNotNull(tags.create(sam.id, "Trailer"))
    assertNotNull(tags.create(alice.id, "Trailer"))
    assertEquals(null, tags.create(sam.id, "trailer"))
    val error = assertFailsWith<SQLException> { db.execute("INSERT INTO tags (user_id, name) VALUES (${sam.id}, 'TRAILER')") }
    assertTrue(error.isUniqueViolation("tags_user_id_name_key"), error.message)
    assertTrue(samsTrailer.publicId.value != samsTrailer.id, "public_id should not be the internal id")
  }

  @Test
  fun `a user cannot create a tag with the name of a global tag`() = runBlocking {
    assertEquals(null, tags.create(newUser().id, "car"))
  }

  @Test
  fun `a tag needs an owner, and only the system seed user owns global tags`() {
    assertFailsWith<SQLException> { db.execute("INSERT INTO tags (name) VALUES ('No owner')") }
    val user = runBlocking { newUser() }
    val notGlobal =
      assertFailsWith<SQLException> { db.execute("INSERT INTO tags (user_id, is_global_tag, name) VALUES (${user.id}, true, 'Mine')") }
    assertTrue("tags_is_global_tag_check" in notGlobal.message.orEmpty(), notGlobal.message)
    val mustBeGlobal =
      assertFailsWith<SQLException> {
        db.execute("INSERT INTO tags (user_id, is_global_tag, name) VALUES ($SYSTEM_SEED_USER_ID, false, 'Seed')")
      }
    assertTrue("tags_is_global_tag_check" in mustBeGlobal.message.orEmpty(), mustBeGlobal.message)
  }

  @Test
  fun `the migrations seed the global tags, and a second run adds no rows`() {
    val seeded = "SELECT name FROM tags WHERE is_global_tag ORDER BY name"
    val names = db.query(seeded)
    assertEquals(listOf("Boat", "Car", "Cottage", "House", "Motorcycle", "RV", "Truck"), names)
    migrate(db.dataSource)
    db.execute("UPDATE flyway_schema_history SET checksum = 0 WHERE script = 'R__seed_global_tags.sql'")
    migrate(db.dataSource)
    assertEquals(names, db.query(seeded))
  }

  @Test
  fun `the migrations seed the providers of the code, and a second run adds no rows`() {
    val seeded = "SELECT key || ' ' || name FROM providers ORDER BY id"
    val rows = db.query(seeded)
    assertEquals(listOf("manual Manual", "toyota_dealership Toyota Dealership", "mr_lube Mr. Lube"), rows)
    assertEquals(TxProviders.all.map { it.key }, rows.map { it.substringBefore(' ') })
    db.execute("UPDATE flyway_schema_history SET checksum = 0 WHERE script = 'R__seed_providers.sql'")
    migrate(db.dataSource)
    assertEquals(rows, db.query(seeded))
    val badKey = assertFailsWith<SQLException> { db.execute("INSERT INTO providers (key, name) VALUES ('Mr-Lube', 'Bad')") }
    assertTrue("providers_key_check" in badKey.message.orEmpty(), badKey.message)
  }

  @Test
  fun `a tag can be added once per logbook`() = runBlocking {
    val user = newUser()
    val logbook = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    val tag = assertNotNull(tags.create(user.id, "Roof box"))
    tags.tag(logbook.id, tag.id)
    tags.tag(logbook.id, tag.id)
    assertEquals(listOf(tag), tags.tagsFor(logbook.id))
    assertTrue(tags.untag(logbook.id, tag.id))
    assertEquals(emptyList(), tags.tagsFor(logbook.id))
  }

  @Test
  fun `deleting a user deletes their logbooks, txs and tag links`() = runBlocking {
    val user = newUser()
    val logbook = logbooks.create(NewLogbook(user.id, "Toyota Sienna"))
    val free = Money(TxEntryType.SPEND, BigDecimal.ZERO)
    val tx = createTx(logbook, NewTx(TxProviders.Manual, free, TraitBag.EMPTY, Instant.now()))
    tags.tag(logbook.id, assertNotNull(tags.create(user.id, "Garden shed")).id)

    db.execute("DELETE FROM users WHERE id = ${user.id}")

    assertEquals(listOf("0"), db.query("SELECT count(*) FROM tags WHERE user_id = ${user.id}"))
    assertEquals(null, logbooks.findForUser(user.id, logbook.publicId))
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM txs WHERE id = ${tx.id}"))
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM logbooks_tags WHERE logbook_id = ${logbook.id}"))
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM logbooks WHERE user_id = ${user.id}"))
  }
}
