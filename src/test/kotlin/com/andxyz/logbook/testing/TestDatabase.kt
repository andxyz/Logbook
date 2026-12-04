package com.andxyz.logbook.testing

import com.andxyz.logbook.db.migrate
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.v1.jdbc.Database
import org.testcontainers.postgresql.PostgreSQLContainer

fun PostgreSQLContainer.migratedDatabase(): Database {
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
  return Database.connect(dataSource)
}
