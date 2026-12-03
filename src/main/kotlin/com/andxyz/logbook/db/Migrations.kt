package com.andxyz.logbook.db

import com.andxyz.logbook.logbooks.Logbooks
import com.andxyz.logbook.tags.LogbooksTags
import com.andxyz.logbook.tags.Tags
import com.andxyz.logbook.txs.Txs
import com.andxyz.logbook.users.Users
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import javax.sql.DataSource

val AppTables: List<Table> = listOf(Users, Logbooks, Txs, Tags, LogbooksTags)

fun migrate(dataSource: DataSource) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .load()
        .migrate()
}

/** The Exposed tables own the column comments. Flyway owns everything else, so only the comment statements of the diff run. */
fun columnCommentStatements(db: Database): List<String> = transaction(db) {
    MigrationUtils.statementsRequiredForDatabaseMigration(*AppTables.toTypedArray(), withLogs = false)
        .filter { it.startsWith("COMMENT ON COLUMN") }
}

fun syncColumnComments(db: Database): Int {
    val statements = columnCommentStatements(db)
    if (statements.isNotEmpty()) transaction(db) { statements.forEach { exec(it) } }
    return statements.size
}

/** Entry point for `mise run db-docs`: sync the column comments to the database in `APP_DB_URL` after `flyway migrate`. */
fun main() {
    fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("$name is not set")
    HikariDataSource(HikariConfig().apply {
        jdbcUrl = env("APP_DB_URL")
        username = env("APP_DB_USER")
        password = env("APP_DB_PASSWORD")
        maximumPoolSize = 3
    }).use { dataSource ->
        println("Synced ${syncColumnComments(Database.connect(dataSource))} column comments")
    }
}
