package com.andxyz.logbook.slices.demo

import com.andxyz.logbook.slices.txs.TxEntryType
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.AllTraits
import com.andxyz.logbook.slices.txs.traits.Odometer
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.txs.traits.TraitParseResult
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DemoCastTest {
  private val docsSeed = Instant.parse("2026-12-12T15:00:00Z")

  private val globalTags: Set<String> =
    checkNotNull(javaClass.getResource("/db/migration/R__seed_global_tags.sql")).readText().let { sql ->
      Regex("'([^']+)'").findAll(sql).map { it.groupValues[1] }.toSet()
    }

  /** Checks the cast of each seed day of one year, at the first moment of the day, when the fewest dates are in the past. */
  private fun eachSeedDay(check: (seededAt: Instant, cast: List<DemoUser>) -> Unit) =
    (0L..365L).forEach { offset ->
      val seededAt = LocalDate.of(2026, 1, 1).plusDays(offset).atStartOfDay(DEMO_ZONE).toInstant()
      check(seededAt, demoCast(seededAt))
    }

  private fun List<DemoUser>.txs() = flatMap { user -> user.logbooks.flatMap { logbook -> logbook.txs.map { Triple(user, logbook, it) } } }

  private val String.characters: Int
    get() = codePointCount(0, length)

  @Test
  fun `the cast has these users, logbooks and txs`() {
    val cast = demoCast(docsSeed)
    val txs = cast.txs().map { it.third }
    assertEquals(listOf("first-logbook", "family-man", "retired", "vanlife", "biker", "home-office", "pilot"), cast.map { it.name })
    assertEquals(12, cast.sumOf { it.logbooks.size })
    assertEquals(89, txs.size)
    assertEquals(14, txs.count { it.origin != TxProviders.Manual })
    assertEquals(7, txs.count { it.money.currencyCode == "USD" })
    assertEquals(5, txs.count { it.money.entryType == TxEntryType.FUND })
  }

  @Test
  fun `each trait and each provider is in use, and each global tag but Truck`() {
    val cast = demoCast(docsSeed)
    val txs = cast.txs().map { it.third }
    assertEquals(AllTraits.map { it.key }.toSet(), txs.flatMap { it.traits.keys }.toSet())
    assertEquals(TxProviders.all.map { it.key }.toSet(), txs.map { it.origin.key }.toSet())
    assertEquals(globalTags - "Truck", cast.flatMap { user -> user.logbooks.flatMap { it.tags } }.toSet() intersect globalTags)
  }

  @Test
  fun `each user name fits the dev login pattern and the slug rules`() {
    val cast = demoCast(docsSeed)
    cast.forEach { user ->
      assertTrue(Regex("^[a-z0-9]+(-[a-z0-9]+)*$").matches(user.name) && user.name.length in 3..30, user.name)
      assertEquals("demo:${user.name}", user.googleSubject)
      assertEquals("${user.name}@demo.logbook.test", user.email)
    }
    assertEquals(cast.size, cast.map { it.name }.toSet().size)
  }

  @Test
  fun `each tx passes the rules of a create`() = eachSeedDay { seededAt, cast ->
    cast.txs().forEach { (user, logbook, tx) ->
      val where = "${user.name}, ${logbook.name}, ${tx.title}, seeded $seededAt"
      assertTrue(tx.title.isNotEmpty() && tx.title.characters <= 200, where)
      assertTrue((tx.body?.characters ?: 0) <= 5000, where)
      assertTrue(tx.externalId?.let { it.length in 1..255 } ?: true, where)
      assertTrue(tx.meta.size <= 50 && tx.meta.all { (key, value) -> key.characters in 1..40 && value.characters <= 500 }, where)
      assertTrue(tx.money.totalAmount.precision() - tx.money.totalAmount.scale() <= 15, where)
      assertEquals(TraitParseResult.Valid(tx.traits), TraitBag.parseRequest(tx.traits.json, tx.origin), where)
    }
  }

  @Test
  fun `a provider tx has an external_id that is unique for its logbook and provider`() {
    val providerTxs = demoCast(docsSeed).txs().filter { (_, _, tx) -> tx.origin != TxProviders.Manual }
    providerTxs.forEach { (_, _, tx) -> assertNotNull(tx.externalId, tx.title) }
    assertEquals(
      providerTxs.size,
      providerTxs.map { (user, logbook, tx) -> listOf(user.name, logbook.name, tx.origin.key, tx.externalId) }.toSet().size,
    )
  }

  @Test
  fun `no date is after the seed, and a row is never older than the row that holds it`() = eachSeedDay { seededAt, cast ->
    cast.forEach { user ->
      assertTrue(user.createdAt <= seededAt, "${user.name}, seeded $seededAt")
      user.logbooks.forEach { logbook ->
        assertTrue(user.createdAt < logbook.createdAt, "${user.name}, ${logbook.name}, seeded $seededAt")
        logbook.txs.forEach { tx ->
          val where = "${user.name}, ${logbook.name}, ${tx.title}, seeded $seededAt"
          assertTrue(tx.occurredAt <= tx.createdAt && tx.createdAt <= tx.updatedAt && tx.updatedAt <= seededAt, where)
          assertTrue(logbook.createdAt < tx.createdAt, where)
        }
      }
    }
  }

  @Test
  fun `the readings of a logbook never go down`() = eachSeedDay { seededAt, cast ->
    cast.forEach { user ->
      user.logbooks.forEach { logbook ->
        val byTime = logbook.txs.sortedBy { it.occurredAt }
        val readings =
          listOf(byTime.mapNotNull { it.traits[Odometer]?.km?.toDouble() }, byTime.mapNotNull { it.meta["tach_hours"]?.toDouble() })
        readings.forEach { values -> assertEquals(values.sorted(), values, "${user.name}, ${logbook.name}, seeded $seededAt") }
      }
    }
  }

  @Test
  fun `a user with logbooks has one default logbook`() {
    demoCast(docsSeed)
      .filter { it.logbooks.isNotEmpty() }
      .forEach { user -> assertEquals(1, user.logbooks.count { it.isDefault }, user.name) }
  }

  @Test
  fun `each tag of a logbook is an own tag or a global tag, and no own tag has a global name`() {
    val cast = demoCast(docsSeed)
    cast.forEach { user ->
      val own = user.ownTags.map { it.name }
      assertTrue(own.all { it.length in 1..50 } && own.none { name -> globalTags.any { it.equals(name, ignoreCase = true) } }, user.name)
      user.logbooks.forEach { logbook ->
        assertTrue(logbook.name.length in 1..100, logbook.name)
        assertTrue(logbook.tags.all { it in own || it in globalTags }, "${user.name}, ${logbook.name}: ${logbook.tags}")
      }
    }
    val pinned =
      listOf(cast.flatMap { it.ownTags.mapNotNull(DemoTag::publicId) }, cast.flatMap { it.logbooks.mapNotNull(DemoLogbook::publicId) })
    (pinned + listOf(cast.txs().mapNotNull { (_, _, tx) -> tx.publicId })).forEach { ids -> assertEquals(ids.size, ids.toSet().size) }
  }

  @Test
  fun `a seed on 2026-12-12 gives the oil change of the docs`() {
    val tx = demoCast(docsSeed).txs().map { it.third }.single { it.externalId == "ML-44812" }
    assertEquals("7Q2M9X4K1B8ZP", tx.publicId?.encode())
    assertEquals(Instant.parse("2026-12-01T20:30:00Z"), tx.occurredAt)
    assertEquals(0, BigDecimal("89.99").compareTo(tx.money.totalAmount))
    assertEquals(85_000, tx.traits[Odometer]?.km)
    assertEquals(listOf("mr_lube", "mr_lube"), listOf(tx.origin.key, tx.provider.key))
  }
}
