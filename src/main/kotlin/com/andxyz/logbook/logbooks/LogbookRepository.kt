package com.andxyz.logbook.logbooks

import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.retryOnUniqueViolation
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

interface LogbookRepository {
  suspend fun create(logbook: NewLogbook): Logbook

  suspend fun find(publicId: PublicId): Logbook?

  suspend fun listForUser(userId: Long): List<Logbook>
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

  override suspend fun find(publicId: PublicId): Logbook? = suspendTransaction {
    Logbooks.selectAll().where { Logbooks.publicId eq publicId.value }.singleOrNull()?.let(::toLogbook)
  }

  override suspend fun listForUser(userId: Long): List<Logbook> = suspendTransaction {
    Logbooks.selectAll().where { Logbooks.userId eq userId }.orderBy(Logbooks.createdAt, SortOrder.ASC).map(::toLogbook)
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
