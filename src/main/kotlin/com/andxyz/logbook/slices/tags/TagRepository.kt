package com.andxyz.logbook.slices.tags

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.migrations.Tags as TagRow

interface TagRepository {
  suspend fun create(userId: Long, name: String): Tag

  suspend fun tag(logbookId: Long, tagId: Long)

  suspend fun untag(logbookId: Long, tagId: Long): Boolean

  suspend fun tagsFor(logbookId: Long): List<Tag>
}

class SqlDelightTagRepository(private val db: AppDatabase) : TagRepository {
  override suspend fun create(userId: Long, name: String): Tag = db.io { tagsQueries.insert(userId, name).executeAsOne().toTag() }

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
