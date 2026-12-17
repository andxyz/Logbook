package com.andxyz.logbook.slices.users

import com.andxyz.logbook.testing.googleIdToken
import io.ktor.http.*
import io.ktor.server.auth.*
import java.time.Instant
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Each rule of an ID token, with no server and no database. */
class GoogleIdTokenTest {
  private val clientId = "client-1.apps.googleusercontent.com"
  private val now = Instant.parse("2026-12-17T12:00:00Z")
  private val claims: Map<String, JsonElement> =
    mapOf(
      "iss" to JsonPrimitive("https://accounts.google.com"),
      "aud" to JsonPrimitive(clientId),
      "exp" to JsonPrimitive(now.epochSecond + 3600),
      "nonce" to JsonPrimitive("nonce-1"),
      "sub" to JsonPrimitive("110169484474386276334"),
      "hd" to JsonPrimitive("andxyz.com"),
      "email" to JsonPrimitive("sam@andxyz.com"),
      "email_verified" to JsonPrimitive(true),
      "name" to JsonPrimitive("Sam Stevens"),
    )

  private fun user(idToken: String?, nonce: String = "nonce-1"): NewUser {
    val parameters = if (idToken == null) Parameters.Empty else parametersOf("id_token", idToken)
    return OAuthAccessTokenResponse.OAuth2("access", "Bearer", 3599, null, parameters).googleUser(clientId, "andxyz.com", nonce, now)
  }

  private fun userWith(vararg changes: Pair<String, JsonElement?>): NewUser =
    user(googleIdToken((claims + changes.toMap()).mapNotNull { (key, value) -> value?.let { key to it } }.toMap()))

  private fun failure(block: () -> Unit): LoginFailure = assertFailsWith<LoginFailedException> { block() }.failure

  @Test
  fun `a good token is the user of its claims`() {
    val user = userWith()
    assertEquals(Triple("110169484474386276334", "sam@andxyz.com", "Sam Stevens"), Triple(user.googleSubject, user.email, user.displayName))
  }

  @Test
  fun `a token with no name gets the email as the display name`() {
    assertEquals("sam@andxyz.com", userWith("name" to null).displayName)
    assertEquals("sam@andxyz.com", userWith("name" to JsonPrimitive(" ")).displayName)
  }

  @Test
  fun `Google writes the issuer and email_verified in two ways`() {
    assertEquals("sam@andxyz.com", userWith("iss" to JsonPrimitive("accounts.google.com")).email)
    assertEquals("sam@andxyz.com", userWith("email_verified" to JsonPrimitive("true")).email)
  }

  @Test
  fun `each wrong claim has its own failure`() {
    val twoAudiences = JsonArray(listOf(JsonPrimitive(clientId), JsonPrimitive("other")))
    val cases: List<Triple<String, JsonElement?, LoginFailure>> =
      listOf(
        Triple("iss", null, LoginFailure.ISSUER_WRONG),
        Triple("iss", JsonPrimitive("https://accounts.google.com.evil.example"), LoginFailure.ISSUER_WRONG),
        Triple("aud", null, LoginFailure.AUDIENCE_WRONG),
        Triple("aud", JsonPrimitive("client-2.apps.googleusercontent.com"), LoginFailure.AUDIENCE_WRONG),
        Triple("aud", twoAudiences, LoginFailure.AUDIENCE_WRONG),
        Triple("exp", null, LoginFailure.ID_TOKEN_EXPIRED),
        Triple("exp", JsonPrimitive(now.epochSecond), LoginFailure.ID_TOKEN_EXPIRED),
        Triple("exp", JsonPrimitive("soon"), LoginFailure.ID_TOKEN_EXPIRED),
        Triple("nonce", null, LoginFailure.NONCE_MISMATCH),
        Triple("nonce", JsonPrimitive("nonce-2"), LoginFailure.NONCE_MISMATCH),
        Triple("sub", null, LoginFailure.SUBJECT_MISSING),
        Triple("sub", JsonPrimitive(""), LoginFailure.SUBJECT_MISSING),
        Triple("hd", null, LoginFailure.DOMAIN_NOT_ALLOWED),
        Triple("hd", JsonPrimitive("evil-andxyz.com"), LoginFailure.DOMAIN_NOT_ALLOWED),
        Triple("hd", JsonPrimitive("andxyz.com.evil.example"), LoginFailure.DOMAIN_NOT_ALLOWED),
        Triple("email", null, LoginFailure.EMAIL_NOT_VERIFIED),
        Triple("email_verified", null, LoginFailure.EMAIL_NOT_VERIFIED),
        Triple("email_verified", JsonPrimitive(false), LoginFailure.EMAIL_NOT_VERIFIED),
        Triple("email_verified", JsonNull, LoginFailure.EMAIL_NOT_VERIFIED),
      )
    cases.forEach { (claim, value, expected) -> assertEquals(expected, failure { userWith(claim to value) }, "$claim = $value") }
  }

  @Test
  fun `an empty nonce never matches`() {
    assertEquals(LoginFailure.NONCE_MISMATCH, failure { user(googleIdToken(claims + ("nonce" to JsonPrimitive(""))), nonce = "") })
  }

  @Test
  fun `an answer with no readable token fails`() {
    assertEquals(LoginFailure.ID_TOKEN_MISSING, failure { user(null) })
    val notAnObject = Base64.getUrlEncoder().withoutPadding().encodeToString("[1]".toByteArray())
    listOf("", "a.b", "a.b.c.d", "a.%%%.c", "a..c", "a.$notAnObject.c").forEach {
      assertEquals(LoginFailure.ID_TOKEN_MALFORMED, failure { user(it) }, it)
    }
  }

  @Test
  fun `the user sees one of two codes`() {
    val notAllowed = LoginFailure.entries.filter { it.error == LoginError.ACCOUNT_NOT_ALLOWED }
    assertEquals(listOf(LoginFailure.DOMAIN_NOT_ALLOWED, LoginFailure.EMAIL_NOT_VERIFIED, LoginFailure.EMAIL_TAKEN), notAllowed)
    assertEquals(listOf("account_not_allowed", "login_failed"), LoginError.entries.map { it.code })
  }
}
