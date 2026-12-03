package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.DatabaseSettings
import com.andxyz.logbook.config.SecretKey
import com.andxyz.logbook.config.Secrets
import com.andxyz.logbook.db.migrate
import com.andxyz.logbook.db.syncColumnComments
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import org.jetbrains.exposed.v1.jdbc.Database
import javax.sql.DataSource

fun Application.configureDatabase(config: DatabaseSettings, secrets: Secrets): DataSource {
    val dataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = config.url
        username = secrets[SecretKey.APP_DB_USER]
        password = secrets[SecretKey.APP_DB_PASSWORD]
        maximumPoolSize = config.maxPoolSize
    })

    migrate(dataSource)
    val synced = syncColumnComments(Database.connect(dataSource))
    if (synced > 0) log.info("Synced {} column comments from the Exposed tables", synced)
    monitor.subscribe(ApplicationStopped) { dataSource.close() }
    return dataSource
}
