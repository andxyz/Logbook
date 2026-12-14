package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.RedisSettings
import com.andxyz.logbook.config.SessionStore
import com.andxyz.logbook.config.SessionsSettings
import com.andxyz.logbook.config.requireSet
import com.andxyz.logbook.sessions.RedisSessionStorage
import io.ktor.server.application.*
import io.ktor.server.sessions.*
import kotlinx.serialization.Serializable

const val SESSION_COOKIE = "__Host-LOGBOOK_SESSION"

@Serializable data class UserSession(val userId: Long)

fun Application.configureSessions(config: SessionsSettings, redisConfig: RedisSettings) {
  val ttl = config.ttl

  val storage: SessionStorage =
    when (config.store) {
      SessionStore.REDIS -> {
        requireSet(redisConfig.url, "redis.url", "APP_REDIS_URL")
        val (redis, close) = RedisSessionStorage.connect(redisConfig.url, ttl)
        monitor.subscribe(ApplicationStopped) { close() }
        redis
      }
      SessionStore.MEMORY -> SessionStorageMemory()
    }

  install(Sessions) {
    cookie<UserSession>(SESSION_COOKIE, storage) {
      cookie.path = "/"
      cookie.secure = true
      cookie.httpOnly = true
      cookie.maxAgeInSeconds = ttl.inWholeSeconds
      cookie.extensions["SameSite"] = "lax"
    }
  }
}
