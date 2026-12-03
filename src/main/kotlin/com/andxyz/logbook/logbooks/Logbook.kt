package com.andxyz.logbook.logbooks

import com.andxyz.logbook.db.INTERNAL_ID
import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.createdAt
import com.andxyz.logbook.db.publicId
import com.andxyz.logbook.db.updatedAt
import com.andxyz.logbook.users.Users
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import java.time.Instant

object Logbooks : LongIdTable("logbooks") {
    init {
        id.comment(INTERNAL_ID)
    }

    val publicId = publicId()
    val userId = reference("user_id", Users, onDelete = ReferenceOption.CASCADE).comment("Owner. Deleting the user deletes the logbook")
    val name = text("name").comment("e.g. Toyota Sienna")
    val createdAt = createdAt()
    val updatedAt = updatedAt()
}

data class Logbook(
    val id: Long,
    val publicId: PublicId,
    val userId: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class NewLogbook(val userId: Long, val name: String)
