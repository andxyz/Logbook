package com.andxyz.logbook.sessions

import io.ktor.server.sessions.*
import io.lettuce.core.RedisClient
import io.lettuce.core.api.StatefulRedisConnection
import kotlinx.coroutines.future.await
import kotlin.time.Duration

/** spring-session-data-redis equivalent. */
class RedisSessionStorage(
    private val connection: StatefulRedisConnection<String, String>,
    private val ttl: Duration,
    private val prefix: String = "logbook:session:",
) : SessionStorage {
    private val redis = connection.async()

    override suspend fun write(id: String, value: String) {
        redis.set(prefix + id, value, io.lettuce.core.SetArgs().ex(ttl.inWholeSeconds)).await()
    }

    override suspend fun read(id: String): String =
        redis.getex(prefix + id, io.lettuce.core.GetExArgs().ex(ttl.inWholeSeconds)).await()
            ?: throw NoSuchElementException("Session $id not found")

    override suspend fun invalidate(id: String) {
        redis.del(prefix + id).await()
    }

    companion object {
        fun connect(url: String, ttl: Duration): Pair<RedisSessionStorage, () -> Unit> {
            val client = RedisClient.create(url)
            val conn = client.connect()
            return RedisSessionStorage(conn, ttl) to { conn.close(); client.shutdown() }
        }
    }
}
