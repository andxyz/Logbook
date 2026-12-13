package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.config.AuthMethod
import com.andxyz.logbook.config.Caller
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.db.IdPrefix
import com.andxyz.logbook.db.io
import com.andxyz.logbook.db.migrations.Api_tokens as ApiTokenRow
import com.andxyz.logbook.db.retryOnPublicIdCollision
import java.time.Instant

interface ApiTokenRepository {
  suspend fun create(userId: Long, name: String, expiresAt: Instant): IssuedApiToken

  /** The caller of a token that exists and has not expired. A text that cannot be a token is null with no database read. */
  suspend fun findCaller(token: String): Caller?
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
