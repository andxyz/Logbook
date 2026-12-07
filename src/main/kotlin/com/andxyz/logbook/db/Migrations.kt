package com.andxyz.logbook.db

import javax.sql.DataSource
import org.flywaydb.core.Flyway

const val POSTGRES_TRANSACTIONAL_LOCK = "flyway.postgresql.transactional.lock"

fun migrate(dataSource: DataSource) {
  Flyway.configure()
    .configuration(mapOf(POSTGRES_TRANSACTIONAL_LOCK to "false")) // else CREATE INDEX CONCURRENTLY waits for Flyway's lock
    .dataSource(dataSource)
    .locations("classpath:db/migration")
    .load()
    .migrate()
}
