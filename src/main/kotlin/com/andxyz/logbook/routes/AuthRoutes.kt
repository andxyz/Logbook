package com.andxyz.logbook.routes

import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.config.GOOGLE_CALLBACK_AUTH
import com.andxyz.logbook.config.GOOGLE_START_AUTH
import com.andxyz.logbook.config.GoogleLogin
import com.andxyz.logbook.config.requireSession
import com.andxyz.logbook.config.respondLoginFailed
import com.andxyz.logbook.config.returnTo
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.plugins.UserSession
import com.andxyz.logbook.plugins.startSession
import com.andxyz.logbook.slices.users.LoginFailedException
import com.andxyz.logbook.slices.users.LoginFailure
import com.andxyz.logbook.slices.users.UserRepository
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import kotlin.coroutines.cancellation.CancellationException

fun Route.googleLoginRoutes(google: GoogleLogin, users: UserRepository) {
  authenticate(GOOGLE_START_AUTH) {
    get("/auth/google/start") { // Ktor redirects to Google before this handler, except for a request in the form of a callback
      throw ProblemException(ProblemType.VALIDATION_FAILED, "code and error belong to /v1/auth/google/callback")
    }
  }
  authenticate(GOOGLE_CALLBACK_AUTH) {
    get("/auth/google/callback") {
      val user =
        try {
          val newUser = google.userOf(call) ?: throw LoginFailedException(LoginFailure.NO_CODE)
          users.signIn(newUser) ?: throw LoginFailedException(LoginFailure.EMAIL_TAKEN)
        } catch (e: LoginFailedException) {
          return@get call.respondLoginFailed(e.failure)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          call.application.log.error("Unexpected error in a Google login", e)
          return@get call.respondLoginFailed(LoginFailure.UNEXPECTED_ERROR)
        }
      call.startSession(user.id)
      call.respondRedirect(call.returnTo ?: "/")
    }
  }
}

fun Route.logoutRoute() {
  post("/auth/logout") {
    call.requireSession()
    call.sessions.clear<UserSession>()
    call.application.log.atInfo().setMessage("Signed out").addKeyValue("user.id", call.userId).log()
    call.respond(HttpStatusCode.NoContent)
  }
}
