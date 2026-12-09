package com.andxyz.logbook.slices.tags

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.inTransaction
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.isUniqueViolation
import com.andxyz.logbook.db.migrations.Tags as TagRow
import com.andxyz.logbook.db.retryOnPublicIdCollision
import java.sql.SQLException

interface TagRepository {
  /** Null when the user or a global tag already has the name. */
  suspend fun create(userId: Long, name: String): Tag?

  /** By name, then by ID: the global tags and the user's own tags. Null when the cursor is not one of them. */
  suspend fun listVisible(userId: Long, limit: Int, cursor: PageCursor? = null): Page<Tag>?

  /** A global tag or one of the user's own. Null for another user's tag, so its existence stays hidden. */
  suspend fun findVisible(userId: Long, publicId: PublicId): Tag?

  /** A rename to the exact same name writes nothing. */
  suspend fun rename(userId: Long, publicId: PublicId, name: String): TagChange

  /** The FK cascade takes the tag off every logbook. `Done` holds the tag as it was. */
  suspend fun delete(userId: Long, publicId: PublicId): TagChange

  suspend fun tag(logbookId: Long, tagId: Long)

  suspend fun untag(logbookId: Long, tagId: Long): Boolean

  suspend fun tagsFor(logbookId: Long): List<Tag>
}

sealed interface TagChange {
  data class Done(val tag: Tag) : TagChange

  /** No such tag, or another user's tag. */
  data object NotFound : TagChange

  data object GlobalTag : TagChange

  /** The user or a global tag already has the name. */
  data object NameTaken : TagChange
}

class SqlDelightTagRepository(private val db: AppDatabase) : TagRepository {
  override suspend fun create(userId: Long, name: String): Tag? =
    try {
      retryOnPublicIdCollision("tags_public_id_key") {
        db.io { tagsQueries.insertForUser(name = name, user_id = userId).executeAsOneOrNull()?.toTag() }
      }
    } catch (e: SQLException) {
      if (!e.isUniqueViolation("tags_user_id_name_key")) throw e
      null
    }

  override suspend fun listVisible(userId: Long, limit: Int, cursor: PageCursor?): Page<Tag>? = db.inTransaction {
    val after = cursor?.direction != PageCursor.Direction.ENDING_BEFORE
    val fetch = limit + 1L
    val query =
      if (cursor == null) {
        tagsQueries.selectVisibleFirstPage(userId, fetch)
      } else {
        val past = tagsQueries.selectVisible(cursor.id, userId).executeAsOneOrNull() ?: return@inTransaction null
        if (after) tagsQueries.selectVisiblePageAfter(userId, past.name, past.id, fetch)
        else tagsQueries.selectVisiblePageBefore(userId, past.name, past.id, fetch)
      }
    val rows = query.executeAsList().map { it.toTag() }
    val page = rows.take(limit)
    Page(if (after) page else page.asReversed(), hasMore = rows.size > limit)
  }

  override suspend fun findVisible(userId: Long, publicId: PublicId): Tag? = db.io {
    tagsQueries.selectVisible(publicId, userId).executeAsOneOrNull()?.toTag()
  }

  override suspend fun rename(userId: Long, publicId: PublicId, name: String): TagChange =
    try {
      db.inTransaction {
        val tag = tagsQueries.selectVisible(publicId, userId).executeAsOneOrNull()?.toTag() ?: return@inTransaction TagChange.NotFound
        when {
          tag.isGlobalTag -> TagChange.GlobalTag
          tag.name == name -> TagChange.Done(tag)
          tagsQueries.renameOwn(name = name, user_id = userId, public_id = publicId).value == 0L -> TagChange.NameTaken
          else -> TagChange.Done(checkNotNull(tagsQueries.selectVisible(publicId, userId).executeAsOneOrNull()).toTag())
        }
      }
    } catch (e: SQLException) {
      if (!e.isUniqueViolation("tags_user_id_name_key")) throw e
      TagChange.NameTaken
    }

  override suspend fun delete(userId: Long, publicId: PublicId): TagChange = db.inTransaction {
    val tag = tagsQueries.selectVisible(publicId, userId).executeAsOneOrNull()?.toTag() ?: return@inTransaction TagChange.NotFound
    when {
      tag.isGlobalTag -> TagChange.GlobalTag
      tagsQueries.deleteOwn(user_id = userId, public_id = publicId).value == 0L -> TagChange.NotFound
      else -> TagChange.Done(tag)
    }
  }

  override suspend fun tag(logbookId: Long, tagId: Long) {
    db.io { tagsQueries.tag(logbookId, tagId) }
  }

  override suspend fun untag(logbookId: Long, tagId: Long): Boolean = db.io { tagsQueries.untag(logbookId, tagId).value > 0 }

  override suspend fun tagsFor(logbookId: Long): List<Tag> = db.io {
    tagsQueries.selectForLogbook(logbookId).executeAsList().map { it.toTag() }
  }

  private fun TagRow.toTag() =
    Tag(
      id = id,
      publicId = public_id,
      userId = user_id,
      name = name,
      isGlobalTag = is_global_tag,
      createdAt = created_at,
      updatedAt = updated_at,
    )
}
