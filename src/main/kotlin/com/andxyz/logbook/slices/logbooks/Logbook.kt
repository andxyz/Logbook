package com.andxyz.logbook.slices.logbooks

import com.andxyz.logbook.db.PublicId
import java.time.Instant

data class Logbook(
  val id: Long,
  val publicId: PublicId,
  val userId: Long,
  val name: String,
  val isDefault: Boolean,
  val createdAt: Instant,
  val updatedAt: Instant,
)

data class NewLogbook(val userId: Long, val name: String)
