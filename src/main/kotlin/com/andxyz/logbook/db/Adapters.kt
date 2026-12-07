package com.andxyz.logbook.db

import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.driver.jdbc.asJdbcDriver
import com.andxyz.logbook.db.migrations.Logbooks
import com.andxyz.logbook.db.migrations.Tags
import com.andxyz.logbook.db.migrations.Users
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.sql.DataSource

object InstantAdapter : ColumnAdapter<Instant, OffsetDateTime> {
  override fun decode(databaseValue: OffsetDateTime): Instant = databaseValue.toInstant()

  override fun encode(value: Instant): OffsetDateTime = value.atOffset(ZoneOffset.UTC)
}

object PublicIdAdapter : ColumnAdapter<PublicId, Long> {
  override fun decode(databaseValue: Long): PublicId = PublicId(databaseValue)

  override fun encode(value: PublicId): Long = value.value
}

fun appDatabase(dataSource: DataSource): AppDatabase =
  AppDatabase(
    driver = dataSource.asJdbcDriver(),
    logbooksAdapter =
      Logbooks.Adapter(public_idAdapter = PublicIdAdapter, created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter),
    tagsAdapter = Tags.Adapter(created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter),
    usersAdapter = Users.Adapter(created_atAdapter = InstantAdapter, updated_atAdapter = InstantAdapter),
  )
