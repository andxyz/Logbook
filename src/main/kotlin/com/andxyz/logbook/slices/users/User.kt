package com.andxyz.logbook.slices.users

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.updatedAt
import java.security.SecureRandom
import java.time.Instant
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

/** Seeded by `V9__seed_system_seed_user.sql`. Owns the global tags. No login can make a session for it. */
const val SYSTEM_SEED_USER_ID = 999L

object Users : LongIdTable("users") {
  init {
    id.comment(INTERNAL_ID)
  }

  val publicUrlSlug =
    text("public_url_slug").comment("Account name in public URLs, e.g. sam-stevens. A random 16-char default until the user picks one")
  val googleSubject = text("google_subject").comment("Google OIDC sub claim, e.g. 110169484474386276334. Never changes")
  val email = text("email").comment("From the Google ID token, e.g. sam@example.com")
  val displayName = text("display_name").comment("From the Google ID token, e.g. Sam Stevens")
  val createdAt = createdAt()
  val updatedAt = updatedAt()
}

data class User(
  val id: Long,
  val publicUrlSlug: String,
  val googleSubject: String,
  val email: String,
  val displayName: String,
  val createdAt: Instant,
  val updatedAt: Instant,
)

data class NewUser(
  val googleSubject: String,
  val email: String,
  val displayName: String,
  val publicUrlSlug: String = PublicUrlSlug.random(),
)

object PublicUrlSlug {
  const val DEFAULT_LENGTH = 16
  private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
  private val random = SecureRandom()

  fun random(): String = String(CharArray(DEFAULT_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
}
