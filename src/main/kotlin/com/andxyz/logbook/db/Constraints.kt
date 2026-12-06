package com.andxyz.logbook.db

import java.sql.SQLException
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException

private const val UNIQUE_VIOLATION = "23505"

fun Throwable.isUniqueViolation(constraint: String): Boolean {
  val sql = generateSequence(this) { it.cause }.filterIsInstance<SQLException>().firstOrNull() ?: return false
  return sql.sqlState == UNIQUE_VIOLATION && constraint in sql.message.orEmpty()
}

/** A random public_id can collide with an existing one. The odds are tiny, so one retry in a new transaction is enough. */
suspend fun <T> retryOnPublicIdCollision(constraint: String, insert: suspend () -> T): T = retryOnUniqueViolation(constraint) { insert() }

/** Runs [insert] once more in a new transaction when it breaks one of [constraints]. */
suspend fun <T> retryOnUniqueViolation(vararg constraints: String, insert: suspend () -> T): T =
  try {
    insert()
  } catch (e: ExposedSQLException) {
    if (constraints.none { e.isUniqueViolation(it) }) throw e
    insert()
  }
