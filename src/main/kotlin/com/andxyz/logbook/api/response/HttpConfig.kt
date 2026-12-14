package com.andxyz.logbook.api.response

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.defaultheaders.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.util.*

private val OwnNotFoundBody = AttributeKey<Unit>("OwnNotFoundBody")

fun ApplicationCall.keepNotFoundBody() = attributes.put(OwnNotFoundBody, Unit) // a web page sends its own HTML with the status 404

fun Application.configureHttp() {
  install(DefaultHeaders) {
    header("X-Content-Type-Options", "nosniff")
    header("Referrer-Policy", "strict-origin-when-cross-origin")
  }
  install(StatusPages) {
    exception<ProblemException> { call, e -> call.respondProblem(e) }
    exception<BadRequestException> { call, _ -> call.respondProblem(ProblemType.BODY_INVALID) }
    exception<NotFoundException> { call, _ -> call.respondProblem(ProblemType.NOT_FOUND) }
    exception<Throwable> { call, e ->
      call.application.log.error("Unhandled error", e)
      call.respondProblem(ProblemType.INTERNAL_ERROR)
    }
    status(HttpStatusCode.NotFound) { call, _ ->
      if (!call.problemSent && !call.attributes.contains(OwnNotFoundBody)) call.respondProblem(ProblemType.NOT_FOUND)
    }
    status(HttpStatusCode.MethodNotAllowed) { call, _ ->
      if (!call.problemSent) call.respondProblem(ProblemType.METHOD_NOT_ALLOWED)
    }
  }
}
