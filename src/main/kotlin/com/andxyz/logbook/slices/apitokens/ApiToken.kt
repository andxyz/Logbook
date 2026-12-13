package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.slices.users.Users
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
