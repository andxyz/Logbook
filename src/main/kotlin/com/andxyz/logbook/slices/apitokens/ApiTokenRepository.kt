package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.config.AuthMethod
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.Page
import com.andxyz.logbook.db.PageCursor
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.inTransaction
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.migrations.Api_tokens as ApiTokenRow
import com.andxyz.logbook.db.retryOnPublicIdCollision
import java.time.Instant

interface ApiTokenRepository {
  suspend fun create(userId: Long, name: String, expiresAt: Instant): IssuedApiToken

  /** The caller of a token that exists and has not expired. A text that cannot be a token is null with no database read. */
  suspend fun findCaller(token: String): Caller?

  /** Newest first, expired tokens too. Null when the cursor is not one of the user's tokens. */
  suspend fun list(userId: Long, limit: Int, cursor: PageCursor? = null): Page<ApiToken>?

  /** False when the user has no such token. The token fails on the next request. */
  suspend fun delete(userId: Long, publicId: PublicId): Boolean
}

class SqlDelightApiTokenRepository(private val db: AppDatabase) : ApiTokenRepository {
  override suspend fun create(userId: Long, name: String, expiresAt: Instant): IssuedApiToken =
    retryOnPublicIdCollision("api_tokens_public_id_key") {
      val token = ApiTokenText.generate()
      val row = db.io {
        apiTokensQueries
          .insert(
            user_id = userId,
            name = name,
            token_hash = checkNotNull(ApiTokenText.hashOf(token)),
            token_last4 = token.takeLast(4),
            expires_at = expiresAt,
          )
          .executeAsOne()
      }
      IssuedApiToken(row.toApiToken(), token)
    }

  override suspend fun findCaller(token: String): Caller? {
    val hash = ApiTokenText.hashOf(token) ?: return null
    val row = db.io { apiTokensQueries.selectCallerByTokenHash(hash).executeAsOneOrNull() } ?: return null
    return Caller(row.user_id, AuthMethod.TOKEN, row.public_id.toApiId(IdPrefix.API_TOKEN))
  }

  override suspend fun list(userId: Long, limit: Int, cursor: PageCursor?): Page<ApiToken>? = db.inTransaction {
    val after = cursor?.direction != PageCursor.Direction.ENDING_BEFORE
    val fetch = limit + 1L
    val query =
      if (cursor == null) {
        apiTokensQueries.selectFirstPage(userId, fetch)
      } else {
        val past = apiTokensQueries.selectForUser(userId, cursor.id).executeAsOneOrNull() ?: return@inTransaction null
        if (after) apiTokensQueries.selectPageAfter(userId, past.created_at, past.id, fetch)
        else apiTokensQueries.selectPageBefore(userId, past.created_at, past.id, fetch)
      }
    val rows = query.executeAsList().map { it.toApiToken() }
    val page = rows.take(limit)
    Page(if (after) page else page.asReversed(), hasMore = rows.size > limit)
  }

  override suspend fun delete(userId: Long, publicId: PublicId): Boolean = db.io {
    apiTokensQueries.deleteForUser(user_id = userId, public_id = publicId).value > 0
  }

  private fun ApiTokenRow.toApiToken() =
    ApiToken(
      id = id,
      publicId = public_id,
      userId = user_id,
      name = name,
      tokenLast4 = token_last4,
      expiresAt = expires_at,
      createdAt = created_at,
    )
}
