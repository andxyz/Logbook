package com.andxyz.logbook.db

import com.andxyz.logbook.slices.apitokens.ApiTokens
import com.andxyz.logbook.slices.logbooks.Logbooks
import com.andxyz.logbook.slices.tags.LogbooksTags
import com.andxyz.logbook.slices.tags.Tags
import com.andxyz.logbook.slices.txs.Txs
import com.andxyz.logbook.slices.txs.providers.Providers
import com.andxyz.logbook.slices.users.Users
import javax.sql.DataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils

const val POSTGRES_TRANSACTIONAL_LOCK = "flyway.postgresql.transactional.lock"

val AppTables: List<Table> = listOf(Users, Logbooks, Providers, Txs, Tags, LogbooksTags, ApiTokens)

fun migrate(dataSource: DataSource) {
  Flyway.configure()
    .configuration(mapOf(POSTGRES_TRANSACTIONAL_LOCK to "false")) // else CREATE INDEX CONCURRENTLY waits for Flyway's lock
    .dataSource(dataSource)
    .locations("classpath:db/migration")
    .load()
    .migrate()
}

/** The `COMMENT ON COLUMN` statements that bring the database in line with the `.comment()` calls in [AppTables]. */
fun columnCommentStatements(dataSource: DataSource): List<String> =
  transaction(Database.connect(dataSource)) {
    MigrationUtils.statementsRequiredForDatabaseMigration(*AppTables.toTypedArray(), withLogs = false).filter {
      it.startsWith("COMMENT ON COLUMN")
    }
  }
