package com.andxyz.logbook.slices.users

import com.andxyz.logbook.config.AppJson
import io.ktor.server.auth.*
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** The `error` that the login page gets. The page has one text for each. */
enum class LoginError {
  ACCOUNT_NOT_ALLOWED,
  LOGIN_FAILED;

  val code: String = name.lowercase()
}

/** Why a login failed, as `login.reason` in the log. The list is fixed, so no text from a request reaches the log. */
enum class LoginFailure(val error: LoginError) {
  CANCELLED(LoginError.LOGIN_FAILED),
  GOOGLE_ERROR(LoginError.LOGIN_FAILED),
  NO_CODE(LoginError.LOGIN_FAILED),
  NO_LOGIN_COOKIE(LoginError.LOGIN_FAILED),
  STATE_MISMATCH(LoginError.LOGIN_FAILED),
  TOKEN_REQUEST_FAILED(LoginError.LOGIN_FAILED),
  ID_TOKEN_MISSING(LoginError.LOGIN_FAILED),
  ID_TOKEN_MALFORMED(LoginError.LOGIN_FAILED),
  ISSUER_WRONG(LoginError.LOGIN_FAILED),
  AUDIENCE_WRONG(LoginError.LOGIN_FAILED),
  ID_TOKEN_EXPIRED(LoginError.LOGIN_FAILED),
  NONCE_MISMATCH(LoginError.LOGIN_FAILED),
  SUBJECT_MISSING(LoginError.LOGIN_FAILED),
  DOMAIN_NOT_ALLOWED(LoginError.ACCOUNT_NOT_ALLOWED),
  EMAIL_NOT_VERIFIED(LoginError.ACCOUNT_NOT_ALLOWED),
  EMAIL_TAKEN(LoginError.ACCOUNT_NOT_ALLOWED),
  UNEXPECTED_ERROR(LoginError.LOGIN_FAILED);

  val reason: String = name.lowercase()
}

class LoginFailedException(val failure: LoginFailure) : RuntimeException(failure.reason)

private val GOOGLE_ISSUERS = setOf("https://accounts.google.com", "accounts.google.com")

/**
 * The user of the ID token in Google's answer to the code exchange. It does not check the signature, because that answer comes straight
 * from Google over TLS. So it takes the answer of Ktor, never a token from a request.
 */
fun OAuthAccessTokenResponse.OAuth2.googleUser(
  clientId: String,
  workspaceDomain: String,
  nonce: String,
  now: Instant = Instant.now(),
): NewUser {
  val claims = idTokenClaims(extraParameters["id_token"] ?: fail(LoginFailure.ID_TOKEN_MISSING))
  if (claims.text("iss") !in GOOGLE_ISSUERS) fail(LoginFailure.ISSUER_WRONG)
  if (claims.text("aud") != clientId) fail(LoginFailure.AUDIENCE_WRONG)
  val expiresAt = (claims["exp"] as? JsonPrimitive)?.longOrNull
  if (expiresAt == null || expiresAt <= now.epochSecond) fail(LoginFailure.ID_TOKEN_EXPIRED)
  if (nonce.isEmpty() || claims.text("nonce") != nonce) fail(LoginFailure.NONCE_MISMATCH)
  val subject = claims.text("sub") ?: fail(LoginFailure.SUBJECT_MISSING)
  if (claims.text("hd") != workspaceDomain) fail(LoginFailure.DOMAIN_NOT_ALLOWED)
  val email = claims.text("email")
  val emailVerified = (claims["email_verified"] as? JsonPrimitive)?.contentOrNull == "true" // Google's docs allow true and "true"
  if (email == null || !emailVerified) fail(LoginFailure.EMAIL_NOT_VERIFIED)
  return NewUser(googleSubject = subject, email = email, displayName = claims.text("name") ?: email)
}

private fun idTokenClaims(idToken: String): JsonObject {
  val parts = idToken.split('.')
  val claims =
    if (parts.size != 3) null
    else runCatching { AppJson.parseToJsonElement(Base64.getUrlDecoder().decode(parts[1]).decodeToString()) }.getOrNull() as? JsonObject
  return claims ?: fail(LoginFailure.ID_TOKEN_MALFORMED)
}

private fun JsonObject.text(claim: String): String? = (this[claim] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifBlank { null }

private fun fail(failure: LoginFailure): Nothing = throw LoginFailedException(failure)
