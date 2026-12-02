package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.SecretKey
import com.andxyz.logbook.config.Secrets
import com.andxyz.logbook.config.requiredString
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import javax.sql.DataSource

fun Application.configureDatabase(secrets: Secrets): DataSource {
    val config = environment.config
    val dataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = config.requiredString("database.url")
        username = secrets[SecretKey.APP_DB_USER]
        password = secrets[SecretKey.APP_DB_PASSWORD]
        maximumPoolSize = config.requiredString("database.maxPoolSize").toInt()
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
