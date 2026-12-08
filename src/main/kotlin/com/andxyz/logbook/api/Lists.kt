package com.andxyz.logbook.api

import com.andxyz.logbook.api.response.FieldError
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import io.ktor.server.application.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val DEFAULT_LIMIT = 25
private const val MAX_LIMIT = 100

@Serializable
data class ListResponse<T>(
  @SerialName("object") val objectType: String,
  val data: List<T>,
  @SerialName("has_more") val hasMore: Boolean,
)

fun <T, R> Page<T>.toListResponse(transform: (T) -> R) = ListResponse("list", items.map(transform), hasMore)

data class ListParams(val limit: Int, val cursor: PageCursor?)

fun ApplicationCall.listParams(prefix: IdPrefix): ListParams {
  val query = request.queryParameters
  val errors = mutableListOf<FieldError>()

  val limitText = query["limit"]
  val limit = if (limitText == null) DEFAULT_LIMIT else limitText.toIntOrNull()?.takeIf { it in 1..MAX_LIMIT }
  if (limit == null) errors += FieldError("limit_invalid", "limit must be a whole number from 1 to $MAX_LIMIT", "?limit")

  val cursors =
    PageCursor.Direction.entries.mapNotNull { direction ->
      val name = direction.name.lowercase()
      val text = query[name] ?: return@mapNotNull null
      val id = PublicId.parseApiId(prefix, text)
      if (id == null) errors += FieldError("cursor_invalid", "$name is not a ${prefix.text} ID", "?$name")
      id?.let { PageCursor(it, direction) }
    }
  if (query.contains("starting_after") && query.contains("ending_before")) {
    errors += FieldError("cursor_invalid", "Send starting_after or ending_before, not both", "?ending_before")
  }

  if (errors.isNotEmpty()) throw ProblemException(ProblemType.VALIDATION_FAILED, "The list parameters are invalid", errors)
  return ListParams(checkNotNull(limit), cursors.singleOrNull())
}

fun cursorNotInList(cursor: PageCursor): Nothing {
  val name = cursor.direction.name.lowercase()
  throw ProblemException(
    ProblemType.VALIDATION_FAILED,
    "The list parameters are invalid",
    listOf(FieldError("cursor_invalid", "$name is not in this list", "?$name")),
  )
}
