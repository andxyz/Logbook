package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.DatabaseSettings
import com.andxyz.logbook.config.SecretKey
import com.andxyz.logbook.config.Secrets
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.appDatabase
import com.andxyz.logbook.db.migrate
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import org.jetbrains.exposed.v1.jdbc.Database

fun Application.configureDatabase(config: DatabaseSettings, secrets: Secrets): AppDatabase {
  val dataSource =
    HikariDataSource(
      HikariConfig().apply {
        jdbcUrl = config.url
        username = secrets[SecretKey.APP_DB_USER]
        password = secrets[SecretKey.APP_DB_PASSWORD]
        maximumPoolSize = config.maxPoolSize
      },
    )

  migrate(dataSource)
  Database.connect(dataSource)
  monitor.subscribe(ApplicationStopped) { dataSource.close() }
  return appDatabase(dataSource)
}
