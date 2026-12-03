package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.DatabaseSettings
import com.andxyz.logbook.config.SecretKey
import com.andxyz.logbook.config.Secrets
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import javax.sql.DataSource

fun Application.configureDatabase(config: DatabaseSettings, secrets: Secrets): DataSource {
    val dataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = config.url
        username = secrets[SecretKey.APP_DB_USER]
        password = secrets[SecretKey.APP_DB_PASSWORD]
        maximumPoolSize = config.maxPoolSize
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
