package com.andxyz.logbook.slices.logbooks

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.inTransaction
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.migrations.Logbooks as LogbookRow
import com.andxyz.logbook.db.retryOnUniqueViolation

interface LogbookRepository {
  suspend fun create(logbook: NewLogbook): Logbook

  /** Takes the owner, so a lookup that skips the owner check cannot be written. Another user's logbook is null. */
  suspend fun findForUser(userId: Long, publicId: PublicId): Logbook?

  /** Null when the user has no such logbook. A rename to the same name writes nothing. */
  suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook?

  /** Newest first. Null when the cursor is not one of the user's logbooks. */
  suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor? = null): Page<Logbook>?
}

class SqlDelightLogbookRepository(private val db: AppDatabase) : LogbookRepository {
  override suspend fun create(logbook: NewLogbook): Logbook =
    retryOnUniqueViolation("logbooks_public_id_key", "logbooks_one_default_per_user") { // a create at the same moment took the default
      db.io { logbooksQueries.insert(user_id = logbook.userId, name = logbook.name).executeAsOne().toLogbook() }
    }

  override suspend fun findForUser(userId: Long, publicId: PublicId): Logbook? = db.io {
    logbooksQueries.selectForUser(userId, publicId).executeAsOneOrNull()?.toLogbook()
  }

  override suspend fun rename(userId: Long, publicId: PublicId, name: String): Logbook? = db.inTransaction {
    logbooksQueries.rename(name = name, user_id = userId, public_id = publicId)
    logbooksQueries.selectForUser(userId, publicId).executeAsOneOrNull()?.toLogbook()
  }

  override suspend fun listForUser(userId: Long, limit: Int, cursor: PageCursor?): Page<Logbook>? = db.inTransaction {
    val after = cursor?.direction != PageCursor.Direction.ENDING_BEFORE
    val fetch = limit + 1L
    val query =
      if (cursor == null) {
        logbooksQueries.selectFirstPage(userId, fetch)
      } else {
        val past = logbooksQueries.selectForUser(userId, cursor.id).executeAsOneOrNull() ?: return@inTransaction null
        if (after) logbooksQueries.selectPageAfter(userId, past.created_at, past.id, fetch)
        else logbooksQueries.selectPageBefore(userId, past.created_at, past.id, fetch)
      }
    val rows = query.executeAsList().map { it.toLogbook() }
    val page = rows.take(limit)
    Page(if (after) page else page.asReversed(), hasMore = rows.size > limit)
  }

  private fun LogbookRow.toLogbook() =
    Logbook(
      id = id,
      publicId = public_id,
      userId = user_id,
      name = name,
      isDefault = is_default,
      createdAt = created_at,
      updatedAt = updated_at,
    )
}
