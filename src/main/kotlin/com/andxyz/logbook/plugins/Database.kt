package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.Secrets
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import javax.sql.DataSource

fun Application.configureDatabase(secrets: Secrets): DataSource {
    val dataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = secrets.require("database.url")
        username = secrets.require("database.user")
        password = secrets.require("database.password")
        maximumPoolSize = secrets.get("database.maxPoolSize")?.toInt() ?: 10
    })

    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .load()
        .migrate()

    Database.connect(dataSource)
    monitor.subscribe(ApplicationStopped) { dataSource.close() }
    return dataSource
}
