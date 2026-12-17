package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.RedisSettings
import com.andxyz.logbook.config.SessionStore
import com.andxyz.logbook.config.SessionsSettings
import com.andxyz.logbook.config.requireSet
import com.andxyz.logbook.sessions.RedisSessionStorage
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.sessions.*
import io.ktor.server.sessions.serialization.*
import java.time.Instant
import kotlinx.serialization.Serializable

const val SESSION_COOKIE = "__Host-LOGBOOK_SESSION"

@Serializable data class UserSession(val userId: Long, val authenticatedAt: Long = 0) // the login, in epoch seconds

val userSessionSerializer: SessionSerializer<UserSession> = KotlinxSessionSerializer(AppJson)

/** The one way to sign in. The session that the browser sent ends, and the new one has a new ID. */
fun ApplicationCall.startSession(userId: Long) {
  sessions.set(UserSession(userId, Instant.now().epochSecond))
  application.log.atInfo().setMessage("Signed in").addKeyValue("user.id", userId).log()
}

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

  val cookie =
    CookieConfiguration().apply {
      path = "/"
      secure = true
      httpOnly = true
      maxAgeInSeconds = ttl.inWholeSeconds
      extensions["SameSite"] = "lax"
    }
  val transport = ExactNameCookie(SessionTransportCookie(SESSION_COOKIE, cookie, emptyList()))
  val tracker = NewIdAtEachLogin(SessionTrackerById(UserSession::class, userSessionSerializer, storage) { generateSessionId() })
  install(Sessions) { register(SessionProvider(SESSION_COOKIE, UserSession::class, transport, tracker)) }
}

/** Ktor alone keeps the ID that the browser sent, so a planted cookie would become a signed-in session. */
private class NewIdAtEachLogin(private val byId: SessionTrackerById<UserSession>) : SessionTracker<UserSession> by byId {
  override suspend fun store(call: ApplicationCall, value: UserSession): String {
    byId.clear(call)
    return byId.store(call, value)
  }
}

private class ExactNameCookie(private val cookie: SessionTransportCookie) : SessionTransport by cookie {
  override fun receive(call: ApplicationCall): String? = call.request.exactCookie(cookie.name)
}

/**
 * The raw value of the one cookie with exactly this [name]. Netty reads `,__Host-X` as `__Host-X`, and a browser lets another host of the
 * domain set a cookie with the first name.
 */
fun ApplicationRequest.exactCookie(name: String): String? =
  headers
    .getAll(HttpHeaders.Cookie)
    .orEmpty()
    .flatMap { it.split(';') }
    .map { it.trim(' ', '\t') }
    .singleOrNull { it.startsWith("$name=") }
    ?.substringAfter('=')
