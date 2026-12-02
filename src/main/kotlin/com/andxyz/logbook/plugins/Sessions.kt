package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.requiredString
import com.andxyz.logbook.sessions.JdbcSessionStorage
import com.andxyz.logbook.sessions.RedisSessionStorage
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@Serializable
data class UserSession(val visits: Int = 0)

fun Application.configureSessions() {
    val cfg = environment.config
    val ttl = Duration.parse(cfg.requiredString("sessions.ttl"))

    val storage: SessionStorage = when (val store = cfg.requiredString("sessions.store")) {
        "redis" -> {
            val (redis, close) = RedisSessionStorage.connect(cfg.requiredString("redis.url"), ttl)
            monitor.subscribe(ApplicationStopped) { close() }
            redis
        }
        "jdbc" -> JdbcSessionStorage(ttl).also { jdbc ->
            launch {
                while (true) {
                    delay(10.minutes)
                    runCatching { jdbc.purgeExpired() }.onFailure { log.warn("Session purge failed", it) }
                }
            }
        }
        "memory" -> SessionStorageMemory()
        else -> error("Unknown sessions.store '$store' (expected redis | jdbc | memory)")
    }

    install(Sessions) {
        cookie<UserSession>("LOGBOOK_SESSION", storage) {
            cookie.path = "/"
            cookie.httpOnly = true
            cookie.maxAgeInSeconds = ttl.inWholeSeconds
            cookie.extensions["SameSite"] = "lax"
        }
    }

    routing {
        get("/api/session") {
            val session = (call.sessions.get<UserSession>() ?: UserSession()).let { it.copy(visits = it.visits + 1) }
            call.sessions.set(session)
            call.respond(session)
        }
    }
}
