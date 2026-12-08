package com.andxyz.logbook.config

import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.response.respondProblem
import com.andxyz.logbook.plugins.UserSession
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.session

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
