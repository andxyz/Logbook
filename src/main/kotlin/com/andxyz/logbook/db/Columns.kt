package com.andxyz.logbook.db

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.postgresql.util.PGobject

const val INTERNAL_ID = "Internal key for joins. Never shown in the API"

/** Maps a Kotlin enum to a Postgres enum type whose values are the lowercase enum names. */
inline fun <reified T : Enum<T>> Table.pgEnum(name: String, typeName: String): Column<T> =
  customEnumeration(
    name,
    typeName,
    fromDb = { enumValueOf<T>(it.toString().uppercase()) },
    toDb = {
      PGobject().apply {
        type = typeName
        value = it.name.lowercase()
      }
    },
  )

fun Table.publicId(): Column<Long> =
  long("public_id").databaseGenerated().comment("Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX")

fun Table.createdAt(): Column<OffsetDateTime> = timestampWithTimeZone("created_at").databaseGenerated().comment("When the row was inserted")

fun Table.updatedAt(): Column<OffsetDateTime> =
  timestampWithTimeZone("updated_at").databaseGenerated().comment("When the row last changed. Set by set_updated_at()")

fun Instant.toUtc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
