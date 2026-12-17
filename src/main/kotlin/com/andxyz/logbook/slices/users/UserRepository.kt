package com.andxyz.logbook.slices.users

import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.isUniqueViolation
import com.andxyz.logbook.db.migrations.Users as UserRow
import java.sql.SQLException

interface UserRepository {
  suspend fun create(user: NewUser): User

  suspend fun find(id: Long): User?

  suspend fun findByGoogleSubject(googleSubject: String): User?

  /**
   * The user of a Google login. The first login creates the user, and each later one updates the email and the name. When another user has
   * the email, a known user keeps the stored one, and a new user is null.
   */
  suspend fun signIn(user: NewUser): User?
}

class SqlDelightUserRepository(private val db: AppDatabase) : UserRepository {
  override suspend fun create(user: NewUser): User = db.io {
    usersQueries.insert(user.publicUrlSlug, user.googleSubject, user.email, user.displayName).executeAsOne().toUser()
  }

  override suspend fun find(id: Long): User? = db.io { usersQueries.selectById(id).executeAsOneOrNull()?.toUser() }

  override suspend fun findByGoogleSubject(googleSubject: String): User? = db.io {
    usersQueries.selectByGoogleSubject(googleSubject).executeAsOneOrNull()?.toUser()
  }

  override suspend fun signIn(user: NewUser): User? =
    try {
      db.io {
        usersQueries.upsertByGoogleSubject(user.publicUrlSlug, user.googleSubject, user.email, user.displayName).executeAsOne().toUser()
      }
    } catch (e: SQLException) {
      if (!e.isUniqueViolation("users_email_key")) throw e
      findByGoogleSubject(user.googleSubject)
    }

  private fun UserRow.toUser() =
    User(
      id = id,
      publicUrlSlug = public_url_slug,
      googleSubject = google_subject,
      email = email,
      displayName = display_name,
      createdAt = created_at,
      updatedAt = updated_at,
    )
}
