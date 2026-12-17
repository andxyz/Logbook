package com.andxyz.logbook.testing

import java.util.Base64
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A token in the form of Google's, with a signature that nothing checks. */
fun googleIdToken(claims: Map<String, JsonElement>): String {
  val encoder = Base64.getUrlEncoder().withoutPadding()
  fun part(text: String) = encoder.encodeToString(text.toByteArray())
  return listOf("""{"alg":"RS256","typ":"JWT"}""", JsonObject(claims).toString(), "signature").joinToString(".") { part(it) }
}
