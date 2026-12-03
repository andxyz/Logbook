package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.RedisSettings
import com.andxyz.logbook.config.SessionStore
import com.andxyz.logbook.config.SessionsSettings
import com.andxyz.logbook.config.requireSet
import com.andxyz.logbook.sessions.RedisSessionStorage
import io.ktor.server.application.*
import io.ktor.server.sessions.*
import kotlinx.serialization.Serializable

@Serializable
data class UserSession(val visits: Int = 0)

fun Application.configureSessions(config: SessionsSettings, redisConfig: RedisSettings) {
    val ttl = config.ttl

    val storage: SessionStorage = when (config.store) {
        SessionStore.REDIS -> {
            requireSet(redisConfig.url, "redis.url", "APP_REDIS_URL")
            val (redis, close) = RedisSessionStorage.connect(redisConfig.url, ttl)
            monitor.subscribe(ApplicationStopped) { close() }
            redis
        }
        SessionStore.MEMORY -> SessionStorageMemory()
    }

    install(Sessions) {
        cookie<UserSession>("LOGBOOK_SESSION", storage) {
            cookie.path = "/"
            cookie.httpOnly = true
            cookie.maxAgeInSeconds = ttl.inWholeSeconds
            cookie.extensions["SameSite"] = "lax"
        }
    }
}
