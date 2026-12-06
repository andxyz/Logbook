package com.andxyz.logbook.plugins

import io.ktor.server.application.*
import io.ktor.server.auth.*

const val SESSION_AUTH = "session"

fun Application.configureAuthentication() {
  install(Authentication) {
    session<UserSession>(SESSION_AUTH) {
      validate { it }
      challenge { call.respondProblem(ProblemType.UNAUTHENTICATED) }
    }
  }
}

val ApplicationCall.userId: Long
  get() = principal<UserSession>()?.userId ?: throw ProblemException(ProblemType.UNAUTHENTICATED)
