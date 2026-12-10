package com.andxyz.logbook.slices.logbooks

import com.andxyz.logbook.api.RequestBody
import com.andxyz.logbook.api.cursorNotInList
import com.andxyz.logbook.api.listParams
import com.andxyz.logbook.api.pathId
import com.andxyz.logbook.api.receiveRequestBody
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.toListResponse
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.db.IdPrefix
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val NAME_MAX_LENGTH = 100

@Serializable
data class LogbookResponse(
  val id: String,
  @SerialName("object") val objectType: String,
  val name: String,
  @SerialName("is_default") val isDefault: Boolean,
  @SerialName("created_at") val createdAt: String,
  @SerialName("updated_at") val updatedAt: String,
)

fun Logbook.toResponse() =
  LogbookResponse(publicId.toApiId(IdPrefix.LOGBOOK), "logbook", name, isDefault, createdAt.toString(), updatedAt.toString())

fun Route.logbookRoutes(logbooks: LogbookRepository) {
  route("/logbooks") {
    get {
      val params = call.listParams(IdPrefix.LOGBOOK)
      val page = logbooks.listForUser(call.userId, params.limit, params.cursor) ?: cursorNotInList(checkNotNull(params.cursor))
      call.respond(page.toListResponse { it.toResponse() })
    }
    post {
      val body = call.receiveRequestBody()
      body.allowFields(writable = setOf("name"))
      val name = body.logbookName()
      body.throwIfInvalid()
      val logbook = logbooks.create(NewLogbook(call.userId, checkNotNull(name)))
      call.respond(HttpStatusCode.Created, logbook.toResponse())
    }
    patch("/{logbook_id}") {
      val id = call.pathId("logbook_id", IdPrefix.LOGBOOK)
      val body = call.receiveRequestBody()
      body.allowFields(writable = setOf("name"), readOnly = setOf("id", "object", "is_default", "created_at", "updated_at"))
      val name = body.logbookName()
      body.throwIfInvalid()
      val logbook = logbooks.rename(call.userId, id, checkNotNull(name)) ?: throw ProblemException(ProblemType.NOT_FOUND)
      call.respond(logbook.toResponse())
    }
  }
}

/** One of the caller's own logbooks, from the `logbook_id` of the path. Another user's logbook is 404. */
suspend fun ApplicationCall.ownLogbook(logbooks: LogbookRepository): Logbook {
  val logbookId = pathId("logbook_id", IdPrefix.LOGBOOK)
  return logbooks.findForUser(userId, logbookId) ?: throw ProblemException(ProblemType.NOT_FOUND, "No such logbook")
}

private fun RequestBody.logbookName(): String? {
  val name = string("name", "name_invalid", NAME_MAX_LENGTH, required = true) ?: return null
  if (name.isBlank()) error("name", "name_invalid", "name must not be empty or only spaces")
  return name
}
