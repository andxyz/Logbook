package com.andxyz.logbook.db

import com.andxyz.logbook.logbooks.Logbooks
import com.andxyz.logbook.tags.LogbooksTags
import com.andxyz.logbook.tags.Tags
import com.andxyz.logbook.txs.Txs
import com.andxyz.logbook.users.Users
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.io.File
import javax.sql.DataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils

val AppTables: List<Table> = listOf(Users, Logbooks, Txs, Tags, LogbooksTags)

const val MIGRATIONS_DIR = "src/main/sqldelight/com/andxyz/logbook/db/migrations"

const val POSTGRES_TRANSACTIONAL_LOCK = "flyway.postgresql.transactional.lock"

fun migrate(dataSource: DataSource) {
  Flyway.configure()
    .configuration(mapOf(POSTGRES_TRANSACTIONAL_LOCK to "false")) // else CREATE INDEX CONCURRENTLY waits for Flyway's lock
    .dataSource(dataSource)
    .locations("classpath:db/migration")
    .load()
    .migrate()
}

/** The `COMMENT ON COLUMN` statements that bring the database in line with the `.comment()` calls in the Exposed tables. */
fun columnCommentStatements(db: Database): List<String> =
  transaction(db) {
    MigrationUtils.statementsRequiredForDatabaseMigration(*AppTables.toTypedArray(), withLogs = false).filter {
      it.startsWith("COMMENT ON COLUMN")
    }
  }

/** Writes `statements` as the next `V<n>__update_column_comments.sqm` in `dir`, or returns null when there is nothing to write. */
fun writeCommentMigration(statements: List<String>, dir: File): File? {
  if (statements.isEmpty()) return null
  val versions = dir.listFiles().orEmpty().mapNotNull { Regex("""^V(\d+)__.*\.sqm$""").find(it.name)?.groupValues?.get(1)?.toInt() }
  val file = dir.resolve("V${(versions.maxOrNull() ?: 0) + 1}__update_column_comments.sqm")
  file.writeText(statements.joinToString(separator = ";\n", postfix = ";\n"))
  return file
}

/** Entry point for `mise run app_db_comments`. Run `flyway migrate` on `APP_DB_URL` first. */
fun main() {
  fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("$name is not set") // No AppConfig: runs without Vault
  HikariDataSource(
      HikariConfig().apply {
        jdbcUrl = env("APP_DB_URL")
        username = env("APP_DB_USER")
        password = env("APP_DB_PASSWORD")
        maximumPoolSize = 3
      },
    )
    .use { dataSource ->
      val file = writeCommentMigration(columnCommentStatements(Database.connect(dataSource)), File(MIGRATIONS_DIR))
      println(file?.let { "Wrote $it" } ?: "Column comments are up to date")
    }
}
