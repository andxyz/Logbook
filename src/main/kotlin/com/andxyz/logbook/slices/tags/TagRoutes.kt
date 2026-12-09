package com.andxyz.logbook.slices.tags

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
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.slices.logbooks.Logbook
import com.andxyz.logbook.slices.logbooks.LogbookRepository
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val NAME_MAX_LENGTH = 50

@Serializable
data class TagResponse(
  val id: String,
  @SerialName("object") val objectType: String,
  val name: String,
  @SerialName("is_global_tag") val isGlobalTag: Boolean,
  @SerialName("created_at") val createdAt: String,
  @SerialName("updated_at") val updatedAt: String,
)

@Serializable data class DeletedTagResponse(val id: String, @SerialName("object") val objectType: String, val deleted: Boolean)

fun Tag.toResponse() = TagResponse(publicId.toApiId(IdPrefix.TAG), "tag", name, isGlobalTag, createdAt.toString(), updatedAt.toString())

fun Route.tagRoutes(tags: TagRepository) {
  route("/tags") {
    get {
      val params = call.listParams(IdPrefix.TAG)
      val page = tags.listVisible(call.userId, params.limit, params.cursor) ?: cursorNotInList(checkNotNull(params.cursor))
      call.respond(page.toListResponse { it.toResponse() })
    }
    post {
      val body = call.receiveRequestBody()
      body.allowFields(writable = setOf("name"))
      val name = body.tagName()
      body.throwIfInvalid()
      val tag = tags.create(call.userId, checkNotNull(name)) ?: throw nameTaken(name)
      call.respond(HttpStatusCode.Created, tag.toResponse())
    }
    get("/{tag_id}") {
      val id = call.pathId("tag_id", IdPrefix.TAG)
      val tag = tags.findVisible(call.userId, id) ?: throw ProblemException(ProblemType.NOT_FOUND)
      call.respond(tag.toResponse())
    }
    patch("/{tag_id}") {
      val id = call.pathId("tag_id", IdPrefix.TAG)
      val body = call.receiveRequestBody()
      body.allowFields(writable = setOf("name"), readOnly = setOf("id", "object", "is_global_tag", "created_at", "updated_at"))
      val name = body.tagName()
      body.throwIfInvalid()
      call.respond(tags.rename(call.userId, id, checkNotNull(name)).tagOrThrow(name).toResponse())
    }
    delete("/{tag_id}") {
      val id = call.pathId("tag_id", IdPrefix.TAG)
      val tag = tags.delete(call.userId, id).tagOrThrow()
      call.respond(DeletedTagResponse(tag.publicId.toApiId(IdPrefix.TAG), "tag", deleted = true))
    }
  }
}

/** Tags on one of the user's own logbooks. Another user's logbook is 404, and so is another user's tag. */
fun Route.logbookTagRoutes(logbooks: LogbookRepository, tags: TagRepository) {
  route("/logbooks/{logbook_id}/tags") {
    get {
      val logbook = call.ownLogbook(logbooks)
      call.respond(Page(tags.tagsFor(logbook.id), hasMore = false).toListResponse { it.toResponse() })
    }
    put("/{tag_id}") {
      val (logbook, tag) = call.ownLogbookAndVisibleTag(logbooks, tags)
      tags.tag(logbook.id, tag.id)
      call.respond(HttpStatusCode.NoContent)
    }
    delete("/{tag_id}") {
      val (logbook, tag) = call.ownLogbookAndVisibleTag(logbooks, tags)
      if (!tags.untag(logbook.id, tag.id)) throw ProblemException(ProblemType.NOT_FOUND, "The logbook does not have this tag")
      call.respond(HttpStatusCode.NoContent)
    }
  }
}

private suspend fun ApplicationCall.ownLogbook(logbooks: LogbookRepository): Logbook {
  val logbookId = pathId("logbook_id", IdPrefix.LOGBOOK)
  return logbooks.findForUser(userId, logbookId) ?: throw ProblemException(ProblemType.NOT_FOUND, "No such logbook")
}

private suspend fun ApplicationCall.ownLogbookAndVisibleTag(logbooks: LogbookRepository, tags: TagRepository): Pair<Logbook, Tag> {
  val tagId = pathId("tag_id", IdPrefix.TAG)
  val logbook = ownLogbook(logbooks)
  val tag = tags.findVisible(userId, tagId) ?: throw ProblemException(ProblemType.NOT_FOUND, "No such tag")
  return logbook to tag
}

private fun TagChange.tagOrThrow(name: String? = null): Tag =
  when (this) {
    is TagChange.Done -> tag
    TagChange.NotFound -> throw ProblemException(ProblemType.NOT_FOUND)
    TagChange.GlobalTag -> throw ProblemException(ProblemType.TAG_READ_ONLY)
    TagChange.NameTaken -> throw nameTaken(checkNotNull(name))
  }

private fun nameTaken(name: String) = ProblemException(ProblemType.TAG_NAME_TAKEN, "You or a global tag already have the name $name")

private fun RequestBody.tagName(): String? {
  val name = string("name", "name_invalid", NAME_MAX_LENGTH, required = true) ?: return null
  if (name.isBlank()) error("name", "name_invalid", "name must not be empty or only spaces")
  return name
}
