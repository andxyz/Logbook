package com.andxyz.logbook

import app.cash.sqldelight.driver.jdbc.asJdbcDriver
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.isUniqueViolation
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.logbooks.NewLogbook
import com.andxyz.logbook.slices.logbooks.SqlDelightLogbookRepository
import com.andxyz.logbook.slices.tags.SqlDelightTagRepository
import com.andxyz.logbook.slices.txs.Money
import com.andxyz.logbook.slices.txs.NewTx
import com.andxyz.logbook.slices.txs.SqlDelightTxRepository
import com.andxyz.logbook.slices.txs.TxEntryType
import com.andxyz.logbook.slices.txs.providers.TxProvidedBy
import com.andxyz.logbook.slices.txs.traits.CabinAirFilter
import com.andxyz.logbook.slices.txs.traits.Odometer
import com.andxyz.logbook.slices.txs.traits.OdometerData
import com.andxyz.logbook.slices.txs.traits.OilChange
import com.andxyz.logbook.slices.txs.traits.OilChangeData
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.txs.traits.Warranty
import com.andxyz.logbook.slices.txs.traits.WarrantyData
import com.andxyz.logbook.slices.users.NewUser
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.postgresql.ds.PGSimpleDataSource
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

  private suspend fun newUser(slug: String? = null): User {
    val user = NewUser("google-${unique()}", "${unique()}@example.com", "Sam")
    return users.create(if (slug == null) user else user.copy(publicUrlSlug = slug))
  }

  @Test
  fun `the sqm files give the same columns as the flyway migrations`() {
    fun columns(schema: String) =
      db.query(
        """
        SELECT concat_ws(' ', table_name || '.' || column_name, udt_name, 'nullable=' || is_nullable,
          'default=' || (column_default IS NOT NULL), 'identity=' || is_identity,
          character_maximum_length, numeric_precision, numeric_scale)
        FROM information_schema.columns
        WHERE table_schema = '$schema' AND table_name <> 'flyway_schema_history'
        ORDER BY table_name, ordinal_position
        """,
      )
    db.execute("DROP SCHEMA IF EXISTS sqm CASCADE; CREATE SCHEMA sqm")
    val sqmFirst =
      PGSimpleDataSource().apply {
        setUrl(postgres.jdbcUrl)
        user = postgres.username
        password = postgres.password
        currentSchema = "sqm,public" // new tables and types go to sqm; functions and extensions come from public
      }
    AppDatabase.Schema.create(sqmFirst.asJdbcDriver())

    assertEquals(columns("public"), columns("sqm"), "Change the .sqm file so that it has the columns of its Flyway .sql file")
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
    assertEquals(emptyList(), noComment, "Add a COMMENT ON COLUMN to the migration that adds the column")
    val comment =
      db.query(
        "SELECT col_description('txs'::regclass, attnum) FROM pg_attribute WHERE attrelid = 'txs'::regclass AND attname = 'payload'",
      )
    assertTrue(comment.single().startsWith("Trait bag, e.g."), "txs.payload comment: $comment")
  }

  @Test
  fun `kotlin enums match the postgres enums`() {
    assertEquals(TxProvidedBy.entries.map { it.name.lowercase() }, db.query("SELECT unnest(enum_range(NULL::tx_provided_by))::text"))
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
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
    val traits =
      TraitBag.EMPTY.with(OilChange, OilChangeData(spec = "0W-20", filterReplaced = true))
        .with(CabinAirFilter, Unit)
        .with(Odometer, OdometerData(km = 85_000))
    val created =
      txs.create(
        NewTx(logbook.id, TxProvidedBy.MR_LUBE, Money(TxEntryType.SPEND, BigDecimal("129.9912")), traits, occurredAt),
      )
    val found = assertNotNull(txs.find(created.publicId))
    assertEquals(created, found)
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
          NewTx(
            logbook.id,
            TxProvidedBy.MR_LUBE,
            Money(TxEntryType.SPEND, BigDecimal.TEN),
            TraitBag.EMPTY.with(Warranty, WarrantyData(months = 24)),
            Instant.now(),
          ),
        )
      }
    assertTrue("warranty" in error.message.orEmpty(), error.message)
  }

  @Test
  fun `tags are case-insensitive and can be added once per logbook`() = runBlocking {
    val logbook = logbooks.create(NewLogbook(newUser().id, "Toyota Sienna"))
    val name = "Car-${UUID.randomUUID()}"
    val tag = tags.create(name)
    assertFailsWith<SQLException> { tags.create(name.lowercase()) }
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
    val tx = txs.create(NewTx(logbook.id, TxProvidedBy.MANUAL, free, TraitBag.EMPTY, Instant.now()))
    tags.tag(logbook.id, tags.create("House-${UUID.randomUUID()}").id)

    db.execute("DELETE FROM users WHERE id = ${user.id}")

    assertEquals(null, logbooks.findForUser(user.id, logbook.publicId))
    assertEquals(null, txs.find(tx.publicId))
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM logbooks_tags WHERE logbook_id = ${logbook.id}"))
    assertEquals(listOf("0"), db.query("SELECT count(*) FROM logbooks WHERE user_id = ${user.id}"))
  }
}
