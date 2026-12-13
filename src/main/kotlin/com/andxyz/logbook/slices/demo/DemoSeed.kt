package com.andxyz.logbook.slices.demo

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.PublicId
import java.security.SecureRandom
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.andxyz.logbook.slices.demo.DemoSeed")
private val random = SecureRandom()

/** Adds each demo user that does not exist, with all of its rows. It never changes a demo user that exists. Returns the names it added. */
fun seedDemoData(db: AppDatabase, seededAt: Instant = Instant.now()): List<String> =
  demoCast(seededAt)
    .filter { user -> db.transactionWithResult { db.insert(user) } }
    .onEach {
      log.info("Demo seed added the user {} with {} logbooks and {} txs", it.name, it.logbooks.size, it.logbooks.sumOf { l -> l.txs.size })
    }
    .map { it.name }

private fun PublicId?.orRandom() = this ?: PublicId(random.nextLong()) // the same 64 random bits as random_public_id()

private fun AppDatabase.insert(user: DemoUser): Boolean {
  val userId =
    demoSeedQueries.insertUser(user.name, user.googleSubject, user.email, user.displayName, user.createdAt).executeAsOneOrNull()
      ?: return false // the user exists
  val ownTagIds =
    user.ownTags.associate { tag ->
      tag.name to demoSeedQueries.insertOwnTag(tag.publicId.orRandom(), userId, tag.name, user.createdAt).executeAsOne()
    }
  user.logbooks.forEach { logbook ->
    val logbookId =
      demoSeedQueries.insertLogbook(logbook.publicId.orRandom(), userId, logbook.name, logbook.isDefault, logbook.createdAt).executeAsOne()
    logbook.tags.forEach { name -> tagsQueries.tag(logbookId, ownTagIds[name] ?: demoSeedQueries.selectGlobalTagId(name).executeAsOne()) }
    logbook.txs.forEach { tx ->
      demoSeedQueries.insertTx(
        public_id = tx.publicId.orRandom(),
        logbook_id = logbookId,
        provider_key = tx.provider.key,
        origin_provider_key = tx.origin.key,
        entry_type = tx.money.entryType,
        total_amount = tx.money.totalAmount,
        currency_code = tx.money.currencyCode,
        payload = tx.traits.json,
        occurred_at = tx.occurredAt,
        external_id = tx.externalId,
        title = tx.title,
        body = tx.body,
        meta = JsonObject(tx.meta.mapValues { JsonPrimitive(it.value) }),
        created_at = tx.createdAt,
        updated_at = tx.updatedAt,
      )
    }
  }
  return true
}
