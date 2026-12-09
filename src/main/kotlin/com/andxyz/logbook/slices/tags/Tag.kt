package com.andxyz.logbook.slices.tags

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.slices.logbooks.Logbooks
import com.andxyz.logbook.slices.users.Users
import java.time.Instant
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object Tags : LongIdTable("tags") {
  init {
    id.comment(INTERNAL_ID)
  }

  val name = text("name").comment("Unique per owner, case-insensitive, e.g. Car")
  val createdAt = createdAt()
  val updatedAt = updatedAt()
  val publicId = publicId()
  val userId =
    reference("user_id", Users, onDelete = ReferenceOption.CASCADE)
      .comment("Owner. Deleting the user deletes the tag. 999 is the System Seed User, who owns the global tags")
  val isGlobalTag = bool("is_global_tag").comment("Every user can see and use the tag. True exactly when user_id is 999")
}

object LogbooksTags : Table("logbooks_tags") {
  val logbookId = reference("logbook_id", Logbooks, onDelete = ReferenceOption.CASCADE).comment("Deleting the logbook removes its tags")
  val tagId = reference("tag_id", Tags, onDelete = ReferenceOption.CASCADE).comment("Deleting the tag removes it from every logbook")
  val createdAt = createdAt().comment("When the tag was added")
  val updatedAt = updatedAt()
  override val primaryKey = PrimaryKey(logbookId, tagId)
}

data class Tag(
  val id: Long,
  val publicId: PublicId,
  val userId: Long,
  val name: String,
  val isGlobalTag: Boolean,
  val createdAt: Instant,
  val updatedAt: Instant,
)
