package com.andxyz.logbook.users

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

interface UserRepository {
    suspend fun create(user: NewUser): User
    suspend fun find(id: Long): User?
    suspend fun findByGoogleSubject(googleSubject: String): User?
}

class ExposedUserRepository : UserRepository {
    override suspend fun create(user: NewUser): User = suspendTransaction {
        Users.insertReturning {
            it[publicUrlSlug] = user.publicUrlSlug
            it[googleSubject] = user.googleSubject
            it[email] = user.email
            it[displayName] = user.displayName
        }.single().let(::toUser)
    }

    override suspend fun find(id: Long): User? = suspendTransaction {
        Users.selectAll().where { Users.id eq id }.singleOrNull()?.let(::toUser)
    }

    override suspend fun findByGoogleSubject(googleSubject: String): User? = suspendTransaction {
        Users.selectAll().where { Users.googleSubject eq googleSubject }.singleOrNull()?.let(::toUser)
    }

    private fun toUser(row: ResultRow) = User(
        id = row[Users.id].value,
        publicUrlSlug = row[Users.publicUrlSlug],
        googleSubject = row[Users.googleSubject],
        email = row[Users.email],
        displayName = row[Users.displayName],
        createdAt = row[Users.createdAt].toInstant(),
        updatedAt = row[Users.updatedAt].toInstant(),
    )
}
