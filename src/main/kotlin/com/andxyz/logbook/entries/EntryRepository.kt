package com.andxyz.logbook.entries

import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

interface EntryRepository {
    suspend fun all(): List<Entry>
    suspend fun find(id: Long): Entry?
    suspend fun create(entry: NewEntry): Entry
    suspend fun delete(id: Long): Boolean
}

class ExposedEntryRepository : EntryRepository {
    private suspend fun <T> tx(block: () -> T): T = suspendTransaction { block() }

    override suspend fun all() = tx {
        Entries.selectAll().orderBy(Entries.createdAt, SortOrder.DESC).map(::toEntry)
    }

    override suspend fun find(id: Long) = tx {
        Entries.selectAll().where { Entries.id eq id }.singleOrNull()?.let(::toEntry)
    }

    override suspend fun create(entry: NewEntry): Entry {
        val id = tx {
            Entries.insertAndGetId {
                it[title] = entry.title
                it[body] = entry.body
            }.value
        }
        return requireNotNull(find(id))
    }

    override suspend fun delete(id: Long) = tx { Entries.deleteWhere { Entries.id eq id } > 0 }

    private fun toEntry(row: ResultRow) = Entry(
        id = row[Entries.id].value,
        title = row[Entries.title],
        body = row[Entries.body],
        createdAt = row[Entries.createdAt].toString(),
    )
}
