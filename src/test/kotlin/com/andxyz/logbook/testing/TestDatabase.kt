package com.andxyz.logbook.testing

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.appDatabase
import com.andxyz.logbook.db.migrate
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.v1.jdbc.Database
import org.testcontainers.postgresql.PostgreSQLContainer

class TestDatabase(private val dataSource: HikariDataSource) {
  val database: AppDatabase = appDatabase(dataSource)
  val exposed: Database = Database.connect(dataSource)

  fun execute(sql: String) {
    dataSource.connection.use { connection -> connection.createStatement().use { it.execute(sql) } }
  }

  fun query(sql: String): List<String> =
    dataSource.connection.use { connection ->
      connection.createStatement().use { statement ->
        statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
      }
    }
}

fun PostgreSQLContainer.migratedDatabase(): TestDatabase {
  val dataSource =
    HikariDataSource(
      HikariConfig().also {
        it.jdbcUrl = jdbcUrl
        it.username = username
        it.password = password
        it.maximumPoolSize = 3 // Test-only pool: SchemaTest skips AppConfig and Vault
      },
    )
  migrate(dataSource)
  return TestDatabase(dataSource)
}
