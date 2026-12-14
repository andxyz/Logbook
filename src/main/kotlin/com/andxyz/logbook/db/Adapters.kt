package com.andxyz.logbook.db

import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.driver.jdbc.asJdbcDriver
import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.db.migrations.Api_tokens
import com.andxyz.logbook.db.migrations.Logbooks
import com.andxyz.logbook.db.migrations.Tags
import com.andxyz.logbook.db.migrations.Txs
import com.andxyz.logbook.db.migrations.Users
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.sql.DataSource
import kotlinx.serialization.json.JsonObject

object InstantAdapter : ColumnAdapter<Instant, OffsetDateTime> {
  override fun decode(databaseValue: OffsetDateTime): Instant = databaseValue.toInstant()

  override fun encode(value: Instant): OffsetDateTime = value.atOffset(ZoneOffset.UTC)
}

object PublicIdAdapter : ColumnAdapter<PublicId, Long> {
  override fun decode(databaseValue: Long): PublicId = PublicId(databaseValue)

  override fun encode(value: PublicId): Long = value.value
}

object JsonObjectAdapter : ColumnAdapter<JsonObject, String> {
  override fun decode(databaseValue: String): JsonObject = AppJson.decodeFromString(JsonObject.serializer(), databaseValue)

  override fun encode(value: JsonObject): String = AppJson.encodeToString(JsonObject.serializer(), value)
}

/** Maps a Kotlin enum to a Postgres enum type whose values are the lowercase enum names. */
inline fun <reified T : Enum<T>> pgEnumAdapter(): ColumnAdapter<T, String> =
  object : ColumnAdapter<T, String> {
    override fun decode(databaseValue: String): T = enumValueOf(databaseValue.uppercase())

    override fun encode(value: T): String = value.name.lowercase()
  }

fun appDatabase(dataSource: DataSource): AppDatabase =
  AppDatabase(
    driver = dataSource.asJdbcDriver(),
    logbooksAdapter =
      Logbooks.Adapter(public_idAdapter = PublicIdAdapter, created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter),
    tagsAdapter = Tags.Adapter(created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter, public_idAdapter = PublicIdAdapter),
    txsAdapter =
      Txs.Adapter(
        public_idAdapter = PublicIdAdapter,
        entry_typeAdapter = pgEnumAdapter(),
        payloadAdapter = JsonObjectAdapter,
        metaAdapter = JsonObjectAdapter,
        deleted_atAdapter = InstantAdapter,
        occurred_atAdapter = InstantAdapter,
        created_atAdapter = InstantAdapter,
        updated_atAdapter = InstantAdapter,
      ),
    usersAdapter = Users.Adapter(created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter),
    api_tokensAdapter =
      Api_tokens.Adapter(
        public_idAdapter = PublicIdAdapter,
        expires_atAdapter = InstantAdapter,
        created_atAdapter = InstantAdapter,
        updated_atAdapter = InstantAdapter,
      ),
  )
