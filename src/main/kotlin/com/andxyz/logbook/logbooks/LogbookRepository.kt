package com.andxyz.logbook.logbooks

import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.retryOnUniqueViolation
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update

interface LogbookRepository {
  suspend fun create(logbook: NewLogbook): Logbook

  /** Takes the owner, so a lookup that skips the owner check cannot be written. Another user's logbook is null. */
  suspend fun findForUser(userId: Long, publicId: PublicId): Logbook?

  /** Null when the user has no such logbook. A rename to the same name writes nothing. */
  suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook?

  /** Newest first. Null when the cursor is not one of the user's logbooks. */
  suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor? = null): Page<Logbook>?
}

class ExposedLogbookRepository : LogbookRepository {
  override suspend fun create(logbook: NewLogbook): Logbook =
    retryOnUniqueViolation("logbooks_public_id_key", "logbooks_one_default_per_user") { // a create at the same moment took the default
      suspendTransaction {
        val userHasDefault = Logbooks.select(Logbooks.id).where { (Logbooks.userId eq logbook.userId) and Logbooks.isDefault }
        Logbooks.insertReturning {
            it[userId] = logbook.userId
            it[name] = logbook.name
            it[isDefault] = notExists(userHasDefault)
          }
          .single()
          .let(::toLogbook)
      }
    }

  override suspend fun findForUser(userId: Long, publicId: PublicId): Logbook? = suspendTransaction {
    Logbooks.selectAll().where { owned(userId, publicId) }.singleOrNull()?.let(::toLogbook)
  }

  override suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook? = suspendTransaction {
    Logbooks.update({ owned(userId, publicId) and (Logbooks.name neq name) }) { it[Logbooks.name] = name }
    Logbooks.selectAll().where { owned(userId, publicId) }.singleOrNull()?.let(::toLogbook)
  }

  private fun owned(userId: Long, publicId: PublicId) = (Logbooks.userId eq userId) and (Logbooks.publicId eq publicId.value)

  override suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor?): Page<Logbook>? = suspendTransaction {
    val owned = Logbooks.userId eq userId
    val after = cursor?.direction != PageCursor.Direction.ENDING_BEFORE
    val past = cursor?.let { cursor ->
      val row =
        Logbooks.select(Logbooks.createdAt, Logbooks.id).where { owned and (Logbooks.publicId eq cursor.id.value) }.singleOrNull()
          ?: return@suspendTransaction null
      val at = row[Logbooks.createdAt]
      val id = row[Logbooks.id]
      if (after) (Logbooks.createdAt less at) or ((Logbooks.createdAt eq at) and (Logbooks.id less id.value))
      else (Logbooks.createdAt greater at) or ((Logbooks.createdAt eq at) and (Logbooks.id greater id.value))
    }
    val order = if (after) SortOrder.DESC else SortOrder.ASC
    val rows =
      Logbooks.selectAll()
        .where { if (past == null) owned else owned and past }
        .orderBy(Logbooks.createdAt to order, Logbooks.id to order)
        .limit(limit + 1)
        .map(::toLogbook)
    val page = rows.take(limit)
    Page(if (after) page else page.asReversed(), hasMore = rows.size > limit)
  }

  private fun toLogbook(row: ResultRow) =
    Logbook(
      id = row[Logbooks.id].value,
      publicId = PublicId(row[Logbooks.publicId]),
      userId = row[Logbooks.userId].value,
      name = row[Logbooks.name],
      isDefault = row[Logbooks.isDefault],
      createdAt = row[Logbooks.createdAt].toInstant(),
      updatedAt = row[Logbooks.updatedAt].toInstant(),
    )
}
