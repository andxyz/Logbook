package com.andxyz.logbook.sessions

import io.ktor.server.sessions.*
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.javatime.timestamp
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.upsert
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.toJavaDuration

object HttpSessions : Table("http_sessions") {
    val id = varchar("id", 128)
    val value = text("value")
    val expiresAt = timestamp("expires_at")
    override val primaryKey = PrimaryKey(id)
}

/** spring-session-jdbc equivalent. Table created by Flyway migration V2. */
class JdbcSessionStorage(private val ttl: Duration) : SessionStorage {
    override suspend fun write(id: String, value: String) {
        suspendTransaction {
            HttpSessions.upsert {
                it[HttpSessions.id] = id
                it[HttpSessions.value] = value
                it[expiresAt] = Instant.now().plus(ttl.toJavaDuration())
            }
        }
    }

    override suspend fun read(id: String): String = suspendTransaction {
        HttpSessions.selectAll()
            .where { (HttpSessions.id eq id) and (HttpSessions.expiresAt greater Instant.now()) }
            .singleOrNull()
            ?.get(HttpSessions.value)
    } ?: throw NoSuchElementException("Session $id not found")

    override suspend fun invalidate(id: String) {
        suspendTransaction { HttpSessions.deleteWhere { HttpSessions.id eq id } }
    }

    suspend fun purgeExpired(): Int = suspendTransaction {
        HttpSessions.deleteWhere { expiresAt less Instant.now() }
    }
}
