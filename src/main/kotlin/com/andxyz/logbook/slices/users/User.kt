package com.andxyz.logbook.slices.users

import java.security.SecureRandom
import java.time.Instant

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
