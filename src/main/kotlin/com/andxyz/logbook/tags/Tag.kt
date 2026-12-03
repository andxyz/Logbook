package com.andxyz.logbook.tags

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.logbooks.Logbooks
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import java.time.Instant

object Tags : LongIdTable("tags") {
    init {
        id.comment(INTERNAL_ID)
    }

    val name = text("name").comment("Unique, case-insensitive, e.g. Car")
    val createdAt = createdAt()
    val updatedAt = updatedAt()
}

object LogbooksTags : Table("logbooks_tags") {
    val logbookId = reference("logbook_id", Logbooks, onDelete = ReferenceOption.CASCADE).comment("Deleting the logbook removes its tags")
    val tagId = reference("tag_id", Tags, onDelete = ReferenceOption.CASCADE).comment("Deleting the tag removes it from every logbook")
    val createdAt = createdAt().comment("When the tag was added")
    val updatedAt = updatedAt()
    override val primaryKey = PrimaryKey(logbookId, tagId)
}

data class Tag(val id: Long, val name: String, val createdAt: Instant, val updatedAt: Instant)
