package com.andxyz.logbook.api

import com.andxyz.logbook.api.response.FieldError
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.PublicId
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_FIELD_ERRORS = 100

suspend fun ApplicationCall.receiveRequestBody(): RequestBody {
  if (request.contentType().withoutParameters() != ContentType.Application.Json) {
    throw ProblemException(ProblemType.MEDIA_TYPE_UNSUPPORTED)
  }
  val json =
    try {
      Json.parseToJsonElement(receiveText())
    } catch (_: SerializationException) {
      throw ProblemException(ProblemType.BODY_INVALID)
    }
  return RequestBody(json as? JsonObject ?: throw ProblemException(ProblemType.BODY_INVALID))
}

fun ApplicationCall.pathId(name: String, prefix: IdPrefix): PublicId {
  val text = parameters[name].orEmpty()
  return PublicId.parseApiId(prefix, text) ?: throw ProblemException(ProblemType.ID_INVALID, "$name is not a ${prefix.text} ID")
}

/** Collects every field error of one request, so the client gets them all in one 400 `validation_failed`. */
class RequestBody(val json: JsonObject) {
  private val errors = mutableListOf<FieldError>()

  fun error(field: String, code: String, detail: String) = error(listOf(field), code, detail)

  /** An error inside an object field, such as `#/traits/oil_change`. */
  fun error(path: List<String>, code: String, detail: String) {
    errors += FieldError(code, detail, pointer(path))
  }

  fun allowFields(writable: Set<String>, readOnly: Set<String> = emptySet()) {
    json.keys.forEach { key ->
      when (key) {
        in writable -> Unit
        in readOnly -> error(key, "field_read_only", "$key cannot be set or changed")
        else -> error(key, "field_unknown", "$key is not a known field")
      }
    }
  }

  fun string(field: String, invalidCode: String, maxLength: Int = Int.MAX_VALUE, required: Boolean = false): String? {
    val value = json[field]
    if (value == null) {
      if (required) error(field, "field_required", "$field is required")
      return null
    }
    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (text == null) {
      error(field, invalidCode, "$field must be a string")
      return null
    }
    if (text.codePointCount(0, text.length) > maxLength) {
      error(field, "too_long", "$field is over $maxLength characters")
      return null
    }
    return text
  }

  fun timestamp(field: String, invalidCode: String): Instant? {
    val text = string(field, invalidCode) ?: return null
    return try {
      OffsetDateTime.parse(text).toInstant()
    } catch (_: DateTimeParseException) {
      error(field, invalidCode, "$field must be an RFC 3339 timestamp with an offset, such as 2026-12-01T15:30:00-05:00")
      null
    }
  }

  fun throwIfInvalid() {
    if (errors.isEmpty()) return
    val detail = if (errors.size == 1) "1 field is invalid" else "${errors.size} fields are invalid"
    throw ProblemException(ProblemType.VALIDATION_FAILED, detail, errors.take(MAX_FIELD_ERRORS)) // the spec caps errors at 100
  }

  private fun pointer(path: List<String>) = "#/" + path.joinToString("/") { it.replace("~", "~0").replace("/", "~1") }
}
