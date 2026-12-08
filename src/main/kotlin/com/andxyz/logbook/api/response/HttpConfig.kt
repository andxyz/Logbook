package com.andxyz.logbook.api.response

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.defaultheaders.*
import io.ktor.server.plugins.statuspages.*

fun Application.configureHttp() {
  install(DefaultHeaders)
  install(StatusPages) {
    exception<ProblemException> { call, e -> call.respondProblem(e.type, e.detail, e.errors) }
    exception<BadRequestException> { call, _ -> call.respondProblem(ProblemType.BODY_INVALID) }
    exception<NotFoundException> { call, _ -> call.respondProblem(ProblemType.NOT_FOUND) }
    exception<Throwable> { call, e ->
      call.application.log.error("Unhandled error", e)
      call.respondProblem(ProblemType.INTERNAL_ERROR)
    }
    status(HttpStatusCode.NotFound) { call, _ -> if (!call.problemSent) call.respondProblem(ProblemType.NOT_FOUND) }
    status(HttpStatusCode.MethodNotAllowed) { call, _ ->
      if (!call.problemSent) call.respondProblem(ProblemType.METHOD_NOT_ALLOWED)
    }
  }
}
