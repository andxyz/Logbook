package com.andxyz.logbook.config

import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.response.respondProblem
import com.andxyz.logbook.plugins.UserSession
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.sessions.*
import java.time.Duration
import java.time.Instant

const val CALLER_AUTH = "caller"
const val BEARER_CHALLENGE = "Bearer realm=\"logbook\""
private const val INVALID_TOKEN_CHALLENGE = "$BEARER_CHALLENGE, error=\"invalid_token\""
private const val CHALLENGE_KEY = "CallerAuth"
val RECENT_LOGIN: Duration = Duration.ofMinutes(10)

enum class AuthMethod {
  SESSION,
  TOKEN;

  val logValue: String = name.lowercase()
}

/** Who made the request, from the session cookie or from an API token. [apiTokenId] is the `tok_...` ID of the token. */
data class Caller(val userId: Long, val method: AuthMethod, val apiTokenId: String? = null)

/**
 * One provider for both credentials. A request with an `Authorization` header is a token request, and the cookie is not read for it, so a
 * token that fails can never get the rights of a session.
 */
fun Application.configureAuthentication(findTokenCaller: suspend (String) -> Caller?) {
  install(Authentication) {
    provider(CALLER_AUTH) {
      authenticate { context ->
        val header = context.call.request.headers[HttpHeaders.Authorization]
        if (header == null) {
          val session = context.call.sessions.get<UserSession>()
          if (session != null) {
            context.principal(Caller(session.userId, AuthMethod.SESSION))
          } else {
            context.challenge(CHALLENGE_KEY, AuthenticationFailedCause.NoCredentials) { challenge, call ->
              call.respondProblem(ProblemType.UNAUTHENTICATED)
              challenge.complete()
            }
          }
          return@authenticate
        }
        val caller = bearerToken(header)?.let { findTokenCaller(it) }
        if (caller != null) {
          context.principal(caller)
        } else {
          context.challenge(CHALLENGE_KEY, AuthenticationFailedCause.InvalidCredentials) { challenge, call ->
            call.response.header(HttpHeaders.WWWAuthenticate, INVALID_TOKEN_CHALLENGE)
            call.respondProblem(ProblemType.UNAUTHENTICATED, "The API token is not valid or has expired")
            challenge.complete()
          }
        }
      }
    }
  }
}

/** The token of `Bearer <token>`. The scheme is case-insensitive (RFC 6750). Anything else, such as `Basic`, is null. */
private fun bearerToken(header: String): String? {
  val parts = header.split(' ')
  if (parts.size != 2 || !parts[0].equals("Bearer", ignoreCase = true)) return null
  return parts[1].ifEmpty { null }
}

val ApplicationCall.caller: Caller
  get() = principal<Caller>() ?: throw ProblemException(ProblemType.UNAUTHENTICATED)

val ApplicationCall.userId: Long
  get() = caller.userId

/** The API token routes take the session cookie only, so a leaked token cannot make or revoke a token. */
fun ApplicationCall.requireSession() {
  if (caller.method != AuthMethod.SESSION) throw ProblemException(ProblemType.SESSION_SCOPE)
}

/** For an operation that makes a credential. It stops a thief with an older session. It does not prove who sits at the computer. */
fun ApplicationCall.requireRecentLogin() {
  requireSession()
  val session = sessions.get<UserSession>() ?: throw ProblemException(ProblemType.UNAUTHENTICATED)
  if (Instant.now().epochSecond - session.authenticatedAt > RECENT_LOGIN.seconds)
    throw ProblemException(ProblemType.REAUTHENTICATION_REQUIRED)
}
