package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.slices.users.Users
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.HexFormat
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object ApiTokens : LongIdTable("api_tokens") {
  init {
    id.comment(INTERNAL_ID)
  }

  val publicId = publicId()
  val userId = reference("user_id", Users, onDelete = ReferenceOption.CASCADE).comment("Owner. The token acts as this user")
  val name = text("name").comment("Picked by the user, 1 to 100 characters, e.g. Home script")
  val tokenHash = text("token_hash").comment("SHA-256 of the token as 64 hex characters. The token itself is never stored")
  val tokenLast4 = text("token_last4").comment("Last 4 characters of the token, so a user can match a leaked token to its row")
  val expiresAt = timestampWithTimeZone("expires_at").comment("The token fails from this time on. Picked by the caller, at most 365 days")
  val createdAt = createdAt()
  val updatedAt = updatedAt()
}

data class ApiToken(
  val id: Long,
  val publicId: PublicId,
  val userId: Long,
  val name: String,
  val tokenLast4: String,
  val expiresAt: Instant,
  val createdAt: Instant,
)

/** The token text exists only here, between the create and the response. The database keeps its hash. */
data class IssuedApiToken(val apiToken: ApiToken, val token: String) {
  override fun toString() = "IssuedApiToken(apiToken=$apiToken, token=<hidden>)"
}

object ApiTokenText {
  const val PREFIX = "logbook_pat_"
  private const val RANDOM_BYTES = 32
  const val LENGTH = PREFIX.length + RANDOM_BYTES * 2
  private val random = SecureRandom()
  private val hex = HexFormat.of()

  fun generate(): String = PREFIX + hex.formatHex(ByteArray(RANDOM_BYTES).also(random::nextBytes))

  /** The SHA-256 of [token] as 64 hex characters, or null when [token] cannot be one of ours, so no lookup is needed. */
  fun hashOf(token: String): String? {
    if (token.length != LENGTH || !token.startsWith(PREFIX) || token.drop(PREFIX.length).any { it !in HEX_DIGITS }) return null
    return hex.formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.US_ASCII)))
  }

  private const val HEX_DIGITS = "0123456789abcdef"
}
