package com.andxyz.logbook.tags

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

interface TagRepository {
    suspend fun create(name: String): Tag
    suspend fun tag(logbookId: Long, tagId: Long)
    suspend fun untag(logbookId: Long, tagId: Long): Boolean
    suspend fun tagsFor(logbookId: Long): List<Tag>
}

class ExposedTagRepository : TagRepository {
    override suspend fun create(name: String): Tag = suspendTransaction {
        Tags.insertReturning { it[Tags.name] = name }.single().let(::toTag)
    }

    override suspend fun tag(logbookId: Long, tagId: Long) {
        suspendTransaction {
            LogbooksTags.insertIgnore {
                it[LogbooksTags.logbookId] = logbookId
                it[LogbooksTags.tagId] = tagId
            }
        }
    }

    override suspend fun untag(logbookId: Long, tagId: Long): Boolean = suspendTransaction {
        LogbooksTags.deleteWhere { (LogbooksTags.logbookId eq logbookId) and (LogbooksTags.tagId eq tagId) } > 0
    }

    override suspend fun tagsFor(logbookId: Long): List<Tag> = suspendTransaction {
        (Tags innerJoin LogbooksTags).selectAll()
            .where { LogbooksTags.logbookId eq logbookId }
            .orderBy(Tags.name, SortOrder.ASC)
            .map(::toTag)
    }

    private fun toTag(row: ResultRow) = Tag(
        id = row[Tags.id].value,
        name = row[Tags.name],
        createdAt = row[Tags.createdAt].toInstant(),
        updatedAt = row[Tags.updatedAt].toInstant(),
    )
}
